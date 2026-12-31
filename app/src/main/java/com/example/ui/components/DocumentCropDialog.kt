package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.i18n.LocalAppStrings
import com.example.util.CropCorner
import com.example.util.DocumentImageProcessor
import com.example.util.NormalizedCropRect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.min

private sealed interface CropDragMode {
    data class Corner(val corner: CropCorner) : CropDragMode
    data object Move : CropDragMode
}

/**
 * Full-screen interactive document crop dialog supporting:
 * - One-tap ISO/IEC 7810 ID-1 Cédula ratio lock (85.6 × 53.98 mm ≈ 1.586:1)
 * - Free-form manual corner & frame dragging
 * - One-tap automatic edge detection ("Auto")
 * - Full-image reset ("Completa")
 */
@Composable
fun DocumentCropDialog(
    bitmap: Bitmap,
    isCedula: Boolean,
    initialModeAuto: Boolean = false,
    onApply: (NormalizedCropRect) -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val primaryColor = MaterialTheme.colorScheme.primary

    var lockCedulaRatio by remember(bitmap, isCedula) { mutableStateOf(isCedula) }
    var isDetectingAuto by remember { mutableStateOf(false) }
    var helperMessage by remember(isCedula) {
        mutableStateOf(if (isCedula) strings.crop.hintCedula else strings.crop.hintGeneral)
    }

    var cropRect by remember(bitmap, isCedula) {
        mutableStateOf(
            if (isCedula) {
                DocumentImageProcessor.centeredAspectCrop(
                    sourceWidth = bitmap.width,
                    sourceHeight = bitmap.height,
                    targetAspect = DocumentImageProcessor.CEDULA_ASPECT_RATIO,
                    fillFraction = 0.90f
                )
            } else {
                val detected = if (initialModeAuto) {
                    DocumentImageProcessor.detectNormalizedDocumentRect(bitmap)
                } else {
                    null
                }
                detected ?: NormalizedCropRect(0.06f, 0.08f, 0.94f, 0.92f)
            }
        )
    }

    val currentCropState by rememberUpdatedState(cropRect)
    val currentLockedAspectState by rememberUpdatedState(
        if (lockCedulaRatio) DocumentImageProcessor.CEDULA_ASPECT_RATIO else null
    )

    val pixelBounds = remember(cropRect, bitmap.width, bitmap.height) {
        DocumentImageProcessor.cropRectToPixelBounds(cropRect, bitmap.width, bitmap.height)
    }
    val ratioLabel = remember(pixelBounds) {
        val ratio = pixelBounds.width().toFloat() / pixelBounds.height().coerceAtLeast(1).toFloat()
        String.format(Locale.US, "%d×%d px · %.2f:1", pixelBounds.width(), pixelBounds.height(), ratio)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            color = Color(0xFF0B1120),
            contentColor = Color.White,
            modifier = Modifier
                .fillMaxSize()
                .testTag("document_crop_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("crop_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = strings.cancel,
                            tint = Color.White
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isCedula) strings.crop.dialogTitleCedula else strings.crop.dialogTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = ratioLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Interactive crop canvas
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val containerW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                    val containerH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
                    val bmpAspect = bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1).toFloat()
                    val containerAspect = containerW / containerH

                    val imgRect = remember(containerW, containerH, bmpAspect) {
                        if (bmpAspect > containerAspect) {
                            val drawW = containerW
                            val drawH = drawW / bmpAspect
                            val offsetY = (containerH - drawH) * 0.5f
                            Rect(0f, offsetY, drawW, offsetY + drawH)
                        } else {
                            val drawH = containerH
                            val drawW = drawH * bmpAspect
                            val offsetX = (containerW - drawW) * 0.5f
                            Rect(offsetX, 0f, offsetX + drawW, drawH)
                        }
                    }

                    val latestImgRect by rememberUpdatedState(imgRect)
                    val handleHitPx = with(density) { 40.dp.toPx() }
                    val cornerLenPx = with(density) { 26.dp.toPx() }
                    val cornerStrokePx = with(density) { 4.dp.toPx() }
                    val borderStrokePx = with(density) { 1.5.dp.toPx() }
                    val gridStrokePx = with(density) { 1.dp.toPx() }
                    val dotRadiusPx = with(density) { 6.dp.toPx() }

                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = if (isCedula) strings.crop.dialogTitleCedula else strings.crop.dialogTitle,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )

                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("crop_canvas")
                            .pointerInput(bitmap, handleHitPx) {
                                var dragMode: CropDragMode? = null
                                detectDragGestures(
                                    onDragStart = { start ->
                                        val ir = latestImgRect
                                        val r = currentCropState
                                        val cropLeft = ir.left + r.left * ir.width
                                        val cropTop = ir.top + r.top * ir.height
                                        val cropRight = ir.left + r.right * ir.width
                                        val cropBottom = ir.top + r.bottom * ir.height

                                        val corners = listOf(
                                            CropCorner.TOP_LEFT to Offset(cropLeft, cropTop),
                                            CropCorner.TOP_RIGHT to Offset(cropRight, cropTop),
                                            CropCorner.BOTTOM_LEFT to Offset(cropLeft, cropBottom),
                                            CropCorner.BOTTOM_RIGHT to Offset(cropRight, cropBottom)
                                        )
                                        val nearest = corners.minByOrNull { (_, pos) ->
                                            hypot(start.x - pos.x, start.y - pos.y)
                                        }
                                        val nearestDist = nearest?.let { (_, pos) ->
                                            hypot(start.x - pos.x, start.y - pos.y)
                                        } ?: Float.MAX_VALUE

                                        dragMode = when {
                                            nearest != null && nearestDist <= handleHitPx ->
                                                CropDragMode.Corner(nearest.first)
                                            start.x in cropLeft..cropRight && start.y in cropTop..cropBottom ->
                                                CropDragMode.Move
                                            else -> null
                                        }
                                    },
                                    onDragEnd = { dragMode = null },
                                    onDragCancel = { dragMode = null },
                                    onDrag = { change, dragAmount ->
                                        val mode = dragMode ?: return@detectDragGestures
                                        change.consume()
                                        val ir = latestImgRect
                                        if (ir.width <= 1f || ir.height <= 1f) return@detectDragGestures

                                        when (mode) {
                                            is CropDragMode.Move -> {
                                                val dxNorm = dragAmount.x / ir.width
                                                val dyNorm = dragAmount.y / ir.height
                                                cropRect = DocumentImageProcessor.moveCropRect(
                                                    current = currentCropState,
                                                    dxNorm = dxNorm,
                                                    dyNorm = dyNorm
                                                )
                                            }
                                            is CropDragMode.Corner -> {
                                                val normX = (change.position.x - ir.left) / ir.width
                                                val normY = (change.position.y - ir.top) / ir.height
                                                cropRect = DocumentImageProcessor.resizeCropRect(
                                                    current = currentCropState,
                                                    corner = mode.corner,
                                                    newXNorm = normX,
                                                    newYNorm = normY,
                                                    sourceWidth = bitmap.width,
                                                    sourceHeight = bitmap.height,
                                                    lockedAspect = currentLockedAspectState
                                                )
                                            }
                                        }
                                    }
                                )
                            }
                    ) {
                        val cl = imgRect.left + cropRect.left * imgRect.width
                        val ct = imgRect.top + cropRect.top * imgRect.height
                        val cr = imgRect.left + cropRect.right * imgRect.width
                        val cb = imgRect.top + cropRect.bottom * imgRect.height
                        val cw = (cr - cl).coerceAtLeast(1f)
                        val ch = (cb - ct).coerceAtLeast(1f)

                        // Dim everything outside the crop rectangle using even-odd fill
                        val scrimPath = Path().apply {
                            fillType = PathFillType.EvenOdd
                            addRect(Rect(Offset.Zero, Size(size.width, size.height)))
                            addRect(Rect(Offset(cl, ct), Size(cw, ch)))
                        }
                        drawPath(path = scrimPath, color = Color.Black.copy(alpha = 0.62f))

                        // Rule-of-thirds subtle grid
                        val thirdW = cw / 3f
                        val thirdH = ch / 3f
                        val gridColor = Color.White.copy(alpha = 0.35f)
                        drawLine(gridColor, Offset(cl + thirdW, ct), Offset(cl + thirdW, cb), strokeWidth = gridStrokePx)
                        drawLine(gridColor, Offset(cl + thirdW * 2f, ct), Offset(cl + thirdW * 2f, cb), strokeWidth = gridStrokePx)
                        drawLine(gridColor, Offset(cl, ct + thirdH), Offset(cr, ct + thirdH), strokeWidth = gridStrokePx)
                        drawLine(gridColor, Offset(cl, ct + thirdH * 2f), Offset(cr, ct + thirdH * 2f), strokeWidth = gridStrokePx)

                        // Crisp outer border
                        drawRect(
                            color = Color.White.copy(alpha = 0.92f),
                            topLeft = Offset(cl, ct),
                            size = Size(cw, ch),
                            style = Stroke(width = borderStrokePx)
                        )

                        // Corner L-brackets for clear touch affordance
                        val len = min(cornerLenPx, min(cw, ch) * 0.35f)
                        val accentColor = if (lockCedulaRatio) Color(0xFF38BDF8) else Color.White
                        val bracketStroke = Stroke(
                            width = cornerStrokePx,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                        val brackets = listOf(
                            Path().apply {
                                moveTo(cl, ct + len)
                                lineTo(cl, ct)
                                lineTo(cl + len, ct)
                            },
                            Path().apply {
                                moveTo(cr - len, ct)
                                lineTo(cr, ct)
                                lineTo(cr, ct + len)
                            },
                            Path().apply {
                                moveTo(cl, cb - len)
                                lineTo(cl, cb)
                                lineTo(cl + len, cb)
                            },
                            Path().apply {
                                moveTo(cr - len, cb)
                                lineTo(cr, cb)
                                lineTo(cr, cb - len)
                            }
                        )
                        brackets.forEach { drawPath(it, color = accentColor, style = bracketStroke) }

                        // Subtle corner circles to reinforce draggability
                        listOf(
                            Offset(cl, ct),
                            Offset(cr, ct),
                            Offset(cl, cb),
                            Offset(cr, cb)
                        ).forEach { cornerPt ->
                            drawCircle(color = accentColor, radius = dotRadiusPx * 0.65f, center = cornerPt)
                        }
                    }
                }

                // Helper guidance text
                Text(
                    text = helperMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.80f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )

                // Preset chips (ID-1 Cédula ratio, Free-form, Auto-detect, Reset)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = lockCedulaRatio,
                        onClick = {
                            lockCedulaRatio = true
                            cropRect = DocumentImageProcessor.fitCropRectToAspect(
                                current = cropRect,
                                sourceWidth = bitmap.width,
                                sourceHeight = bitmap.height,
                                targetAspect = DocumentImageProcessor.CEDULA_ASPECT_RATIO
                            )
                            helperMessage = strings.crop.hintCedula
                        },
                        label = { Text(strings.crop.presetCedula, maxLines = 1) },
                        leadingIcon = {
                            Icon(Icons.Rounded.Badge, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = Color.White.copy(alpha = 0.10f),
                            labelColor = Color.White,
                            iconColor = Color.White,
                            selectedContainerColor = Color(0xFF0284C7),
                            selectedLabelColor = Color.White,
                            selectedLeadingIconColor = Color.White
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = lockCedulaRatio,
                            borderColor = Color.White.copy(alpha = 0.25f),
                            selectedBorderColor = Color(0xFF38BDF8)
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("crop_preset_cedula")
                    )

                    FilterChip(
                        selected = !lockCedulaRatio,
                        onClick = {
                            lockCedulaRatio = false
                            helperMessage = strings.crop.hintGeneral
                        },
                        label = { Text(strings.crop.presetFree, maxLines = 1) },
                        leadingIcon = {
                            Icon(Icons.Rounded.CropFree, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = Color.White.copy(alpha = 0.10f),
                            labelColor = Color.White,
                            iconColor = Color.White,
                            selectedContainerColor = Color(0xFF334155),
                            selectedLabelColor = Color.White,
                            selectedLeadingIconColor = Color.White
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = !lockCedulaRatio,
                            borderColor = Color.White.copy(alpha = 0.25f),
                            selectedBorderColor = Color.White.copy(alpha = 0.7f)
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("crop_preset_free")
                    )

                    FilterChip(
                        selected = false,
                        enabled = !isDetectingAuto,
                        onClick = {
                            scope.launch {
                                isDetectingAuto = true
                                val detected = withContext(Dispatchers.Default) {
                                    DocumentImageProcessor.detectNormalizedDocumentRect(bitmap)
                                }
                                isDetectingAuto = false
                                if (detected != null) {
                                    lockCedulaRatio = false
                                    cropRect = detected
                                    helperMessage = strings.crop.autoAppliedHint
                                } else {
                                    cropRect = if (lockCedulaRatio) {
                                        DocumentImageProcessor.centeredAspectCrop(
                                            sourceWidth = bitmap.width,
                                            sourceHeight = bitmap.height,
                                            targetAspect = DocumentImageProcessor.CEDULA_ASPECT_RATIO,
                                            fillFraction = 0.90f
                                        )
                                    } else {
                                        cropRect
                                    }
                                    helperMessage = strings.crop.autoNotFoundHint
                                }
                            }
                        },
                        label = { Text(strings.crop.presetAuto, maxLines = 1) },
                        leadingIcon = {
                            Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = Color.White.copy(alpha = 0.10f),
                            labelColor = Color.White,
                            iconColor = Color.White
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = false,
                            borderColor = Color.White.copy(alpha = 0.25f)
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("crop_preset_auto")
                    )

                    FilterChip(
                        selected = false,
                        onClick = {
                            lockCedulaRatio = false
                            cropRect = NormalizedCropRect.FULL
                            helperMessage = strings.crop.hintGeneral
                        },
                        label = { Text(strings.crop.presetReset, maxLines = 1) },
                        leadingIcon = {
                            Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = Color.White.copy(alpha = 0.10f),
                            labelColor = Color.White,
                            iconColor = Color.White
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = false,
                            borderColor = Color.White.copy(alpha = 0.25f)
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("crop_preset_reset")
                    )
                }

                // Bottom action buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("crop_cancel_button")
                    ) {
                        Text(strings.cancel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Button(
                        onClick = { onApply(cropRect) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = primaryColor,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("crop_apply_button")
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.crop.applyButton, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
