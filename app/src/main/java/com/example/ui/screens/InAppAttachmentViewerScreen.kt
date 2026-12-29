package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.NavigateBefore
import androidx.compose.material.icons.automirrored.rounded.NavigateNext
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.i18n.AppStrings
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.JetBrainsMono
import com.example.util.AttachmentStorageHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileNotFoundException
import java.util.UUID

private const val VIEWER_TAG = "InAppAttachmentViewer"

/**
 * Full-screen in-app viewer for attached PDF documents and images.
 * Uses Android's native PdfRenderer and ImageDecoder/BitmapFactory so viewing attachments
 * NEVER leaves iDve (crucial in Authority Lock Mode) and automatically stays under FLAG_SECURE.
 */
@Composable
fun InAppAttachmentViewerScreen(
    attachmentUri: String,
    attachmentName: String?,
    mimeType: String?,
    headerColor: Color,
    onClose: () -> Unit,
    onReplaceAttachment: ((newUri: String, newName: String, newMime: String) -> Unit)? = null
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val scope = rememberCoroutineScope()

    BackHandler(onBack = onClose)

    var activeUri by remember(attachmentUri) { mutableStateOf(attachmentUri) }
    var activeName by remember(attachmentName) { mutableStateOf(attachmentName) }
    var activeMime by remember(mimeType) { mutableStateOf(mimeType) }
    var reloadKey by remember { mutableIntStateOf(0) }

    var detectedIsPdf by remember(activeUri, activeName, activeMime) {
        mutableStateOf(
            activeMime?.contains("pdf", ignoreCase = true) == true ||
                activeName?.endsWith(".pdf", ignoreCase = true) == true ||
                activeUri.substringBefore('?').endsWith(".pdf", ignoreCase = true)
        )
    }

    var isLoading by remember { mutableStateOf(true) }
    var isSavingReplacement by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var imageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var pageCount by remember { mutableIntStateOf(0) }
    var currentPage by remember { mutableIntStateOf(0) }
    var pdfHandle by remember { mutableStateOf<PdfSession?>(null) }

    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    fun handleReplacementPicked(uri: Uri, fallbackMime: String, fallbackName: String) {
        scope.launch {
            isSavingReplacement = true
            errorMessage = null
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val resolvedMime = context.contentResolver.getType(uri) ?: fallbackMime
            val resolvedName = queryAttachmentDisplayName(context, uri) ?: fallbackName
            val persisted = withContext(Dispatchers.IO) {
                AttachmentStorageHelper.persistAttachmentLocally(
                    context = context,
                    sourceUri = uri,
                    displayName = resolvedName,
                    mimeType = resolvedMime
                )
            }
            isSavingReplacement = false
            if (persisted != null) {
                activeUri = persisted.uri
                activeName = persisted.displayName
                activeMime = persisted.mimeType
                detectedIsPdf = persisted.isPdf
                reloadKey += 1
                onReplaceAttachment?.invoke(persisted.uri, persisted.displayName, persisted.mimeType)
            } else {
                errorMessage = strings.attachmentSaveError
            }
        }
    }

    val replacePdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            handleReplacementPicked(uri, "application/pdf", "documento.pdf")
        }
    }

    val replaceImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            handleReplacementPicked(uri, "image/jpeg", "imagen_documento.jpg")
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            pdfHandle?.close()
            pdfHandle = null
        }
    }

    LaunchedEffect(activeUri, activeName, activeMime, reloadKey) {
        isLoading = true
        errorMessage = null
        imageBitmap = null
        pageCount = 0
        currentPage = 0
        scale = 1f
        offset = Offset.Zero
        pdfHandle?.close()
        pdfHandle = null

        val result = withContext(Dispatchers.IO) {
            loadAttachment(
                context = context,
                rawUri = activeUri,
                displayName = activeName,
                mimeType = activeMime,
                strings = strings
            )
        }

        when (result) {
            is AttachmentLoadResult.PdfLoaded -> {
                detectedIsPdf = true
                pdfHandle = result.session
                pageCount = result.session.renderer.pageCount
                currentPage = 0
                imageBitmap = result.firstPage
                isLoading = false
            }
            is AttachmentLoadResult.ImageLoaded -> {
                detectedIsPdf = false
                imageBitmap = result.bitmap
                isLoading = false
            }
            is AttachmentLoadResult.Error -> {
                errorMessage = result.message
                isLoading = false
            }
        }
    }

    LaunchedEffect(pdfHandle, currentPage) {
        val session = pdfHandle ?: return@LaunchedEffect
        if (currentPage == 0 && imageBitmap != null) return@LaunchedEffect
        if (currentPage in 0 until session.renderer.pageCount) {
            isLoading = true
            scale = 1f
            offset = Offset.Zero
            val rendered = withContext(Dispatchers.IO) { session.renderPage(currentPage) }
            imageBitmap = rendered
            if (rendered == null) {
                errorMessage = strings.attachmentPdfError
            }
            isLoading = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0B1220))
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        // Header bar adopts the document's chosen accent color
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = headerColor,
            shadowElevation = 4.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("attachment_viewer_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = strings.cancel,
                        tint = Color.White
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = activeName?.ifBlank { strings.attachmentGenericTitle } ?: strings.attachmentGenericTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when {
                            pageCount > 0 -> "${strings.attachmentPdfLabel} · ${currentPage + 1} / $pageCount"
                            detectedIsPdf -> strings.attachmentPdfLabel
                            else -> strings.attachmentImageLabel
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }
                IconButton(onClick = {
                    val next = (scale - 0.5f).coerceAtLeast(1f)
                    scale = next
                    if (next == 1f) offset = Offset.Zero
                }) {
                    Icon(Icons.Rounded.ZoomOut, contentDescription = "Zoom -", tint = Color.White)
                }
                IconButton(onClick = {
                    scale = (scale + 0.5f).coerceAtMost(4f)
                }) {
                    Icon(Icons.Rounded.ZoomIn, contentDescription = "Zoom +", tint = Color.White)
                }
            }
        }

        // Main canvas area with pinch-to-zoom, pan, and double-tap reset
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (scale > 1.2f) {
                                scale = 1f
                                offset = Offset.Zero
                            } else {
                                scale = 2.4f
                            }
                        }
                    )
                }
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val newScale = (scale * zoom).coerceIn(1f, 4.5f)
                        scale = newScale
                        offset = if (newScale > 1.02f) {
                            Offset(
                                x = (offset.x + pan.x).coerceIn(-1200f, 1200f),
                                y = (offset.y + pan.y).coerceIn(-1600f, 1600f)
                            )
                        } else {
                            Offset.Zero
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            when {
                isLoading || isSavingReplacement -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(color = Color.White)
                        if (isSavingReplacement) {
                            Text(
                                text = strings.savingAttachment,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                        }
                    }
                }
                errorMessage != null -> {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 420.dp)
                            .padding(24.dp)
                            .testTag("attachment_error_container"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(48.dp)
                        )
                        Text(
                            text = errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.92f),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.testTag("attachment_error_message")
                        )
                        if (onReplaceAttachment != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = {
                                        com.example.util.AppLockGuard.suppressNextRelock()
                                        replacePdfLauncher.launch(arrayOf("application/pdf"))
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("reattach_pdf_button"),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = headerColor,
                                        contentColor = Color.White
                                    )
                                ) {
                                    Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.attachPdf, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                OutlinedButton(
                                    onClick = {
                                        com.example.util.AppLockGuard.suppressNextRelock()
                                        replaceImageLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("reattach_image_button"),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                                ) {
                                    Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.attachImage, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                        TextButton(
                            onClick = { reloadKey += 1 },
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.retryLabel, color = Color.White.copy(alpha = 0.9f))
                        }
                    }
                }
                imageBitmap != null -> {
                    imageBitmap?.let { bitmap ->
                        Surface(
                            color = if (pageCount > 0) Color.White else Color.Transparent,
                            shape = RoundedCornerShape(if (pageCount > 0) 6.dp else 0.dp),
                            shadowElevation = if (pageCount > 0) 8.dp else 0.dp,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(if (pageCount > 0) 12.dp else 0.dp)
                                .graphicsLayer(
                                    scaleX = scale,
                                    scaleY = scale,
                                    translationX = offset.x,
                                    translationY = offset.y
                                )
                        ) {
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = activeName ?: strings.attachmentGenericTitle,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("attachment_rendered_image")
                            )
                        }
                    }
                }
            }
        }

        // Bottom page controls for multi-page PDFs
        if (pageCount > 1) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = headerColor.copy(alpha = 0.96f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalIconButton(
                        onClick = { if (currentPage > 0) currentPage -= 1 },
                        enabled = currentPage > 0,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = Color.White.copy(alpha = 0.18f),
                            contentColor = Color.White
                        )
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.NavigateBefore, contentDescription = "Anterior")
                    }
                    Spacer(Modifier.width(20.dp))
                    Text(
                        text = "${currentPage + 1} / $pageCount",
                        fontFamily = JetBrainsMono,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Spacer(Modifier.width(20.dp))
                    FilledTonalIconButton(
                        onClick = { if (currentPage < pageCount - 1) currentPage += 1 },
                        enabled = currentPage < pageCount - 1,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = Color.White.copy(alpha = 0.18f),
                            contentColor = Color.White
                        )
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.NavigateNext, contentDescription = "Siguiente")
                    }
                }
            }
        }
    }
}

