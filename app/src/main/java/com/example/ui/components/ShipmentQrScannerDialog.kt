package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.mlkit.vision.MlKitAnalyzer
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import android.net.Uri
import java.io.File
import java.util.UUID
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.IdgitalNavy
import com.example.util.AppLockGuard
import com.example.util.ParsedParcelQr
import com.example.util.ParcelQrParser
import com.example.util.QrImageDecoder
import com.example.util.ShipmentLabelAnalyzer
import com.google.mlkit.vision.barcode.BarcodeScanning
import kotlinx.coroutines.launch

@Composable
fun ShipmentQrScannerDialog(
    onDismiss: () -> Unit,
    onQrScanned: (ParsedParcelQr) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val s = LocalAppStrings.current.shipments

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var torchEnabled by remember { mutableStateOf(false) }
    var isAnalyzingImage by remember { mutableStateOf(false) }
    var inlineError by remember { mutableStateOf<String?>(null) }
    var cameraUnavailable by remember { mutableStateOf(false) }
    var deliveredResult by remember { mutableStateOf(false) }
    var activeCameraController by remember { mutableStateOf<LifecycleCameraController?>(null) }
    var pendingConsentUri by remember { mutableStateOf<Uri?>(null) }
    var showAiConsentDialog by remember { mutableStateOf(false) }

    fun deliverParsedResult(parsed: ParsedParcelQr) {
        if (deliveredResult) return
        if (parsed.rawValue.isNotBlank() || parsed.hasStructuredData) {
            deliveredResult = true
            onQrScanned(parsed)
        }
    }

    fun deliverRawValue(raw: String) {
        if (deliveredResult || isAnalyzingImage) return
        deliverParsedResult(ParcelQrParser.parse(raw))
    }

    fun executeImageAnalysis(uri: Uri) {
        inlineError = null
        isAnalyzingImage = true
        scope.launch {
            try {
                val result = ShipmentLabelAnalyzer.analyzeFromUri(context, uri)
                isAnalyzingImage = false
                result.onSuccess { parsed ->
                    deliverParsedResult(parsed)
                }.onFailure { err ->
                    inlineError = when (err) {
                        is NoSuchElementException -> s.labelScanNotFound
                        else -> err.localizedMessage?.takeIf { it.isNotBlank() && it != "IMAGE_DECODE_FAILED" }
                            ?: s.labelScanNotFound
                    }
                }
            } finally {
                com.example.util.VaultCrypto.deleteTempScanUri(context, uri)
            }
        }
    }

    fun analyzeImageUri(uri: Uri) {
        if (com.example.data.legal.AiPrivacyConsentStore.hasConsented(
                context,
                com.example.data.legal.AiConsentPurpose.SHIPMENT_LABEL_SCAN
            )
        ) {
            executeImageAnalysis(uri)
        } else {
            isAnalyzingImage = false
            pendingConsentUri = uri
            showAiConsentDialog = true
        }
    }

    if (showAiConsentDialog) {
        val targetUri = pendingConsentUri
        val isSpanish = LocalAppStrings.current.cancel == "Cancelar"
        com.example.data.legal.AiPhotoConsentDialog(
            purpose = com.example.data.legal.AiConsentPurpose.SHIPMENT_LABEL_SCAN,
            isSpanish = isSpanish,
            onAccept = {
                com.example.data.legal.AiPrivacyConsentStore.recordConsent(
                    context,
                    com.example.data.legal.AiConsentPurpose.SHIPMENT_LABEL_SCAN
                )
                showAiConsentDialog = false
                pendingConsentUri = null
                if (targetUri != null) executeImageAnalysis(targetUri)
            },
            onDecline = {
                showAiConsentDialog = false
                pendingConsentUri = null
                com.example.util.VaultCrypto.deleteTempScanUri(context, targetUri)
            }
        )
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        analyzeImageUri(uri)
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF060B17))
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            if (hasCameraPermission && !cameraUnavailable) {
                val cameraController = remember(context) {
                    LifecycleCameraController(context).apply {
                        cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
                        setEnabledUseCases(
                            CameraController.IMAGE_ANALYSIS or CameraController.IMAGE_CAPTURE
                        )
                    }
                }
                val scanner = remember { BarcodeScanning.getClient(QrImageDecoder.buildScannerOptions()) }
                val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }

                DisposableEffect(lifecycleOwner, cameraController, scanner) {
                    activeCameraController = cameraController
                    runCatching {
                        cameraController.bindToLifecycle(lifecycleOwner)
                        cameraController.setImageAnalysisAnalyzer(
                            mainExecutor,
                            MlKitAnalyzer(
                                listOf(scanner),
                                CameraController.COORDINATE_SYSTEM_VIEW_REFERENCED,
                                mainExecutor
                            ) { result ->
                                if (isAnalyzingImage || deliveredResult) return@MlKitAnalyzer
                                val value = result?.getValue(scanner)
                                    ?.firstNotNullOfOrNull { it.rawValue?.trim()?.takeIf(String::isNotEmpty) }
                                if (value != null) {
                                    deliverRawValue(value)
                                }
                            }
                        )
                    }.onFailure {
                        cameraUnavailable = true
                        inlineError = s.qrPermissionDesc
                    }
                    onDispose {
                        if (activeCameraController === cameraController) {
                            activeCameraController = null
                        }
                        runCatching { cameraController.clearImageAnalysisAnalyzer() }
                        runCatching { cameraController.enableTorch(false) }
                        runCatching { cameraController.unbind() }
                        runCatching { scanner.close() }
                    }
                }

                LaunchedEffect(torchEnabled) {
                    runCatching { cameraController.enableTorch(torchEnabled) }
                }

                AndroidView(
                    factory = { ctx ->
                        PreviewView(ctx).apply {
                            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                            scaleType = PreviewView.ScaleType.FILL_CENTER
                            controller = cameraController
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )

                // Dark scrim with transparent rounded QR reticle cutout + white corner brackets
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                ) {
                    drawRect(Color.Black.copy(alpha = 0.56f))
                    val side = (minOf(size.width, size.height) * 0.66f).coerceIn(180f, 760f)
                    val left = (size.width - side) / 2f
                    val top = (size.height - side) / 2f - 40f
                    val radius = 36f
                    drawRoundRect(
                        color = Color.Transparent,
                        topLeft = Offset(left, top),
                        size = Size(side, side),
                        cornerRadius = CornerRadius(radius, radius),
                        blendMode = BlendMode.Clear
                    )
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.35f),
                        topLeft = Offset(left, top),
                        size = Size(side, side),
                        cornerRadius = CornerRadius(radius, radius),
                        style = Stroke(width = 3f)
                    )
                    val corner = side * 0.16f
                    val stroke = Stroke(width = 9f, cap = StrokeCap.Round)
                    val c = Color(0xFF60A5FA)
                    // Top-left
                    drawLine(c, Offset(left, top + corner), Offset(left, top + 18f), stroke.width, StrokeCap.Round)
                    drawLine(c, Offset(left + 18f, top), Offset(left + corner, top), stroke.width, StrokeCap.Round)
                    // Top-right
                    drawLine(c, Offset(left + side - corner, top), Offset(left + side - 18f, top), stroke.width, StrokeCap.Round)
                    drawLine(c, Offset(left + side, top + 18f), Offset(left + side, top + corner), stroke.width, StrokeCap.Round)
                    // Bottom-left
                    drawLine(c, Offset(left, top + side - corner), Offset(left, top + side - 18f), stroke.width, StrokeCap.Round)
                    drawLine(c, Offset(left + 18f, top + side), Offset(left + corner, top + side), stroke.width, StrokeCap.Round)
                    // Bottom-right
                    drawLine(c, Offset(left + side - corner, top + side), Offset(left + side - 18f, top + side), stroke.width, StrokeCap.Round)
                    drawLine(c, Offset(left + side, top + side - corner), Offset(left + side, top + side - 18f), stroke.width, StrokeCap.Round)
                }
            } else {
                // Camera permission fallback card (still lets user pick QR from gallery!)
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 28.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.12f),
                        modifier = Modifier.size(84.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.CameraAlt,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(38.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                    Text(
                        text = s.qrPermissionTitle,
                        style = MaterialTheme.typography.headlineSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = s.qrPermissionDesc,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.78f),
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(22.dp))
                    if (!cameraUnavailable) {
                        Button(
                            onClick = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = IdgitalNavy),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("grant_camera_qr_button")
                        ) {
                            Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(s.qrPermissionAction, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalIconButton(
                    onClick = onDismiss,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = Color.Black.copy(alpha = 0.52f),
                        contentColor = Color.White
                    ),
                    modifier = Modifier.testTag("close_qr_scanner_button")
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = s.qrScannerTitle)
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.QrCodeScanner,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = s.qrScannerTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }

                if (hasCameraPermission && !cameraUnavailable) {
                    FilledTonalIconButton(
                        onClick = { torchEnabled = !torchEnabled },
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = if (torchEnabled) Color.White else Color.Black.copy(alpha = 0.52f),
                            contentColor = if (torchEnabled) IdgitalNavy else Color.White
                        ),
                        modifier = Modifier.testTag("toggle_qr_torch_button")
                    ) {
                        Icon(
                            imageVector = if (torchEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                            contentDescription = s.qrToggleFlash
                        )
                    }
                } else {
                    Spacer(Modifier.size(48.dp))
                }
            }

            // Bottom panel: hint + error + gallery picker button
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 20.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (isAnalyzingImage) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color.Black.copy(alpha = 0.72f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(s.labelDecodingImage, color = Color.White, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                } else if (inlineError != null) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFF7F1D1D).copy(alpha = 0.92f)
                    ) {
                        Text(
                            text = inlineError.orEmpty(),
                            color = Color.White,
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                    }
                } else if (hasCameraPermission && !cameraUnavailable) {
                    Text(
                        text = s.qrScannerHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.88f),
                        textAlign = TextAlign.Center
                    )
                }

                if (hasCameraPermission && !cameraUnavailable) {
                    Button(
                        onClick = {
                            val controller = activeCameraController ?: return@Button
                            inlineError = null
                            isAnalyzingImage = true
                            val dir = File(context.cacheDir, "scan_photos").apply { mkdirs() }
                            val photoFile = File(dir, "label_${UUID.randomUUID()}.jpg")
                            val outputOptions = ImageCapture.OutputFileOptions.Builder(photoFile).build()
                            val executor = ContextCompat.getMainExecutor(context)
                            runCatching {
                                controller.takePicture(
                                    outputOptions,
                                    executor,
                                    object : ImageCapture.OnImageSavedCallback {
                                        override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                                            analyzeImageUri(Uri.fromFile(photoFile))
                                        }

                                        override fun onError(exception: ImageCaptureException) {
                                            isAnalyzingImage = false
                                            inlineError = s.labelScanNotFound
                                        }
                                    }
                                )
                            }.onFailure {
                                isAnalyzingImage = false
                                inlineError = s.labelScanNotFound
                            }
                        },
                        enabled = !isAnalyzingImage,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = IdgitalNavy
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("capture_label_photo_button")
                    ) {
                        Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(s.captureLabelPhotoButton, fontWeight = FontWeight.Bold)
                    }
                }

                OutlinedButton(
                    onClick = {
                        inlineError = null
                        AppLockGuard.suppressNextRelock()
                        galleryLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    enabled = !isAnalyzingImage,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.55f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = Color.Black.copy(alpha = 0.48f),
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("pick_qr_from_gallery_button")
                ) {
                    Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(s.pickQrImageButton, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
