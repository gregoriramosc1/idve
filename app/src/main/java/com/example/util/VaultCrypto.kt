package com.example.util

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import android.view.WindowManager
import java.io.File
import java.io.FileOutputStream
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.util.UUID
import java.util.WeakHashMap
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Hardware/AndroidKeyStore-backed AES-256-GCM encryption engine for local vault attachments
 * and sensitive preferences (session snapshot, KYC badge, PIN lockout counters).
 *
 * File binary format:
 *   MAGIC (5 bytes: "IDVE1") || IV_LEN (1 byte: 12) || IV (12 bytes) || AES-256-GCM ciphertext + 128-bit tag
 *
 * String format:
 *   "enc1:" + Base64(NO_WRAP, MAGIC || IV_LEN || IV || ciphertext + tag)
 */
object VaultCrypto {
    private const val TAG = "VaultCrypto"
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "idve_vault_master_key_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private const val IV_LENGTH = 12
    private const val STRING_PREFIX = "enc1:"
    private val MAGIC = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), 'V'.code.toByte(), 'E'.code.toByte(), '1'.code.toByte())

    private const val TEMP_DECRYPT_DIR = "decrypted_tmp"
    private const val SCAN_PHOTOS_DIR = "scan_photos"
    private const val PDF_PREVIEW_DIR = "pdf_preview"
    private const val KYC_TMP_DIR = "kyc_tmp"

    @Volatile
    private var testKeyOverride: SecretKey? = null

    /**
     * Test-only override for JVM unit tests (Robolectric) where AndroidKeyStore hardware provider
     * is not present. Production code always uses AndroidKeyStore exclusively.
     */
    internal fun setTestKeyOverride(key: SecretKey?) {
        testKeyOverride = key
    }

    private fun getOrCreateMasterKey(): SecretKey {
        testKeyOverride?.let { return it }

        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val specBuilder = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { specBuilder.setIsStrongBoxBacked(false) }
        }

        keyGen.init(specBuilder.build())
        return keyGen.generateKey()
    }

    fun encryptBytes(plain: ByteArray): ByteArray {
        val key = getOrCreateMasterKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        if (iv.size != IV_LENGTH) {
            throw GeneralSecurityException("Unexpected GCM IV length: ${iv.size}")
        }
        val cipherText = cipher.doFinal(plain)
        val out = ByteArray(MAGIC.size + 1 + iv.size + cipherText.size)
        System.arraycopy(MAGIC, 0, out, 0, MAGIC.size)
        out[MAGIC.size] = iv.size.toByte()
        System.arraycopy(iv, 0, out, MAGIC.size + 1, iv.size)
        System.arraycopy(cipherText, 0, out, MAGIC.size + 1 + iv.size, cipherText.size)
        return out
    }

    fun decryptBytes(payload: ByteArray): ByteArray {
        if (!hasEncryptedHeader(payload)) {
            throw GeneralSecurityException("Invalid encrypted vault header")
        }
        val ivLen = payload[MAGIC.size].toInt() and 0xFF
        val headerSize = MAGIC.size + 1 + ivLen
        if (ivLen != IV_LENGTH || payload.size <= headerSize) {
            throw GeneralSecurityException("Malformed encrypted vault payload")
        }
        val iv = payload.copyOfRange(MAGIC.size + 1, headerSize)
        val cipherText = payload.copyOfRange(headerSize, payload.size)

        val key = getOrCreateMasterKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(cipherText)
    }

    fun hasEncryptedHeader(bytes: ByteArray): Boolean {
        if (bytes.size < MAGIC.size + 1 + IV_LENGTH) return false
        for (i in MAGIC.indices) {
            if (bytes[i] != MAGIC[i]) return false
        }
        return true
    }

    fun isEncryptedFile(file: File): Boolean {
        if (!file.exists() || !file.isFile || file.length() < (MAGIC.size + 1 + IV_LENGTH)) return false
        return try {
            val header = ByteArray(MAGIC.size + 1 + IV_LENGTH)
            val read = file.inputStream().use { it.read(header) }
            read == header.size && hasEncryptedHeader(header)
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Atomically writes AES-256-GCM encrypted bytes to [targetFile].
     */
    fun writeEncryptedFile(targetFile: File, plainBytes: ByteArray) {
        val parent = targetFile.parentFile
        if (parent != null && !parent.exists()) parent.mkdirs()

        val encrypted = encryptBytes(plainBytes)
        val tempFile = File(parent ?: targetFile.absoluteFile.parentFile, ".enc_${UUID.randomUUID()}.tmp")
        try {
            FileOutputStream(tempFile).use { out ->
                out.write(encrypted)
                out.fd.sync()
            }
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
        } catch (e: Exception) {
            tempFile.delete()
            throw e
        }
    }

    /**
     * Reads bytes from a vault attachment file.
     * - If encrypted with [MAGIC], decrypts strictly with AES-256-GCM.
     * - If legacy plaintext (pre-v1.0.3), returns bytes AND seamlessly encrypts in-place so
     *   existing user documents are preserved intact while being upgraded to encrypted storage.
     */
    fun readDecryptedBytes(file: File): ByteArray {
        val raw = file.readBytes()
        if (hasEncryptedHeader(raw)) {
            return decryptBytes(raw)
        }
        // One-time transparent upgrade of legacy plaintext attachment to AES-256-GCM
        runCatching {
            writeEncryptedFile(file, raw)
        }.onFailure { err ->
            Log.w(TAG, "Legacy file encryption migration skipped: ${err.javaClass.simpleName}")
        }
        return raw
    }

    /**
     * Creates a short-lived decrypted copy in cacheDir/decrypted_tmp/ for APIs requiring a
     * seekable ParcelFileDescriptor (such as PdfRenderer). Caller MUST delete the file when closed.
     */
    fun createTempDecryptedFile(context: Context, sourceFile: File, extension: String = "pdf"): File? {
        return try {
            val plainBytes = readDecryptedBytes(sourceFile)
            val safeExt = extension.lowercase().filter { it.isLetterOrDigit() }.ifBlank { "bin" }
            val dir = File(context.cacheDir, TEMP_DECRYPT_DIR).apply { mkdirs() }
            val tmp = File(dir, "tmp_${UUID.randomUUID()}.$safeExt")
            FileOutputStream(tmp).use { out ->
                out.write(plainBytes)
            }
            tmp
        } catch (e: Exception) {
            Log.e(TAG, "Failed preparing temporary decrypted file: ${e.javaClass.simpleName}")
            null
        }
    }

    /**
     * Encrypts a UTF-8 string for SharedPreferences storage.
     */
    fun encryptString(plain: String): String {
        val encrypted = encryptBytes(plain.toByteArray(Charsets.UTF_8))
        return STRING_PREFIX + Base64.encodeToString(encrypted, Base64.NO_WRAP)
    }

    /**
     * Decrypts a string encrypted by [encryptString].
     * Returns null if tampered/corrupted, or returns the original value only when it is a
     * legacy unencrypted string (lacking the "enc1:" prefix).
     */
    fun decryptString(stored: String?): String? {
        if (stored == null) return null
        if (!stored.startsWith(STRING_PREFIX)) {
            return stored
        }
        return try {
            val raw = Base64.decode(stored.removePrefix(STRING_PREFIX), Base64.NO_WRAP)
            String(decryptBytes(raw), Charsets.UTF_8)
        } catch (e: Exception) {
            Log.w(TAG, "Failed decrypting preference value: ${e.javaClass.simpleName}")
            null
        }
    }

    fun isEncryptedString(stored: String?): Boolean =
        stored != null && stored.startsWith(STRING_PREFIX)

    /**
     * Securely deletes a temporary camera photo strictly confined to cacheDir/scan_photos/.
     */
    fun deleteTempScanUri(context: Context, uri: Uri?) {
        if (uri == null) return
        runCatching {
            val scanDir = File(context.cacheDir, SCAN_PHOTOS_DIR)
            if (!scanDir.exists()) return
            val scanCanonical = scanDir.canonicalPath + File.separator
            val fileName = uri.lastPathSegment?.substringAfterLast('/').orEmpty()
            if (fileName.isNotBlank() && !fileName.contains("..")) {
                val candidate = File(scanDir, fileName)
                if (candidate.canonicalPath.startsWith(scanCanonical) && candidate.exists()) {
                    candidate.delete()
                }
            }
        }
    }

    /**
     * Deletes all temporary scan photos, PDF previews, and decrypted temp copies inside cacheDir.
     */
    fun purgeTemporaryCache(context: Context) {
        val dirs = listOf(SCAN_PHOTOS_DIR, PDF_PREVIEW_DIR, KYC_TMP_DIR, TEMP_DECRYPT_DIR)
        dirs.forEach { name ->
            runCatching {
                val dir = File(context.cacheDir, name)
                if (dir.exists()) {
                    dir.listFiles()?.forEach { child -> runCatching { child.deleteRecursively() } }
                }
            }
        }
    }
}

/**
 * Ref-counted FLAG_SECURE coordinator so nested sensitive screens (e.g., DocumentViewer ->
 * AttachmentViewer, or KYC verification) never prematurely clear screenshot protection.
 */
object SecureWindowGuard {
    private val counts = WeakHashMap<Activity, Int>()

    @Synchronized
    fun acquire(activity: Activity?) {
        if (activity == null) return
        val next = (counts[activity] ?: 0) + 1
        counts[activity] = next
        if (next == 1) {
            activity.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    @Synchronized
    fun release(activity: Activity?) {
        if (activity == null) return
        val current = counts[activity] ?: 0
        if (current <= 1) {
            counts.remove(activity)
            activity.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            counts[activity] = current - 1
        }
    }
}