private sealed class AttachmentLoadResult {
    data class PdfLoaded(val session: PdfSession, val firstPage: Bitmap) : AttachmentLoadResult()
    data class ImageLoaded(val bitmap: Bitmap) : AttachmentLoadResult()
    data class Error(val message: String) : AttachmentLoadResult()
}

private fun loadAttachment(
    context: Context,
    rawUri: String,
    displayName: String?,
    mimeType: String?,
    strings: AppStrings
): AttachmentLoadResult {
    if (rawUri.isBlank()) {
        return AttachmentLoadResult.Error(strings.attachmentMissingError)
    }

    val uri = Uri.parse(rawUri)
    val localFile = AttachmentStorageHelper.resolveLocalFile(uri)
    if (localFile != null && (!localFile.exists() || localFile.length() <= 0L)) {
        Log.e(VIEWER_TAG, "Local attachment file missing or empty: ${localFile.absolutePath}")
        return AttachmentLoadResult.Error(strings.attachmentMissingError)
    }

    val isPdfByMeta = mimeType?.contains("pdf", ignoreCase = true) == true ||
        displayName?.trim()?.endsWith(".pdf", ignoreCase = true) == true ||
        rawUri.substringBefore('?').endsWith(".pdf", ignoreCase = true)

    // Probe stream/header once so we detect expired permissions AND %PDF- magic bytes
    val headerPdf = try {
        AttachmentStorageHelper.openSourceStream(context, uri)?.use { stream ->
            AttachmentStorageHelper.hasPdfMagicBytes(stream)
        } ?: run {
            Log.e(VIEWER_TAG, "Unable to open attachment stream (missing or permission revoked): $rawUri")
            return AttachmentLoadResult.Error(strings.attachmentMissingError)
        }
    } catch (e: SecurityException) {
        Log.e(VIEWER_TAG, "SecurityException reading attachment $rawUri", e)
        return AttachmentLoadResult.Error(strings.attachmentMissingError)
    } catch (e: FileNotFoundException) {
        Log.e(VIEWER_TAG, "FileNotFoundException reading attachment $rawUri", e)
        return AttachmentLoadResult.Error(strings.attachmentMissingError)
    } catch (e: Exception) {
        Log.e(VIEWER_TAG, "Unexpected error probing attachment $rawUri", e)
        false
    }

    val shouldTryPdfFirst = isPdfByMeta || headerPdf
    if (shouldTryPdfFirst) {
        val session = openPdfSession(context, uri, localFile)
        if (session != null && session.renderer.pageCount > 0) {
            val firstPage = session.renderPage(0)
            if (firstPage != null) {
                return AttachmentLoadResult.PdfLoaded(session, firstPage)
            }
            session.close()
            return AttachmentLoadResult.Error(strings.attachmentPdfError)
        }
        session?.close()
        // Fallback: if metadata claimed PDF but bytes are actually an image (rare upload mismatch)
        val fallbackImg = decodeImageBitmap(context, uri, localFile)
        if (fallbackImg != null) {
            return AttachmentLoadResult.ImageLoaded(fallbackImg)
        }
        return AttachmentLoadResult.Error(strings.attachmentPdfError)
    } else {
        val bmp = decodeImageBitmap(context, uri, localFile)
        if (bmp != null) {
            return AttachmentLoadResult.ImageLoaded(bmp)
        }
        // Fallback attempt: try PDF renderer in case file header wasn't standard in the first 16 bytes
        val session = openPdfSession(context, uri, localFile)
        if (session != null && session.renderer.pageCount > 0) {
            val firstPage = session.renderPage(0)
            if (firstPage != null) {
                return AttachmentLoadResult.PdfLoaded(session, firstPage)
            }
        }
        session?.close()
        return AttachmentLoadResult.Error(strings.attachmentUnreadableError)
    }
}

