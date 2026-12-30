package com.example.util

import android.content.Context
import android.net.Uri
import android.util.Log
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.net.URLDecoder
import java.util.UUID
import android.os.ParcelFileDescriptor

data class PersistedAttachment(
    val uri: String,
    val displayName: String,
    val mimeType: String,
    val isPdf: Boolean,
    val savedLocally: Boolean
)

object AttachmentStorageHelper {
    private const val TAG = "AttachmentStorage"
    private const val ATTACHMENTS_DIR = "attachments"
    private const val TEMP_PDF_DIR = "decrypted_tmp"
    private val PDF_MAGIC = byteArrayOf(0x25, 0x50, 0x44, 0x46, 0x2D) // %PDF-

    fun isInsideAttachmentsDir(context: Context, file: File): Boolean {
        return runCatching {
            val dir = File(context.filesDir, ATTACHMENTS_DIR)
            file.canonicalPath.startsWith(dir.canonicalPath + File.separator)
        }.getOrDefault(false)
    }

    /**
     * Copies a user-picked content:// or cache file:// URI (PDF or Image) into app-internal
     * filesDir/attachments/ encrypted at rest with AES-256-GCM (Android Keystore).
     */
    fun persistAttachmentLocally(
        context: Context,
        sourceUri: Uri,
        displayName: String?,
        mimeType: String?
    ): PersistedAttachment? {
        return try {
            val dir = File(context.filesDir, ATTACHMENTS_DIR).apply { mkdirs() }
            val dirPrefix = dir.canonicalPath + File.separator

            // Avoid duplicating files already safely stored in our persistent attachments dir
            val existingLocal = resolveLocalFile(sourceUri)
            if (existingLocal != null && existingLocal.exists() && existingLocal.length() > 0L) {
                val isInsideAttachments = existingLocal.canonicalPath.startsWith(dirPrefix)
                if (isInsideAttachments) {
                    val plainBytes = VaultCrypto.readDecryptedBytes(existingLocal)
                    val isPdf = isPdfHeaderBytes(plainBytes) ||
                        looksLikePdfMeta(displayName, mimeType, sourceUri.toString())
                    val finalMime = if (isPdf) "application/pdf" else (mimeType?.takeIf { it.isNotBlank() } ?: inferMimeFromName(displayName))
                    val finalName = normalizeDisplayName(displayName, isPdf, existingLocal.extension)
                    return PersistedAttachment(
                        uri = Uri.fromFile(existingLocal).toString(),
                        displayName = finalName,
                        mimeType = finalMime,
                        isPdf = isPdf,
                        savedLocally = true
                    )
                }
            }

            // Read plaintext bytes into memory, detect magic header, then write atomically encrypted
            val plainBytes = openSourceStream(context, sourceUri)?.use { input ->
                input.readBytes()
            } ?: run {
                Log.e(TAG, "Unable to open input stream for attachment")
                return null
            }

            if (plainBytes.isEmpty()) {
                Log.e(TAG, "Copied attachment was empty (0 bytes)")
                return null
            }

            val isPdf = isPdfHeaderBytes(plainBytes) ||
                looksLikePdfMeta(displayName, mimeType, sourceUri.toString())
            val ext = resolveExtension(displayName, mimeType, isPdf)
            val safeFile = File(dir, "doc_${UUID.randomUUID()}.$ext")
            VaultCrypto.writeEncryptedFile(safeFile, plainBytes)

            val finalMime = if (isPdf) {
                "application/pdf"
            } else {
                mimeType?.takeIf { it.isNotBlank() && !it.equals("application/octet-stream", ignoreCase = true) }
                    ?: inferMimeFromExtension(ext)
            }
            val finalName = normalizeDisplayName(displayName, isPdf, ext)

            PersistedAttachment(
                uri = Uri.fromFile(safeFile).toString(),
                displayName = finalName,
                mimeType = finalMime,
                isPdf = isPdf,
                savedLocally = true
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to persist encrypted attachment: ${e.javaClass.simpleName}")
            null
        }
    }

    /**
     * Resolves a File from a file:// URI (handling percent-encoded characters) or bare absolute path.
     */
    fun resolveLocalFile(uri: Uri): File? {
        return when {
            uri.scheme.equals("file", ignoreCase = true) -> {
                val rawPath = uri.path ?: return null
                val direct = File(rawPath)
                if (direct.exists()) return direct
                val decoded = runCatching { URLDecoder.decode(rawPath, "UTF-8") }.getOrNull()
                if (decoded != null) File(decoded) else direct
            }
            uri.scheme.isNullOrBlank() && uri.toString().startsWith("/") -> {
                File(uri.toString())
            }
            else -> null
        }
    }

    /**
     * Opens a decrypted InputStream for vaulted attachment files (transparently encrypting legacy
     * plaintext files inside filesDir/attachments/), plain temp files, or content:// URIs.
     */
    fun openSourceStream(context: Context, uri: Uri): InputStream? {
        val localFile = resolveLocalFile(uri)
        if (localFile != null) {
            if (!localFile.exists() || localFile.length() <= 0L) return null
            return try {
                when {
                    isInsideAttachmentsDir(context, localFile) -> {
                        ByteArrayInputStream(VaultCrypto.readDecryptedBytes(localFile))
                    }
                    VaultCrypto.isEncryptedFile(localFile) -> {
                        ByteArrayInputStream(VaultCrypto.decryptBytes(localFile.readBytes()))
                    }
                    else -> FileInputStream(localFile)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed opening local attachment stream: ${e.javaClass.simpleName}")
                null
            }
        }
        return try {
            context.contentResolver.openInputStream(uri)
        } catch (firstError: Exception) {
            Log.w(TAG, "openInputStream failed (${firstError.javaClass.simpleName}), trying openFileDescriptor")
            try {
                val pfd = context.contentResolver.openFileDescriptor(uri, "r") ?: return null
                object : FileInputStream(pfd.fileDescriptor) {
                    override fun close() {
                        try {
                            super.close()
                        } finally {
                            runCatching { pfd.close() }
                        }
                    }
                }
            } catch (secondError: Exception) {
                Log.e(TAG, "openFileDescriptor also failed: ${secondError.javaClass.simpleName}")
                null
            }
        }
    }

    /**
     * Opens a seekable ParcelFileDescriptor for PdfRenderer, decrypting vaulted files into a
     * short-lived temp copy inside cacheDir/decrypted_tmp/. Caller MUST close the descriptor and
     * delete the returned temp file (second element of the Pair) when done.
     */
    fun openDecryptedPdfFd(context: Context, uri: Uri): Pair<ParcelFileDescriptor, File?>? {
        val localFile = resolveLocalFile(uri)
        if (localFile != null && localFile.exists() && localFile.length() > 0L) {
            return try {
                if (isInsideAttachmentsDir(context, localFile) || VaultCrypto.isEncryptedFile(localFile)) {
                    val tempFile = VaultCrypto.createTempDecryptedFile(context, localFile, "pdf")
                        ?: return null
                    val pfd = ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY)
                    pfd to tempFile
                } else {
                    ParcelFileDescriptor.open(localFile, ParcelFileDescriptor.MODE_READ_ONLY) to null
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed opening local PDF descriptor: ${e.javaClass.simpleName}")
                null
            }
        }

        // Try direct content:// FD
        try {
            val pfd = context.contentResolver.openFileDescriptor(uri, "r")
            if (pfd != null) {
                return pfd to null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Direct openFileDescriptor failed (${e.javaClass.simpleName}); copying to temp cache")
        }

        // Fallback: copy non-seekable content:// stream to short-lived temp file
        return try {
            val cacheDir = File(context.cacheDir, TEMP_PDF_DIR).apply { mkdirs() }
            val tempFile = File(cacheDir, "preview_${UUID.randomUUID()}.pdf")
            val bytes = openSourceStream(context, uri)?.use { input ->
                tempFile.outputStream().use { output -> input.copyTo(output) }
            } ?: return null
            if (bytes <= 0L || !tempFile.exists() || tempFile.length() <= 0L) {
                tempFile.delete()
                return null
            }
            val pfd = ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY)
            pfd to tempFile
        } catch (e: Exception) {
            Log.e(TAG, "Fallback cached PDF copy failed: ${e.javaClass.simpleName}")
            null
        }
    }

    /**
     * Detects whether a URI represents a PDF by checking MIME type, extension, and %PDF- magic bytes.
     */
    fun detectIsPdf(
        context: Context,
        uri: Uri,
        displayName: String?,
        mimeType: String?
    ): Boolean {
        if (looksLikePdfMeta(displayName, mimeType, uri.toString())) return true
        return try {
            openSourceStream(context, uri)?.use { hasPdfMagicBytes(it) } ?: false
        } catch (_: Exception) {
            false
        }
    }

    fun hasPdfMagicBytes(stream: InputStream): Boolean {
        return try {
            stream.use { input ->
                val header = ByteArray(16)
                val read = input.read(header)
                if (read < PDF_MAGIC.size) return false
                // Allow leading whitespace/BOM before %PDF-
                for (offset in 0..(read - PDF_MAGIC.size)) {
                    var matches = true
                    for (i in PDF_MAGIC.indices) {
                        if (header[offset + i] != PDF_MAGIC[i]) {
                            matches = false
                            break
                        }
                    }
                    if (matches) return true
                }
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    fun isPdfHeaderBytes(bytes: ByteArray): Boolean {
        if (bytes.size < PDF_MAGIC.size) return false
        val limit = minOf(bytes.size, 64) - PDF_MAGIC.size
        for (offset in 0..limit) {
            var matches = true
            for (i in PDF_MAGIC.indices) {
                if (bytes[offset + i] != PDF_MAGIC[i]) {
                    matches = false
                    break
                }
            }
            if (matches) return true
        }
        return false
    }

    fun resolveExtension(displayName: String?, mimeType: String?, isPdf: Boolean = false): String {
        if (isPdf) return "pdf"
        val allowed = setOf("pdf", "jpg", "jpeg", "png", "webp", "heic", "heif", "gif", "bmp")
        val fromName = displayName?.substringAfterLast('.', "")?.lowercase()?.filter { it.isLetterOrDigit() }
        if (!fromName.isNullOrBlank() && fromName in allowed) return fromName
        return when {
            mimeType?.contains("pdf", ignoreCase = true) == true -> "pdf"
            mimeType?.contains("png", ignoreCase = true) == true -> "png"
            mimeType?.contains("webp", ignoreCase = true) == true -> "webp"
            mimeType?.contains("heic", ignoreCase = true) == true -> "heic"
            mimeType?.contains("heif", ignoreCase = true) == true -> "heif"
            mimeType?.contains("gif", ignoreCase = true) == true -> "gif"
            mimeType?.contains("bmp", ignoreCase = true) == true -> "bmp"
            else -> "jpg"
        }
    }

    private fun looksLikePdfMeta(displayName: String?, mimeType: String?, uriText: String): Boolean {
        return mimeType?.contains("pdf", ignoreCase = true) == true ||
            displayName?.trim()?.endsWith(".pdf", ignoreCase = true) == true ||
            uriText.substringBefore('?').endsWith(".pdf", ignoreCase = true)
    }

    private fun inferMimeFromExtension(ext: String): String = when (ext.lowercase()) {
        "pdf" -> "application/pdf"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "heic" -> "image/heic"
        "heif" -> "image/heif"
        "gif" -> "image/gif"
        "bmp" -> "image/bmp"
        else -> "image/jpeg"
    }

    private fun inferMimeFromName(displayName: String?): String {
        val ext = displayName?.substringAfterLast('.', "")?.lowercase().orEmpty()
        return inferMimeFromExtension(ext)
    }

    private fun normalizeDisplayName(displayName: String?, isPdf: Boolean, ext: String): String {
        val cleaned = displayName?.trim().orEmpty()
        if (cleaned.isNotBlank()) return cleaned
        return if (isPdf) "documento.pdf" else "imagen_documento.$ext"
    }
}
