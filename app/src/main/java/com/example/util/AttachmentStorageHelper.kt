package com.example.util

import android.content.Context
import android.net.Uri
import android.util.Log
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.net.URLDecoder
import java.util.UUID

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
    private val PDF_MAGIC = byteArrayOf(0x25, 0x50, 0x44, 0x46, 0x2D) // %PDF-

    /**
     * Copies a user-picked content:// or cache file:// URI (PDF or Image) into app-internal
     * filesDir/attachments/ so it always opens reliably inside the in-app viewer without leaving
     * the app or losing temporary URI read permissions.
     */
    fun persistAttachmentLocally(
        context: Context,
        sourceUri: Uri,
        displayName: String?,
        mimeType: String?
    ): PersistedAttachment? {
        return try {
            val dir = File(context.filesDir, ATTACHMENTS_DIR).apply { mkdirs() }

            // Avoid duplicating files already safely stored in our persistent attachments dir
            val existingLocal = resolveLocalFile(sourceUri)
            if (existingLocal != null && existingLocal.exists() && existingLocal.length() > 0L) {
                val isInsideAttachments = existingLocal.canonicalPath.startsWith(dir.canonicalPath)
                if (isInsideAttachments) {
                    val isPdf = hasPdfMagicBytes(existingLocal.inputStream()) ||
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

            // Copy to a temporary file first so we can inspect magic bytes before choosing extension
            val tempFile = File(dir, "tmp_${UUID.randomUUID()}.bin")
            val copiedBytes = openSourceStream(context, sourceUri)?.use { input ->
                tempFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: run {
                Log.e(TAG, "Unable to open input stream for attachment URI: $sourceUri")
                return null
            }

            if (copiedBytes <= 0L || !tempFile.exists() || tempFile.length() <= 0L) {
                tempFile.delete()
                Log.e(TAG, "Copied attachment was empty (0 bytes): $sourceUri")
                return null
            }

            val isPdf = tempFile.inputStream().use { hasPdfMagicBytes(it) } ||
                looksLikePdfMeta(displayName, mimeType, sourceUri.toString())
            val ext = resolveExtension(displayName, mimeType, isPdf)
            val safeFile = File(dir, "doc_${UUID.randomUUID()}.$ext")
            if (!tempFile.renameTo(safeFile)) {
                tempFile.copyTo(safeFile, overwrite = true)
                tempFile.delete()
            }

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
            Log.e(TAG, "Failed to persist attachment locally from $sourceUri", e)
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
     * Opens an InputStream for file://, absolute paths, or content:// URIs with a
     * ParcelFileDescriptor fallback for providers that fail direct openInputStream().
     */
    fun openSourceStream(context: Context, uri: Uri): InputStream? {
        val localFile = resolveLocalFile(uri)
        if (localFile != null) {
            return if (localFile.exists() && localFile.length() > 0L) {
                FileInputStream(localFile)
            } else {
                null
            }
        }
        return try {
            context.contentResolver.openInputStream(uri)
        } catch (firstError: Exception) {
            Log.w(TAG, "openInputStream failed for $uri, trying openFileDescriptor: ${firstError.message}")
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
                Log.e(TAG, "openFileDescriptor also failed for $uri: ${secondError.message}")
                null
            }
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
