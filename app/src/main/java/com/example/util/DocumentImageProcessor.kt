package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.PointF
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class DocumentQuad(
    val topLeft: PointF,
    val topRight: PointF,
    val bottomRight: PointF,
    val bottomLeft: PointF
)

data class NormalizedCropRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)

    companion object {
        val FULL = NormalizedCropRect(0f, 0f, 1f, 1f)
    }
}

enum class CropCorner {
    TOP_LEFT,
    TOP_RIGHT,
    BOTTOM_LEFT,
    BOTTOM_RIGHT
}

data class ProcessedDocumentScan(
    val persistedAttachment: PersistedAttachment?,
    val originalAttachment: PersistedAttachment?,
    val aiBitmap: Bitmap,
    val previewBitmap: Bitmap,
    val originalPreviewBitmap: Bitmap,
    val wasCropped: Boolean,
    val outputWidth: Int,
    val outputHeight: Int
)

/**
 * Reliable, distortion-free Kotlin/Android document cropper and quality optimizer.
 *
 * Uses axis-aligned row/column density projection instead of aggressive perspective skewing so
 * centered photos of ID cards (like Cédula de Identidad) or paper documents (RIF) are NEVER
 * warped diagonally by shadows, rounded corners, fingers, or background clutter.
 */
object DocumentImageProcessor {
    private const val TAG = "DocumentImageProcessor"
    private const val ATTACHMENTS_DIR = "attachments"
    private const val ANALYSIS_MAX_EDGE = 320
    private const val MAX_DECODE_EDGE = 2400
    private const val MAX_SAVED_EDGE = 2048
    private const val MAX_AI_EDGE = 1600
    private const val MAX_PREVIEW_EDGE = 720
    private const val JPEG_QUALITY = 95

    /** Standard ISO/IEC 7810 ID-1 card ratio (85.6 × 53.98 mm), used by Venezuelan Cédula. */
    const val CEDULA_ASPECT_RATIO: Float = 85.6f / 53.98f