private class PdfSession(
    private val pfd: ParcelFileDescriptor,
    val renderer: PdfRenderer,
    private val tempCopy: File? = null
) {
    @Synchronized
    fun renderPage(index: Int): Bitmap? {
        return try {
            renderer.openPage(index).use { page ->
                val maxEdge = 1600f
                val pageW = page.width.coerceAtLeast(1).toFloat()
                val pageH = page.height.coerceAtLeast(1).toFloat()
                val scale = minOf(maxEdge / maxOf(pageW, pageH), 2.5f)
                val targetWidth = (pageW * scale).toInt().coerceIn(200, 2200)
                val targetHeight = (pageH * scale).toInt().coerceIn(200, 2600)
                val bmp = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(android.graphics.Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bmp
            }
        } catch (e: Exception) {
            Log.e(VIEWER_TAG, "Failed to render PDF page $index", e)
            null
        }
    }

    fun close() {
        runCatching { renderer.close() }
        runCatching { pfd.close() }
        tempCopy?.let { runCatching { it.delete() } }
    }
}

private fun openPdfSession(context: Context, uri: Uri, localFile: File?): PdfSession? {
    // 1. Direct local seekable file
    if (localFile != null && localFile.exists() && localFile.length() > 0L) {
        return try {
            val pfd = ParcelFileDescriptor.open(localFile, ParcelFileDescriptor.MODE_READ_ONLY)
            PdfSession(pfd, PdfRenderer(pfd))
        } catch (e: Exception) {
            Log.e(VIEWER_TAG, "Failed opening local PDF file ${localFile.absolutePath}", e)
            null
        }
    }

    // 2. Try opening content:// descriptor directly
    try {
        val pfd = context.contentResolver.openFileDescriptor(uri, "r")
        if (pfd != null) {
            try {
                return PdfSession(pfd, PdfRenderer(pfd))
            } catch (renderErr: Exception) {
                Log.w(VIEWER_TAG, "Direct PdfRenderer failed on $uri (${renderErr.message}); copying to temp cache")
                runCatching { pfd.close() }
            }
        }
    } catch (e: Exception) {
        Log.w(VIEWER_TAG, "openFileDescriptor failed for $uri (${e.message}); trying stream copy")
    }

    // 3. Copy non-seekable content:// stream to a temp cache file before opening PdfRenderer
    return try {
        val cacheDir = File(context.cacheDir, "pdf_preview").apply { mkdirs() }
        val tempFile = File(cacheDir, "preview_${UUID.randomUUID()}.pdf")
        val bytes = AttachmentStorageHelper.openSourceStream(context, uri)?.use { input ->
            tempFile.outputStream().use { output -> input.copyTo(output) }
        } ?: return null
        if (bytes <= 0L || !tempFile.exists() || tempFile.length() <= 0L) {
            tempFile.delete()
            return null
        }
        val pfd = ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY)
        PdfSession(pfd, PdfRenderer(pfd), tempCopy = tempFile)
    } catch (e: Exception) {
        Log.e(VIEWER_TAG, "Fallback cached PDF copy failed for $uri", e)
        null
    }
}