    suspend fun processScannedDocument(
        context: Context,
        sourceUri: Uri,
        suggestedName: String? = null
    ): ProcessedDocumentScan? = withContext(Dispatchers.IO) {
        val highRes = decodeHighResBitmap(context, sourceUri, MAX_DECODE_EDGE) ?: return@withContext null
        try {
            val savedOriginal = scaleDownIfNeeded(highRes, MAX_SAVED_EDGE).let { scaled ->
                val saved = saveHighQualityJpeg(context, scaled, suggestedName, suffix = "orig")
                if (scaled !== highRes) scaled.recycle()
                saved
            }

            val (cropped, wasCropped) = cropAndAdaptBitmap(highRes)
            val enhanced = enhanceDocumentQuality(cropped)
            if (enhanced !== cropped && cropped !== highRes) {
                cropped.recycle()
            }

            val finalSaved = scaleDownIfNeeded(enhanced, MAX_SAVED_EDGE)
            if (finalSaved !== enhanced && enhanced !== highRes) {
                enhanced.recycle()
            }

            val savedCropped = if (wasCropped) {
                saveHighQualityJpeg(context, finalSaved, suggestedName, suffix = "escaneado")
            } else {
                saveHighQualityJpeg(context, finalSaved, suggestedName, suffix = "doc")
            }

            // Use the clean, upright cropped photo (or full photo when framing is already tight)
            // at higher resolution (1600px) so fine ID card text reads accurately!
            val aiBitmap = scaleDownIfNeeded(finalSaved, MAX_AI_EDGE).let {
                if (it === finalSaved) it.copy(it.config ?: Bitmap.Config.ARGB_8888, false) else it
            }
            val previewBitmap = scaleDownIfNeeded(finalSaved, MAX_PREVIEW_EDGE).let {
                if (it === finalSaved) it.copy(it.config ?: Bitmap.Config.ARGB_8888, false) else it
            }
            val originalPreviewBitmap = scaleDownIfNeeded(highRes, MAX_PREVIEW_EDGE).let {
                if (it === highRes) it.copy(it.config ?: Bitmap.Config.ARGB_8888, false) else it
            }

            val width = finalSaved.width
            val height = finalSaved.height
            if (finalSaved !== highRes) finalSaved.recycle()
            highRes.recycle()

            ProcessedDocumentScan(
                persistedAttachment = savedCropped ?: savedOriginal,
                originalAttachment = savedOriginal,
                aiBitmap = aiBitmap,
                previewBitmap = previewBitmap,
                originalPreviewBitmap = originalPreviewBitmap,
                wasCropped = wasCropped,
                outputWidth = width,
                outputHeight = height
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed processing scanned document: ${e.javaClass.simpleName}")
            runCatching { highRes.recycle() }
            null
        }
    }

    /**
     * Rotates an existing saved document image 90 degrees clockwise and persists a crisp copy.
     */
    suspend fun rotateSavedAttachment90(
        context: Context,
        attachmentUri: String,
        displayName: String?
    ): Pair<PersistedAttachment, Bitmap>? = withContext(Dispatchers.IO) {
        val uri = Uri.parse(attachmentUri)
        val bmp = decodeHighResBitmap(context, uri, MAX_SAVED_EDGE) ?: return@withContext null
        try {
            val matrix = Matrix().apply { postRotate(90f) }
            val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
            if (rotated !== bmp) bmp.recycle()
            val saved = saveHighQualityJpeg(context, rotated, displayName, suffix = "rot")
                ?: run {
                    rotated.recycle()
                    return@withContext null
                }
            val preview = scaleDownIfNeeded(rotated, MAX_PREVIEW_EDGE).let {
                if (it === rotated) it.copy(it.config ?: Bitmap.Config.ARGB_8888, false) else it
            }
            rotated.recycle()
            saved to preview
        } catch (e: Exception) {
            Log.e(TAG, "Failed rotating attachment: ${e.javaClass.simpleName}")
            runCatching { bmp.recycle() }
            null
        }
    }

    /**
     * Loads a saved (encrypted or content://) image into a display-safe Bitmap for manual cropping.
     */
    suspend fun loadBitmapForEditing(
        context: Context,
        attachmentUri: String,
        maxEdge: Int = MAX_AI_EDGE
    ): Bitmap? = withContext(Dispatchers.IO) {
        val uri = runCatching { Uri.parse(attachmentUri) }.getOrNull() ?: return@withContext null
        decodeHighResBitmap(context, uri, maxEdge)
    }

    /**
     * Crops a saved image using normalized [0..1] coordinates, optionally applies gentle OCR-safe
     * enhancement, encrypts and saves the result in the local vault, and returns (attachment, preview).
     */
    suspend fun cropSavedAttachment(
        context: Context,
        attachmentUri: String,
        displayName: String?,
        cropRect: NormalizedCropRect,
        enhance: Boolean = false
    ): Pair<PersistedAttachment, Bitmap>? = withContext(Dispatchers.IO) {
        val uri = runCatching { Uri.parse(attachmentUri) }.getOrNull() ?: return@withContext null
        val source = decodeHighResBitmap(context, uri, MAX_DECODE_EDGE) ?: return@withContext null
        try {
            val px = cropRectToPixelBounds(cropRect, source.width, source.height)
            val cropped = if (px.left == 0 && px.top == 0 && px.width() == source.width && px.height() == source.height) {
                source
            } else {
                Bitmap.createBitmap(source, px.left, px.top, px.width(), px.height())
            }
            val polished = if (enhance) enhanceDocumentQuality(cropped) else cropped
            if (polished !== cropped && cropped !== source) cropped.recycle()
            val finalBmp = scaleDownIfNeeded(polished, MAX_SAVED_EDGE)
            if (finalBmp !== polished && polished !== source) polished.recycle()

            val saved = saveHighQualityJpeg(context, finalBmp, displayName, suffix = "recorte")
                ?: run {
                    if (finalBmp !== source) finalBmp.recycle()
                    source.recycle()
                    return@withContext null
                }
            val preview = scaleDownIfNeeded(finalBmp, MAX_PREVIEW_EDGE).let {
                if (it === finalBmp) it.copy(it.config ?: Bitmap.Config.ARGB_8888, false) else it
            }
            if (finalBmp !== source) finalBmp.recycle()
            source.recycle()
            saved to preview
        } catch (e: Exception) {
            Log.e(TAG, "Failed cropping saved attachment: ${e.javaClass.simpleName}")
            runCatching { source.recycle() }
            null
        }
    }

    /**
     * Clamps a normalized crop rectangle strictly inside [0f..1f] while guaranteeing minimum size.
     */
    fun clampNormalizedCrop(
        rect: NormalizedCropRect,
        minSize: Float = 0.12f
    ): NormalizedCropRect {
        val safeMin = minSize.coerceIn(0.02f, 0.95f)
        var l = min(rect.left, rect.right).coerceIn(0f, 1f - safeMin)
        var t = min(rect.top, rect.bottom).coerceIn(0f, 1f - safeMin)
        var r = max(rect.left, rect.right).coerceIn(l + safeMin, 1f)
        var b = max(rect.top, rect.bottom).coerceIn(t + safeMin, 1f)
        if (r - l < safeMin) {
            l = (r - safeMin).coerceAtLeast(0f)
            r = (l + safeMin).coerceAtMost(1f)
        }
        if (b - t < safeMin) {
            t = (b - safeMin).coerceAtLeast(0f)
            b = (t + safeMin).coerceAtMost(1f)
        }
        return NormalizedCropRect(l, t, r, b)
    }

    /**
     * Returns a centered normalized crop box whose pixel aspect ratio matches [targetAspect]
     * (defaulting to ISO ID-1 Cédula proportions 85.6 × 53.98 mm ≈ 1.586:1).
     */
    fun centeredAspectCrop(
        sourceWidth: Int,
        sourceHeight: Int,
        targetAspect: Float = CEDULA_ASPECT_RATIO,
        fillFraction: Float = 0.90f
    ): NormalizedCropRect {
        if (sourceWidth <= 0 || sourceHeight <= 0 || targetAspect <= 0f) {
            return NormalizedCropRect.FULL
        }
        val safeFill = fillFraction.coerceIn(0.25f, 1f)
        val sourceAspect = sourceWidth.toFloat() / sourceHeight.toFloat()
        val normW: Float
        val normH: Float
        if (sourceAspect >= targetAspect) {
            // Source is wider than target aspect: constrain by height
            normH = safeFill
            normW = (normH * targetAspect / sourceAspect).coerceIn(0.12f, 1f)
        } else {
            // Source is taller than target aspect: constrain by width
            normW = safeFill
            normH = (normW * sourceAspect / targetAspect).coerceIn(0.12f, 1f)
        }
        val left = (1f - normW) * 0.5f
        val top = (1f - normH) * 0.5f
        return clampNormalizedCrop(NormalizedCropRect(left, top, left + normW, top + normH))
    }

    /**
     * Adapts an existing crop box around its center to match [targetAspect] in pixel space.
     */
    fun fitCropRectToAspect(
        current: NormalizedCropRect,
        sourceWidth: Int,
        sourceHeight: Int,
        targetAspect: Float = CEDULA_ASPECT_RATIO
    ): NormalizedCropRect {
        if (sourceWidth <= 0 || sourceHeight <= 0 || targetAspect <= 0f) {
            return clampNormalizedCrop(current)
        }
        val cx = (current.left + current.right) * 0.5f
        val cy = (current.top + current.bottom) * 0.5f
        val sourceAspect = sourceWidth.toFloat() / sourceHeight.toFloat()

        // Pixel-space current dimensions
        var pxW = current.width * sourceWidth
        var pxH = current.height * sourceHeight
        if (pxW <= 0f || pxH <= 0f) return centeredAspectCrop(sourceWidth, sourceHeight, targetAspect)

        // Preserve roughly the same diagonal area while fitting target aspect
        val area = pxW * pxH
        pxW = sqrt(area * targetAspect)
        pxH = pxW / targetAspect

        // Scale down if larger than the image
        val maxScale = min(sourceWidth.toFloat() / pxW, sourceHeight.toFloat() / pxH)
        if (maxScale < 1f) {
            pxW *= maxScale
            pxH *= maxScale
        }
        // Keep aspect exact within [0..1]
        val wNorm = (pxW / sourceWidth).coerceIn(0.12f, 1f)
        val hNorm = (wNorm * sourceAspect / targetAspect).coerceIn(0.12f, 1f)
        val finalW = if (hNorm >= 1f) (targetAspect / sourceAspect).coerceAtMost(1f) else wNorm
        val finalH = if (hNorm >= 1f) 1f else hNorm

        val left = (cx - finalW * 0.5f).coerceIn(0f, 1f - finalW)
        val top = (cy - finalH * 0.5f).coerceIn(0f, 1f - finalH)
        return NormalizedCropRect(left, top, left + finalW, top + finalH)
    }

    /**
     * Moves a normalized crop rectangle by (dxNorm, dyNorm) without changing its dimensions.
     */
    fun moveCropRect(
        current: NormalizedCropRect,
        dxNorm: Float,
        dyNorm: Float
    ): NormalizedCropRect {
        val w = current.width.coerceIn(0.05f, 1f)
        val h = current.height.coerceIn(0.05f, 1f)
        val newLeft = (current.left + dxNorm).coerceIn(0f, 1f - w)
        val newTop = (current.top + dyNorm).coerceIn(0f, 1f - h)
        return NormalizedCropRect(newLeft, newTop, newLeft + w, newTop + h)
    }

    /**
     * Resizes a normalized crop rectangle by dragging one corner while keeping the opposite corner
     * anchored. When [lockedAspect] is non-null, preserves that exact pixel aspect ratio.
     */
    fun resizeCropRect(
        current: NormalizedCropRect,
        corner: CropCorner,
        newXNorm: Float,
        newYNorm: Float,
        sourceWidth: Int,
        sourceHeight: Int,
        lockedAspect: Float? = null,
        minSizeNorm: Float = 0.16f
    ): NormalizedCropRect {
        val clampedX = newXNorm.coerceIn(0f, 1f)
        val clampedY = newYNorm.coerceIn(0f, 1f)
        val safeMin = minSizeNorm.coerceIn(0.05f, 0.8f)

        if (lockedAspect == null || sourceWidth <= 0 || sourceHeight <= 0 || lockedAspect <= 0f) {
            return when (corner) {
                CropCorner.TOP_LEFT -> NormalizedCropRect(
                    left = clampedX.coerceIn(0f, current.right - safeMin),
                    top = clampedY.coerceIn(0f, current.bottom - safeMin),
                    right = current.right,
                    bottom = current.bottom
                )
                CropCorner.TOP_RIGHT -> NormalizedCropRect(
                    left = current.left,
                    top = clampedY.coerceIn(0f, current.bottom - safeMin),
                    right = clampedX.coerceIn(current.left + safeMin, 1f),
                    bottom = current.bottom
                )
                CropCorner.BOTTOM_LEFT -> NormalizedCropRect(
                    left = clampedX.coerceIn(0f, current.right - safeMin),
                    top = current.top,
                    right = current.right,
                    bottom = clampedY.coerceIn(current.top + safeMin, 1f)
                )
                CropCorner.BOTTOM_RIGHT -> NormalizedCropRect(
                    left = current.left,
                    top = current.top,
                    right = clampedX.coerceIn(current.left + safeMin, 1f),
                    bottom = clampedY.coerceIn(current.top + safeMin, 1f)
                )
            }
        }

        // Fixed pixel aspect ratio resize anchored at the opposite corner
        val anchorX = when (corner) {
            CropCorner.TOP_LEFT, CropCorner.BOTTOM_LEFT -> current.right
            CropCorner.TOP_RIGHT, CropCorner.BOTTOM_RIGHT -> current.left
        }
        val anchorY = when (corner) {
            CropCorner.TOP_LEFT, CropCorner.TOP_RIGHT -> current.bottom
            CropCorner.BOTTOM_LEFT, CropCorner.BOTTOM_RIGHT -> current.top
        }
        val maxW = when (corner) {
            CropCorner.TOP_LEFT, CropCorner.BOTTOM_LEFT -> anchorX
            CropCorner.TOP_RIGHT, CropCorner.BOTTOM_RIGHT -> 1f - anchorX
        }
        val maxH = when (corner) {
            CropCorner.TOP_LEFT, CropCorner.TOP_RIGHT -> anchorY
            CropCorner.BOTTOM_LEFT, CropCorner.BOTTOM_RIGHT -> 1f - anchorY
        }

        val sourceAspect = sourceWidth.toFloat() / sourceHeight.toFloat()
        // wNorm / hNorm = lockedAspect / sourceAspect
        val normRatio = lockedAspect / sourceAspect
        val maxWByH = maxH * normRatio
        val effectiveMaxW = min(maxW, maxWByH).coerceAtLeast(0.05f)
        val effectiveMinW = min(effectiveMaxW, max(safeMin, safeMin * normRatio))

        val rawW = abs(clampedX - anchorX)
        val rawWFromY = abs(clampedY - anchorY) * normRatio
        val chosenW = max(rawW, rawWFromY).coerceIn(effectiveMinW, effectiveMaxW)
        val chosenH = (chosenW / normRatio).coerceIn(0.02f, maxH)

        return when (corner) {
            CropCorner.TOP_LEFT -> NormalizedCropRect(anchorX - chosenW, anchorY - chosenH, anchorX, anchorY)
            CropCorner.TOP_RIGHT -> NormalizedCropRect(anchorX, anchorY - chosenH, anchorX + chosenW, anchorY)
            CropCorner.BOTTOM_LEFT -> NormalizedCropRect(anchorX - chosenW, anchorY, anchorX, anchorY + chosenH)
            CropCorner.BOTTOM_RIGHT -> NormalizedCropRect(anchorX, anchorY, anchorX + chosenW, anchorY + chosenH)
        }
    }

    /**
     * Converts a normalized [0..1] crop rectangle to safe integer pixel bounds within [sourceWidth]x[sourceHeight].
     */
    fun cropRectToPixelBounds(
        rect: NormalizedCropRect,
        sourceWidth: Int,
        sourceHeight: Int
    ): android.graphics.Rect {
        val w = sourceWidth.coerceAtLeast(1)
        val h = sourceHeight.coerceAtLeast(1)
        val minPxW = min(16, w)
        val minPxH = min(16, h)

        val l = (rect.left.coerceIn(0f, 1f) * w).roundToInt().coerceIn(0, w - minPxW)
        val t = (rect.top.coerceIn(0f, 1f) * h).roundToInt().coerceIn(0, h - minPxH)
        val r = (rect.right.coerceIn(0f, 1f) * w).roundToInt().coerceIn(l + minPxW, w)
        val b = (rect.bottom.coerceIn(0f, 1f) * h).roundToInt().coerceIn(t + minPxH, h)
        return android.graphics.Rect(l, t, r, b)
    }

    /**
     * Detects the document bounding box and normalizes it into [0f..1f] coordinates.
     * Returns null when the edges are ambiguous or the frame is already tightly cropped.
     */
    fun detectNormalizedDocumentRect(source: Bitmap): NormalizedCropRect? {
        val r = detectDocumentRect(source) ?: return null
        if (source.width <= 0 || source.height <= 0) return null
        return clampNormalizedCrop(
            NormalizedCropRect(
                left = r.left.toFloat() / source.width.toFloat(),
                top = r.top.toFloat() / source.height.toFloat(),
                right = r.right.toFloat() / source.width.toFloat(),
                bottom = r.bottom.toFloat() / source.height.toFloat()
            )
        )
    }

    /**
     * Fast distortion-free auto-crop + gentle enhancement producing a crisp bitmap for OCR/AI.
     */
    suspend fun processBitmapForAi(context: Context, sourceUri: Uri): Bitmap? =
        withContext(Dispatchers.IO) {
            val highRes = decodeHighResBitmap(context, sourceUri, 2000) ?: return@withContext null
            try {
                val (cropped, _) = cropAndAdaptBitmap(highRes)
                val enhanced = enhanceDocumentQuality(cropped)
                if (enhanced !== cropped && cropped !== highRes) cropped.recycle()
                val aiBitmap = scaleDownIfNeeded(enhanced, MAX_AI_EDGE)
                if (aiBitmap !== enhanced && enhanced !== highRes) enhanced.recycle()
                if (aiBitmap !== highRes) highRes.recycle()
                aiBitmap
            } catch (e: Exception) {
                Log.e(TAG, "Failed auto-cropping bitmap for AI", e)
                highRes
            }
        }

    /**
     * Crops strictly to an upright axis-aligned rectangle around the document body.
     * NEVER applies diagonal perspective twisting so centered photos remain completely straight.
     * Returns (bitmap, wasCropped).
     */
    fun cropAndAdaptBitmap(source: Bitmap): Pair<Bitmap, Boolean> {
        val rect = detectDocumentRect(source)
        if (rect != null) {
            val cropW = rect.width()
            val cropH = rect.height()
            if (cropW >= 64 && cropH >= 64 && cropW <= source.width && cropH <= source.height) {
                val cropped = Bitmap.createBitmap(source, rect.left, rect.top, cropW, cropH)
                return cropped to true
            }
        }
        val trimmed = trimUniformMargins(source)
        return if (trimmed != null) {
            trimmed to true
        } else {
            source to false
        }
    }

    /**
     * Detects an upright bounding rectangle around the primary document object using border
     * background segmentation + robust row/column density projection (resistant to fingers,
     * shadows, and rounded corners). Returns null if the frame is already tight or ambiguous.
     */
    fun detectDocumentRect(source: Bitmap): android.graphics.Rect? {
        if (source.width < 80 || source.height < 80) return null

        val scale = min(1f, ANALYSIS_MAX_EDGE.toFloat() / max(source.width, source.height).toFloat())
        val aw = max(32, (source.width * scale).roundToInt())
        val ah = max(32, (source.height * scale).roundToInt())
        val small = if (aw == source.width && ah == source.height) {
            source
        } else {
            Bitmap.createScaledBitmap(source, aw, ah, true)
        }

        val total = aw * ah
        val pixels = IntArray(total)
        small.getPixels(pixels, 0, aw, 0, 0, aw, ah)
        if (small !== source) small.recycle()

        // 1. Estimate border background color from outer 5% ring
        val band = max(2, (min(aw, ah) * 0.05f).roundToInt())
        var sumR = 0.0
        var sumG = 0.0
        var sumB = 0.0
        var count = 0
        for (y in 0 until ah) {
            for (x in 0 until aw) {
                if (x < band || x >= aw - band || y < band || y >= ah - band) {
                    val p = pixels[y * aw + x]
                    sumR += (p ushr 16) and 0xFF
                    sumG += (p ushr 8) and 0xFF
                    sumB += p and 0xFF
                    count++
                }
            }
        }
        if (count == 0) return null
        val meanR = sumR / count
        val meanG = sumG / count
        val meanB = sumB / count

        var sumDistSq = 0.0
        for (y in 0 until ah) {
            for (x in 0 until aw) {
                if (x < band || x >= aw - band || y < band || y >= ah - band) {
                    val p = pixels[y * aw + x]
                    val dr = ((p ushr 16) and 0xFF) - meanR
                    val dg = ((p ushr 8) and 0xFF) - meanG
                    val db = (p and 0xFF) - meanB
                    sumDistSq += dr * dr + dg * dg + db * db
                }
            }
        }
        val borderStd = sqrt(sumDistSq / count)
        // If border is super chaotic/textured (e.g. cluttered scene or fingers across border),
        // don't risk chopping off real document content!
        if (borderStd > 58.0) return null

        val bgThreshold = (borderStd * 2.2 + 28.0).coerceIn(30.0, 90.0)

        // 2. Flood-fill background pixels starting from outer border
        val isBgCandidate = BooleanArray(total)
        for (i in 0 until total) {
            val p = pixels[i]
            val dr = ((p ushr 16) and 0xFF) - meanR
            val dg = ((p ushr 8) and 0xFF) - meanG
            val db = (p and 0xFF) - meanB
            isBgCandidate[i] = sqrt(dr * dr + dg * dg + db * db) < bgThreshold
        }

        val isOuterBg = BooleanArray(total)
        val queue = IntArray(total)
        var head = 0
        var tail = 0
        fun enqueue(x: Int, y: Int) {
            val pos = y * aw + x
            if (!isOuterBg[pos] && isBgCandidate[pos]) {
                isOuterBg[pos] = true
                queue[tail++] = pos
            }
        }
        for (x in 0 until aw) {
            enqueue(x, 0)
            enqueue(x, ah - 1)
        }
        for (y in 0 until ah) {
            enqueue(0, y)
            enqueue(aw - 1, y)
        }
        while (head < tail) {
            val pos = queue[head++]
            val x = pos % aw
            val y = pos / aw
            if (x > 0) enqueue(x - 1, y)
            if (x < aw - 1) enqueue(x + 1, y)
            if (y > 0) enqueue(x, y - 1)
            if (y < ah - 1) enqueue(x, y + 1)
        }

        // 3. Find largest connected foreground component (the document body)
        val visited = BooleanArray(total)
        var bestComponent: IntArray? = null
        var bestSize = 0
        val compQueue = IntArray(total)

        for (start in 0 until total) {
            if (isOuterBg[start] || visited[start]) continue
            var cHead = 0
            var cTail = 0
            visited[start] = true
            compQueue[cTail++] = start
            while (cHead < cTail) {
                val pos = compQueue[cHead++]
                val x = pos % aw
                val y = pos / aw
                if (x > 0 && !isOuterBg[pos - 1] && !visited[pos - 1]) {
                    visited[pos - 1] = true
                    compQueue[cTail++] = pos - 1
                }
                if (x < aw - 1 && !isOuterBg[pos + 1] && !visited[pos + 1]) {
                    visited[pos + 1] = true
                    compQueue[cTail++] = pos + 1
                }
                if (y > 0 && !isOuterBg[pos - aw] && !visited[pos - aw]) {
                    visited[pos - aw] = true
                    compQueue[cTail++] = pos - aw
                }
                if (y < ah - 1 && !isOuterBg[pos + aw] && !visited[pos + aw]) {
                    visited[pos + aw] = true
                    compQueue[cTail++] = pos + aw
                }
            }
            if (cTail > bestSize) {
                bestSize = cTail
                bestComponent = compQueue.copyOf(cTail)
            }
        }

        val component = bestComponent ?: return null
        val areaRatio = bestSize.toFloat() / total.toFloat()
        // Reject tiny noise blobs or images already tightly framed around the document
        if (areaRatio < 0.16f || areaRatio > 0.88f) return null

        // 4. Compute row/column density of ONLY the main component to ignore thin protruding
        // artifacts (like a fingertip, lanyard, or shadow tail)
        val rowCounts = IntArray(ah)
        val colCounts = IntArray(aw)
        var rawMinX = aw
        var rawMaxX = 0
        var rawMinY = ah
        var rawMaxY = 0
        for (pos in component) {
            val x = pos % aw
            val y = pos / aw
            colCounts[x]++
            rowCounts[y]++
            if (x < rawMinX) rawMinX = x
            if (x > rawMaxX) rawMaxX = x
            if (y < rawMinY) rawMinY = y
            if (y > rawMaxY) rawMaxY = y
        }
        val rawW = (rawMaxX - rawMinX + 1).coerceAtLeast(1)
        val rawH = (rawMaxY - rawMinY + 1).coerceAtLeast(1)

        // Require meaningful density (at least 18% of component span) to mark a true document edge
        val rowEdgeThreshold = max(3, (rawW * 0.18f).roundToInt())
        val colEdgeThreshold = max(3, (rawH * 0.18f).roundToInt())

        var minY = rawMinY
        while (minY < rawMaxY && rowCounts[minY] < rowEdgeThreshold) minY++
        var maxY = rawMaxY
        while (maxY > minY && rowCounts[maxY] < rowEdgeThreshold) maxY--
        var minX = rawMinX
        while (minX < rawMaxX && colCounts[minX] < colEdgeThreshold) minX++
        var maxX = rawMaxX
        while (maxX > minX && colCounts[maxX] < colEdgeThreshold) maxX--

        val rectW = maxX - minX + 1
        val rectH = maxY - minY + 1
        if (rectW < aw * 0.28f || rectH < ah * 0.25f) return null

        // Verify the detected bounding box is genuinely rectangular/solid (>= 68% filled)
        val fillRatio = bestSize.toFloat() / (rectW * rectH).coerceAtLeast(1).toFloat()
        if (fillRatio < 0.68f) return null

        // Sanity-check aspect ratio (cards ~1.58, A4/Letter ~1.41, narrow slips up to 2.8)
        val aspect = max(rectW, rectH).toFloat() / max(1, min(rectW, rectH)).toFloat()
        if (aspect > 2.85f) return null

        // Convert back to full source coordinates with generous safety margin so edge dates
        // (like Cédula F. VENCIMIENTO near the bottom) are never clipped
        val invX = source.width.toFloat() / aw.toFloat()
        val invY = source.height.toFloat() / ah.toFloat()
        val padX = (rectW * invX * 0.05f).roundToInt().coerceAtLeast(8)
        val padY = (rectH * invY * 0.06f).roundToInt().coerceAtLeast(10)

        val left = (minX * invX - padX).roundToInt().coerceIn(0, source.width - 1)
        val top = (minY * invY - padY).roundToInt().coerceIn(0, source.height - 1)
        val right = ((maxX + 1) * invX + padX).roundToInt().coerceIn(left + 1, source.width)
        val bottom = ((maxY + 1) * invY + padY).roundToInt().coerceIn(top + 1, source.height)

        val keptArea = ((right - left).toLong() * (bottom - top).toLong()).toFloat() /
            (source.width.toLong() * source.height.toLong()).toFloat()
        // Only crop when at least 8% of excess border was cleanly removed
        if (keptArea > 0.92f || keptArea < 0.16f) return null

        return android.graphics.Rect(left, top, right, bottom)
    }

    /**
     * Retained for API compatibility: returns the 4 corners of the safe axis-aligned document rect.
     */
    fun detectDocumentQuad(source: Bitmap): DocumentQuad? {
        val r = detectDocumentRect(source) ?: return null
        return DocumentQuad(
            topLeft = PointF(r.left.toFloat(), r.top.toFloat()),
            topRight = PointF(r.right.toFloat(), r.top.toFloat()),
            bottomRight = PointF(r.right.toFloat(), r.bottom.toFloat()),
            bottomLeft = PointF(r.left.toFloat(), r.bottom.toFloat())
        )
    }

    /**
     * Gentle fallback crop that trims solid uniform outer margins when a flat scan/screenshot
     * doesn't trigger the background flood-fill detector.
     */
    private fun trimUniformMargins(source: Bitmap): Bitmap? {
        val w = source.width
        val h = source.height
        if (w < 80 || h < 80) return null

        val corner = source.getPixel(2, 2)
        val cR = (corner ushr 16) and 0xFF
        val cG = (corner ushr 8) and 0xFF
        val cB = corner and 0xFF
        fun matchesBg(p: Int): Boolean {
            val r = (p ushr 16) and 0xFF
            val g = (p ushr 8) and 0xFF
            val b = p and 0xFF
            return abs(r - cR) + abs(g - cG) + abs(b - cB) < 28
        }

        val stepX = max(1, w / 80)
        val stepY = max(1, h / 80)

        var top = 0
        while (top < h / 3) {
            var content = 0
            var total = 0
            var x = 0
            while (x < w) {
                if (!matchesBg(source.getPixel(x, top))) content++
                total++
                x += stepX
            }
            if (content.toFloat() / max(1, total) > 0.04f) break
            top += stepY
        }

        var bottom = h - 1
        while (bottom > h * 2 / 3) {
            var content = 0
            var total = 0
            var x = 0
            while (x < w) {
                if (!matchesBg(source.getPixel(x, bottom))) content++
                total++
                x += stepX
            }
            if (content.toFloat() / max(1, total) > 0.04f) break
            bottom -= stepY
        }

        var left = 0
        while (left < w / 3) {
            var content = 0
            var total = 0
            var y = 0
            while (y < h) {
                if (!matchesBg(source.getPixel(left, y))) content++
                total++
                y += stepY
            }
            if (content.toFloat() / max(1, total) > 0.04f) break
            left += stepX
        }

        var right = w - 1
        while (right > w * 2 / 3) {
            var content = 0
            var total = 0
            var y = 0
            while (y < h) {
                if (!matchesBg(source.getPixel(right, y))) content++
                total++
                y += stepY
            }
            if (content.toFloat() / max(1, total) > 0.04f) break
            right -= stepX
        }

        val padX = (w * 0.025f).roundToInt()
        val padY = (h * 0.025f).roundToInt()
        val cropL = (left - padX).coerceAtLeast(0)
        val cropT = (top - padY).coerceAtLeast(0)
        val cropR = (right + padX).coerceAtMost(w)
        val cropB = (bottom + padY).coerceAtMost(h)
        val cropW = cropR - cropL
        val cropH = cropB - cropT

        val areaKept = (cropW.toLong() * cropH.toLong()).toFloat() / (w.toLong() * h.toLong()).toFloat()
        if (areaKept > 0.92f || areaKept < 0.25f || cropW < 64 || cropH < 64) return null

        return Bitmap.createBitmap(source, cropL, cropT, cropW, cropH)
    }

    /**
     * Gentle OCR-safe exposure polish without halos or artificial sharpening artifacts.
     * Leaves well-exposed photos completely natural so fine ID text, stamps, and colors remain crisp.
     */
    fun enhanceDocumentQuality(source: Bitmap): Bitmap {
        val w = source.width
        val h = source.height
        val total = w * h
        val pixels = IntArray(total)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val hist = IntArray(256)
        val stride = max(1, total / 50_000)
        var sampled = 0
        var i = 0
        while (i < total) {
            val p = pixels[i]
            val r = (p ushr 16) and 0xFF
            val g = (p ushr 8) and 0xFF
            val b = p and 0xFF
            val y = (r * 77 + g * 150 + b * 29) ushr 8
            hist[y]++
            sampled++
            i += stride
        }

        val lowTarget = (sampled * 0.02f).toInt()
        val highTarget = (sampled * 0.98f).toInt()
        var acc = 0
        var pLow = 0
        var pHigh = 255
        for (v in 0..255) {
            acc += hist[v]
            if (acc >= lowTarget) {
                pLow = v
                break
            }
        }
        acc = 0
        for (v in 0..255) {
            acc += hist[v]
            if (acc >= highTarget) {
                pHigh = v
                break
            }
        }

        val range = (pHigh - pLow).coerceAtLeast(1)
        // Only apply a subtle polish when photo is genuinely flat/washed out (range < 185)
        if (range >= 185 || range < 35) {
            return source
        }

        val lut = IntArray(256) { v ->
            val stretched = ((v - pLow) * 255f / range).roundToInt().coerceIn(0, 255)
            // Gentle 35% blend prevents blowing out highlights or hurting OCR contrast
            (v * 65 + stretched * 35) / 100
        }

        val out = IntArray(total)
        for (idx in 0 until total) {
            val p = pixels[idx]
            val a = p and 0xFF000000.toInt()
            val r = lut[(p ushr 16) and 0xFF]
            val g = lut[(p ushr 8) and 0xFF]
            val b = lut[p and 0xFF]
            out[idx] = a or (r shl 16) or (g shl 8) or b
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun saveHighQualityJpeg(
        context: Context,
        bitmap: Bitmap,
        suggestedName: String?,
        suffix: String
    ): PersistedAttachment? {
        return try {
            val dir = File(context.filesDir, ATTACHMENTS_DIR).apply { mkdirs() }
            val file = File(dir, "doc_${UUID.randomUUID()}.jpg")
            val baos = ByteArrayOutputStream()
            val compressed = bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, baos)
            val rawBytes = baos.toByteArray()
            if (!compressed || rawBytes.isEmpty()) {
                return null
            }
            VaultCrypto.writeEncryptedFile(file, rawBytes)
            if (!file.exists() || file.length() <= 0L) {
                file.delete()
                return null
            }
            val safeBase = suggestedName
                ?.substringBeforeLast('.')
                ?.replace(Regex("[/\\\\:*?\"<>|]+"), "_")
                ?.replace("..", "_")
                ?.trim()
                ?.take(80)
                ?.takeIf { it.isNotBlank() }
                ?: "documento"
            PersistedAttachment(
                uri = Uri.fromFile(file).toString(),
                displayName = "${safeBase}_$suffix.jpg",
                mimeType = "image/jpeg",
                isPdf = false,
                savedLocally = true
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed saving encrypted high-quality JPEG: ${e.javaClass.simpleName}")
            null
        }
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxEdge: Int): Bitmap {
        val longest = max(bitmap.width, bitmap.height)
        if (longest <= maxEdge) return bitmap
        val ratio = maxEdge.toFloat() / longest.toFloat()
        val w = max(1, (bitmap.width * ratio).roundToInt())
        val h = max(1, (bitmap.height * ratio).roundToInt())
        return Bitmap.createScaledBitmap(bitmap, w, h, true)
    }

    private fun decodeHighResBitmap(context: Context, uri: Uri, maxEdge: Int): Bitmap? {
        val localFile = AttachmentStorageHelper.resolveLocalFile(uri)
        val isEncryptedLocal = localFile != null && localFile.exists() &&
            (AttachmentStorageHelper.isInsideAttachmentsDir(context, localFile) || VaultCrypto.isEncryptedFile(localFile))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val decoded = runCatching {
                val source = when {
                    isEncryptedLocal -> {
                        val plain = AttachmentStorageHelper.openSourceStream(context, uri)?.use { it.readBytes() }
                            ?: return@runCatching null
                        ImageDecoder.createSource(ByteBuffer.wrap(plain))
                    }
                    localFile != null && localFile.exists() -> {
                        ImageDecoder.createSource(localFile)
                    }
                    else -> {
                        ImageDecoder.createSource(context.contentResolver, uri)
                    }
                }
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val longest = max(info.size.width, info.size.height)
                    if (longest > maxEdge) {
                        val ratio = maxEdge.toFloat() / longest.toFloat()
                        decoder.setTargetSize(
                            max(1, (info.size.width * ratio).roundToInt()),
                            max(1, (info.size.height * ratio).roundToInt())
                        )
                    }
                }
            }.onFailure { e ->
                Log.w(TAG, "ImageDecoder failed during scan decode (${e.javaClass.simpleName}), trying BitmapFactory")
            }.getOrNull()
            if (decoded != null) return decoded
        }

        return try {
            val bytes = AttachmentStorageHelper.openSourceStream(context, uri)?.use { it.readBytes() }
                ?: return null
            if (bytes.isEmpty()) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / sample > maxEdge * 2) {
                sample *= 2
            }
            val raw = BitmapFactory.decodeByteArray(
                bytes,
                0,
                bytes.size,
                BitmapFactory.Options().apply { inSampleSize = sample }
            ) ?: return null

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

            val scale = min(1f, maxEdge.toFloat() / max(raw.width, raw.height).toFloat())
            if (degrees == 0f && scale >= 0.99f) {
                raw
            } else {
                val matrix = Matrix().apply {
                    if (scale < 0.99f) postScale(scale, scale)
                    if (degrees != 0f) postRotate(degrees)
                }
                val out = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
                if (out !== raw) raw.recycle()
                out
            }
        } catch (e: Exception) {
            Log.e(TAG, "BitmapFactory fallback failed during scan decode", e)
            null
        }
    }
}