private fun decodeImageBitmap(context: Context, uri: Uri, localFile: File?): Bitmap? {
    // 1. Modern single-pass ImageDecoder on API 28+ (supports HEIC/HEIF/WebP/PNG/JPEG + auto EXIF)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val decoded = runCatching {
            val source = if (localFile != null && localFile.exists()) {
                ImageDecoder.createSource(localFile)
            } else {
                ImageDecoder.createSource(context.contentResolver, uri)
            }
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val maxEdge = maxOf(info.size.width, info.size.height)
                if (maxEdge > 2048) {
                    val ratio = 2048f / maxEdge.toFloat()
                    decoder.setTargetSize(
                        (info.size.width * ratio).toInt().coerceAtLeast(1),
                        (info.size.height * ratio).toInt().coerceAtLeast(1)
                    )
                }
            }
        }.onFailure { e ->
            Log.w(VIEWER_TAG, "ImageDecoder failed for $uri (${e.message}); falling back to BitmapFactory")
        }.getOrNull()
        if (decoded != null) return decoded
    }

    // 2. Reliable single-read BitmapFactory fallback (reads bytes once instead of reopening URI 3x)
    return try {
        val bytes = AttachmentStorageHelper.openSourceStream(context, uri)?.use { it.readBytes() }
            ?: return null
        if (bytes.isEmpty()) return null

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 2048) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null

        val degrees = runCatching {
            val orientation = ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        }.getOrDefault(0f)

        if (degrees == 0f) {
            raw
        } else {
            val matrix = Matrix().apply { postRotate(degrees) }
            val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
            if (rotated !== raw) raw.recycle()
            rotated
        }
    } catch (e: Exception) {
        Log.e(VIEWER_TAG, "BitmapFactory fallback failed for $uri", e)
        null
    }
}

private fun queryAttachmentDisplayName(context: Context, uri: Uri): String? {
    return try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
    } catch (_: Exception) {
        null
    }
}
