package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.FactCheck
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhotoCameraFront
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RemoveRedEye
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.ai.DocumentScannerService
import com.example.data.ai.KycFaceVerifierService
import com.example.data.kyc.KycEligibility
import com.example.data.kyc.KycRecord
import com.example.data.kyc.KycStatus
import com.example.data.kyc.evaluateKycEligibility
import com.example.data.model.DigitalDocument
import com.example.ui.components.DocumentCropDialog
import com.example.ui.i18n.LocalAppStrings
import com.example.util.DocumentImageProcessor
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.IdgitalNavy
import com.example.ui.theme.IdgitalNavySoft
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.VerifiedEmerald
import com.example.ui.theme.WarningAmber
import com.example.util.AppLockGuard
import com.example.util.AttachmentStorageHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class KycPhase {
    REQUIREMENTS,
    FACE_CHECK,
    VERIFIED,
    REJECTED
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KycVerificationScreen(
    documents: List<DigitalDocument>,
    currentRecord: KycRecord,
    isSpanish: Boolean,
    onKycUpdated: (KycRecord) -> Unit,
    onNavigateToDocuments: (openEditor: Boolean) -> Unit,
    onUpdateDocument: (DigitalDocument) -> Unit = {},
    onBack: () -> Unit,
    screenshotProtectionEnabled: Boolean = true,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val strings = LocalAppStrings.current
    val kycStrings = strings.kyc
    val verifier = remember { KycFaceVerifierService() }
    val activity = context as? android.app.Activity

    DisposableEffect(activity, screenshotProtectionEnabled) {
        if (screenshotProtectionEnabled) {
            com.example.util.SecureWindowGuard.acquire(activity)
        }
        onDispose {
            if (screenshotProtectionEnabled) {
                com.example.util.SecureWindowGuard.release(activity)
            }
        }
    }

    val eligibility by produceState(
        initialValue = KycEligibility(),
        key1 = documents
    ) {
        value = withContext(Dispatchers.IO) { evaluateKycEligibility(documents) }
    }

    var phase by remember(currentRecord.status) {
        mutableStateOf(
            when {
                currentRecord.isVerified -> KycPhase.VERIFIED
                else -> KycPhase.REQUIREMENTS
            }
        )
    }

    var cedulaBitmap by remember(eligibility.cedulaDoc?.id, eligibility.cedulaDoc?.attachmentUri) {
        mutableStateOf<Bitmap?>(null)
    }
    var isLoadingCedula by remember { mutableStateOf(false) }

    var pendingCaptureUri by remember { mutableStateOf<Uri?>(null) }
    var selfieUri by remember { mutableStateOf<Uri?>(null) }
    var selfieBitmap by remember { mutableStateOf<Bitmap?>(null) }

    var isVerifying by remember { mutableStateOf(false) }
    var isUpdatingCedula by remember { mutableStateOf(false) }
    var inlineError by remember { mutableStateOf<String?>(null) }
    var lastFailureReason by remember { mutableStateOf(currentRecord.summary) }
    var lastConfidence by remember { mutableStateOf(currentRecord.confidenceScore) }
    var showAiConsentDialog by remember { mutableStateOf(false) }
    var showCedulaSourceDialog by remember { mutableStateOf(false) }
    var pendingCedulaCaptureUri by remember { mutableStateOf<Uri?>(null) }
    var pendingCameraAction by remember { mutableStateOf("selfie") }
    var pendingCropBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var pendingCropDoc by remember { mutableStateOf<DigitalDocument?>(null) }
    var pendingCropSourceUri by remember { mutableStateOf<String?>(null) }

    // Load Cédula portrait preview when a readable attachment exists.
    LaunchedEffect(eligibility.cedulaDoc?.id, eligibility.cedulaDoc?.attachmentUri, eligibility.cedulaHasReadablePhoto) {
        val cedulaDoc = eligibility.cedulaDoc
        if (eligibility.cedulaHasReadablePhoto && cedulaDoc != null) {
            isLoadingCedula = true
            cedulaBitmap = KycFaceVerifierService.loadDocumentBitmap(
                context = context,
                attachmentUri = cedulaDoc.attachmentUri,
                mimeType = cedulaDoc.attachmentMimeType
            )
            isLoadingCedula = false
        } else {
            cedulaBitmap = null
        }
    }

    // Always clean up temporary capture files when leaving this screen.
    DisposableEffect(Unit) {
        onDispose {
            KycFaceVerifierService.deleteTemporaryCapture(context, pendingCaptureUri)
            KycFaceVerifierService.deleteTemporaryCapture(context, selfieUri)
            KycFaceVerifierService.deleteTemporaryCapture(context, pendingCedulaCaptureUri)
        }
    }

    fun persistAndReplaceCedulaPhoto(sourceUri: Uri, cleanupTemp: Boolean) {
        val currentCedula = eligibility.cedulaDoc ?: run {
            if (cleanupTemp) KycFaceVerifierService.deleteTemporaryCapture(context, sourceUri)
            return
        }
        scope.launch {
            isUpdatingCedula = true
            inlineError = null
            val mimeType = runCatching { context.contentResolver.getType(sourceUri) }.getOrNull()
                ?.takeIf { it.isNotBlank() } ?: "image/jpeg"
            val persisted = withContext(Dispatchers.IO) {
                AttachmentStorageHelper.persistAttachmentLocally(
                    context = context,
                    sourceUri = sourceUri,
                    displayName = "cedula_${currentCedula.id}.jpg",
                    mimeType = mimeType
                )
            }
            if (cleanupTemp) {
                KycFaceVerifierService.deleteTemporaryCapture(context, sourceUri)
            }
            if (persisted == null) {
                isUpdatingCedula = false
                inlineError = kycStrings.cedulaLoadError
                return@launch
            }

            // Safely remove old vaulted file if replaced by a different local path
            val oldUriRaw = currentCedula.attachmentUri
            if (!oldUriRaw.isNullOrBlank() && oldUriRaw != persisted.uri) {
                withContext(Dispatchers.IO) {
                    runCatching {
                        val oldFile = AttachmentStorageHelper.resolveLocalFile(Uri.parse(oldUriRaw))
                        if (oldFile != null && oldFile.exists() && AttachmentStorageHelper.isInsideAttachmentsDir(context, oldFile)) {
                            oldFile.delete()
                        }
                    }
                }
            }

            val updatedDoc = currentCedula.copy(
                attachmentUri = persisted.uri,
                attachmentName = persisted.displayName,
                attachmentMimeType = persisted.mimeType,
                updatedAt = System.currentTimeMillis()
            )
            onUpdateDocument(updatedDoc)
            cedulaBitmap = KycFaceVerifierService.loadDocumentBitmap(
                context = context,
                attachmentUri = persisted.uri,
                mimeType = persisted.mimeType
            )
            val editableBmp = DocumentImageProcessor.loadBitmapForEditing(
                context = context,
                attachmentUri = persisted.uri
            )
            isUpdatingCedula = false
            if (editableBmp != null) {
                pendingCropDoc = updatedDoc
                pendingCropSourceUri = persisted.uri
                pendingCropBitmap = editableBmp
            }
        }
    }

    val activeKycCropBitmap = pendingCropBitmap
    val activeKycCropDoc = pendingCropDoc
    val activeKycCropSourceUri = pendingCropSourceUri
    if (activeKycCropBitmap != null && activeKycCropDoc != null && activeKycCropSourceUri != null) {
        DocumentCropDialog(
            bitmap = activeKycCropBitmap,
            isCedula = true,
            initialModeAuto = false,
            onApply = { rect ->
                pendingCropBitmap = null
                pendingCropDoc = null
                pendingCropSourceUri = null
                scope.launch {
                    isUpdatingCedula = true
                    val cropped = DocumentImageProcessor.cropSavedAttachment(
                        context = context,
                        attachmentUri = activeKycCropSourceUri,
                        displayName = activeKycCropDoc.attachmentName,
                        cropRect = rect,
                        enhance = false
                    )
                    if (cropped != null) {
                        val (saved, preview) = cropped
                        withContext(Dispatchers.IO) {
                            runCatching {
                                val oldFile = AttachmentStorageHelper.resolveLocalFile(Uri.parse(activeKycCropSourceUri))
                                if (oldFile != null && oldFile.exists() &&
                                    oldFile.absolutePath != AttachmentStorageHelper.resolveLocalFile(Uri.parse(saved.uri))?.absolutePath &&
                                    AttachmentStorageHelper.isInsideAttachmentsDir(context, oldFile)
                                ) {
                                    oldFile.delete()
                                }
                            }
                        }
                        val croppedDoc = activeKycCropDoc.copy(
                            attachmentUri = saved.uri,
                            attachmentName = saved.displayName,
                            attachmentMimeType = saved.mimeType,
                            updatedAt = System.currentTimeMillis()
                        )
                        onUpdateDocument(croppedDoc)
                        cedulaBitmap = preview
                    }
                    isUpdatingCedula = false
                }
            },
            onDismiss = {
                pendingCropBitmap = null
                pendingCropDoc = null
                pendingCropSourceUri = null
            }
        )
    }

    val takeCedulaPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCedulaCaptureUri
        pendingCedulaCaptureUri = null
        if (success && uri != null) {
            persistAndReplaceCedulaPhoto(uri, cleanupTemp = true)
        } else {
            KycFaceVerifierService.deleteTemporaryCapture(context, uri)
        }
    }

    val pickCedulaGalleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            persistAndReplaceCedulaPhoto(uri, cleanupTemp = false)
        }
    }

    val takeSelfieLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCaptureUri
        if (success && uri != null) {
            val previousUri = selfieUri
            selfieUri = uri
            inlineError = null
            scope.launch {
                val decoded = DocumentScannerService.decodeScaledBitmap(context, uri, maxEdgePx = 1024)
                if (decoded != null) {
                    selfieBitmap = decoded
                } else {
                    inlineError = kycStrings.selfieCaptureError
                }
                if (previousUri != null && previousUri != uri) {
                    KycFaceVerifierService.deleteTemporaryCapture(context, previousUri)
                }
            }
        } else {
            KycFaceVerifierService.deleteTemporaryCapture(context, uri)
        }
        pendingCaptureUri = null
    }

    fun launchCameraForSelfie() {
        inlineError = null
        val uri = DocumentScannerService.createCameraCaptureUri(context)
        pendingCaptureUri = uri
        AppLockGuard.suppressNextRelock()
        takeSelfieLauncher.launch(uri)
    }

    fun launchCameraForCedula() {
        inlineError = null
        val uri = DocumentScannerService.createCameraCaptureUri(context)
        pendingCedulaCaptureUri = uri
        AppLockGuard.suppressNextRelock()
        takeCedulaPhotoLauncher.launch(uri)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            if (pendingCameraAction == "cedula") {
                launchCameraForCedula()
            } else {
                launchCameraForSelfie()
            }
        } else {
            inlineError = kycStrings.cameraPermissionDenied
        }
    }

    fun requestSelfieCapture() {
        pendingCameraAction = "selfie"
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPermission) {
            launchCameraForSelfie()
        } else {
            AppLockGuard.suppressNextRelock()
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    fun requestCedulaCameraCapture() {
        pendingCameraAction = "cedula"
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPermission) {
            launchCameraForCedula()
        } else {
            AppLockGuard.suppressNextRelock()
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    fun executeVerification() {
        val cedulaDoc = eligibility.cedulaDoc ?: return
        val rifDoc = eligibility.rifDoc ?: return
        val liveSelfie = selfieBitmap ?: return

        scope.launch {
            isVerifying = true
            inlineError = null

            val refCedula = cedulaBitmap ?: KycFaceVerifierService.loadDocumentBitmap(
                context = context,
                attachmentUri = cedulaDoc.attachmentUri,
                mimeType = cedulaDoc.attachmentMimeType
            )?.also { cedulaBitmap = it }

            if (refCedula == null) {
                isVerifying = false
                inlineError = kycStrings.cedulaLoadError
                return@launch
            }

            val result = verifier.verifyFaceMatch(
                cedulaBitmap = refCedula,
                selfieBitmap = liveSelfie,
                isSpanish = isSpanish
            )

            // Remove temporary selfie photo immediately after comparison finishes.
            KycFaceVerifierService.deleteTemporaryCapture(context, selfieUri)
            selfieUri = null
            isVerifying = false

            result.onSuccess { match ->
                lastConfidence = match.confidenceScore
                if (match.matched) {
                    val record = KycRecord(
                        status = KycStatus.VERIFIED,
                        verifiedAt = System.currentTimeMillis(),
                        confidenceScore = match.confidenceScore,
                        cedulaDocId = cedulaDoc.id,
                        rifDocId = rifDoc.id,
                        cedulaNumber = cedulaDoc.documentNumber,
                        rifNumber = rifDoc.documentNumber,
                        holderName = cedulaDoc.holderName.ifBlank { rifDoc.holderName },
                        summary = match.summary.ifBlank { kycStrings.verifiedSubtitle },
                    )
                    onKycUpdated(record)
                    phase = KycPhase.VERIFIED
                } else {
                    val reason = match.failureReason.ifBlank {
                        match.summary.ifBlank { kycStrings.rejectedFallback }
                    }
                    lastFailureReason = reason
                    val record = KycRecord(
                        status = KycStatus.REJECTED,
                        verifiedAt = System.currentTimeMillis(),
                        confidenceScore = match.confidenceScore,
                        cedulaDocId = cedulaDoc.id,
                        rifDocId = rifDoc.id,
                        cedulaNumber = cedulaDoc.documentNumber,
                        rifNumber = rifDoc.documentNumber,
                        holderName = cedulaDoc.holderName.ifBlank { rifDoc.holderName },
                        summary = reason,
                    )
                    onKycUpdated(record)
                    phase = KycPhase.REJECTED
                }
            }.onFailure { err ->
                inlineError = err.message ?: kycStrings.rejectedFallback
            }
        }
    }

    fun runVerification() {
        if (com.example.data.legal.AiPrivacyConsentStore.hasConsented(
                context,
                com.example.data.legal.AiConsentPurpose.KYC_FACE_MATCH
            )
        ) {
            executeVerification()
        } else {
            showAiConsentDialog = true
        }
    }

    if (showAiConsentDialog) {
        com.example.data.legal.AiPhotoConsentDialog(
            purpose = com.example.data.legal.AiConsentPurpose.KYC_FACE_MATCH,
            isSpanish = isSpanish,
            onAccept = {
                com.example.data.legal.AiPrivacyConsentStore.recordConsent(
                    context,
                    com.example.data.legal.AiConsentPurpose.KYC_FACE_MATCH
                )
                showAiConsentDialog = false
                executeVerification()
            },
            onDecline = {
                showAiConsentDialog = false
            }
        )
    }

    if (showCedulaSourceDialog) {
        AlertDialog(
            onDismissRequest = { showCedulaSourceDialog = false },
            title = { Text(kycStrings.updateCedulaPhotoButton) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            showCedulaSourceDialog = false
                            requestCedulaCameraCapture()
                        },
                        modifier = Modifier.fillMaxWidth().testTag("kyc_cedula_camera_option")
                    ) {
                        Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(kycStrings.takeCedulaPhotoButton)
                    }
                    OutlinedButton(
                        onClick = {
                            showCedulaSourceDialog = false
                            AppLockGuard.suppressNextRelock()
                            pickCedulaGalleryLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier.fillMaxWidth().testTag("kyc_cedula_gallery_option")
                    ) {
                        Icon(Icons.Rounded.Badge, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(kycStrings.chooseCedulaFromGallery)
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showCedulaSourceDialog = false }) {
                    Text(strings.cancel)
                }
            }
        )
    }

    BackHandler(enabled = true) {
        if (isVerifying) return@BackHandler
        when (phase) {
            KycPhase.FACE_CHECK -> phase = KycPhase.REQUIREMENTS
            KycPhase.REJECTED -> phase = KycPhase.FACE_CHECK
            else -> onBack()
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = kycStrings.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (!isVerifying) {
                                when (phase) {
                                    KycPhase.FACE_CHECK -> phase = KycPhase.REQUIREMENTS
                                    KycPhase.REJECTED -> phase = KycPhase.FACE_CHECK
                                    else -> onBack()
                                }
                            }
                        },
                        modifier = Modifier.testTag("kyc_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = strings.cancel
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item {
                    KycStepIndicator(
                        cedulaDone = eligibility.hasCedula && eligibility.cedulaHasReadablePhoto,
                        rifDone = eligibility.hasRif,
                        faceDone = phase == KycPhase.VERIFIED,
                        faceActive = phase == KycPhase.FACE_CHECK || phase == KycPhase.REJECTED
                    )
                }

                item {
                    AnimatedContent(
                        targetState = phase,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "kyc_phase_transition"
                    ) { activePhase ->
                        when (activePhase) {
                            KycPhase.REQUIREMENTS -> RequirementsPhaseContent(
                                eligibility = eligibility,
                                onAddOrFixCedula = {
                                    if (eligibility.hasCedula) {
                                        showCedulaSourceDialog = true
                                    } else {
                                        onNavigateToDocuments(true)
                                    }
                                },
                                onAddRif = { onNavigateToDocuments(!eligibility.hasRif) },
                                onProceedToFaceCheck = {
                                    inlineError = null
                                    phase = KycPhase.FACE_CHECK
                                }
                            )

                            KycPhase.FACE_CHECK -> FaceCheckPhaseContent(
                                cedulaBitmap = cedulaBitmap,
                                isLoadingCedula = isLoadingCedula || isUpdatingCedula,
                                selfieBitmap = selfieBitmap,
                                isVerifying = isVerifying,
                                errorMessage = inlineError ?: if (!isLoadingCedula && !isUpdatingCedula && cedulaBitmap == null) {
                                    kycStrings.cedulaLoadError
                                } else null,
                                onUpdateCedulaPhoto = { showCedulaSourceDialog = true },
                                onTakeSelfie = { requestSelfieCapture() },
                                onVerify = { runVerification() },
                                onBackToRequirements = {
                                    inlineError = null
                                    phase = KycPhase.REQUIREMENTS
                                }
                            )

                            KycPhase.VERIFIED -> VerifiedPhaseContent(
                                record = currentRecord,
                                isSpanish = isSpanish,
                                onReturnHome = onBack,
                                onReverify = {
                                    selfieBitmap = null
                                    inlineError = null
                                    phase = if (eligibility.canStartFaceCheck) {
                                        KycPhase.FACE_CHECK
                                    } else {
                                        KycPhase.REQUIREMENTS
                                    }
                                }
                            )

                            KycPhase.REJECTED -> RejectedPhaseContent(
                                reason = lastFailureReason.ifBlank { kycStrings.rejectedFallback },
                                confidenceScore = lastConfidence,
                                onRetrySelfie = {
                                    selfieBitmap = null
                                    inlineError = null
                                    phase = KycPhase.FACE_CHECK
                                },
                                onBackToRequirements = {
                                    inlineError = null
                                    phase = KycPhase.REQUIREMENTS
                                }
                            )
                        }
                    }
                }

                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = kycStrings.privacyNote,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
private fun KycStepIndicator(
    cedulaDone: Boolean,
    rifDone: Boolean,
    faceDone: Boolean,
    faceActive: Boolean,
) {
    val kycStrings = LocalAppStrings.current.kyc
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            KycStepDot(
                label = kycStrings.stepCedulaShort,
                done = cedulaDone,
                active = !cedulaDone && !faceDone,
                modifier = Modifier.weight(1f)
            )
            HorizontalDivider(
                modifier = Modifier
                    .width(20.dp)
                    .padding(bottom = 18.dp),
                color = if (cedulaDone) VerifiedEmerald else MaterialTheme.colorScheme.outlineVariant,
                thickness = 2.dp
            )
            KycStepDot(
                label = kycStrings.stepRifShort,
                done = rifDone,
                active = cedulaDone && !rifDone && !faceDone,
                modifier = Modifier.weight(1f)
            )
            HorizontalDivider(
                modifier = Modifier
                    .width(20.dp)
                    .padding(bottom = 18.dp),
                color = if (rifDone) VerifiedEmerald else MaterialTheme.colorScheme.outlineVariant,
                thickness = 2.dp
            )
            KycStepDot(
                label = kycStrings.stepFaceShort,
                done = faceDone,
                active = faceActive && !faceDone,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun KycStepDot(
    label: String,
    done: Boolean,
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    val bgColor = when {
        done -> VerifiedEmerald
        active -> IdgitalNavy
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val fgColor = if (done || active) Color.White else MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(bgColor),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (done) Icons.Rounded.CheckCircle else Icons.Rounded.Shield,
                contentDescription = null,
                tint = fgColor,
                modifier = Modifier.size(16.dp)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (done || active) FontWeight.SemiBold else FontWeight.Normal,
            color = if (done) VerifiedEmerald else if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun RequirementsPhaseContent(
    eligibility: KycEligibility,
    onAddOrFixCedula: () -> Unit,
    onAddRif: () -> Unit,
    onProceedToFaceCheck: () -> Unit,
) {
    val kycStrings = LocalAppStrings.current.kyc

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Hero intro
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = IdgitalNavy,
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.linearGradient(listOf(IdgitalNavy, IdgitalNavySoft)))
                    .padding(20.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FactCheck,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = kycStrings.reqSectionTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = kycStrings.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.82f)
                        )
                    }
                }
            }
        }

        // Prerequisite 1: Cédula de Identidad (with readable photo)
        val cedulaOk = eligibility.hasCedula && eligibility.cedulaHasReadablePhoto
        KycPrerequisiteCard(
            title = kycStrings.reqCedulaTitle,
            subtitle = when {
                cedulaOk -> listOfNotNull(
                    eligibility.cedulaDoc?.documentNumber?.takeIf { it.isNotBlank() },
                    kycStrings.reqCedulaLoaded
                ).joinToString(" · ")
                eligibility.hasCedula -> kycStrings.reqCedulaMissingPhoto
                else -> kycStrings.reqCedulaMissing
            },
            completed = cedulaOk,
            warning = eligibility.hasCedula && !eligibility.cedulaHasReadablePhoto,
            icon = Icons.Rounded.Badge,
            actionLabel = when {
                cedulaOk -> null
                eligibility.hasCedula -> kycStrings.reqCedulaAttachPhotoAction
                else -> kycStrings.reqCedulaAddAction
            },
            onAction = onAddOrFixCedula,
            testTag = "kyc_req_cedula_card",
            actionTestTag = "kyc_add_cedula_button"
        )

        // Prerequisite 2: RIF
        KycPrerequisiteCard(
            title = kycStrings.reqRifTitle,
            subtitle = if (eligibility.hasRif) {
                listOfNotNull(
                    eligibility.rifDoc?.documentNumber?.takeIf { it.isNotBlank() },
                    kycStrings.reqRifLoaded
                ).joinToString(" · ")
            } else {
                kycStrings.reqRifMissing
            },
            completed = eligibility.hasRif,
            warning = false,
            icon = Icons.Rounded.VerifiedUser,
            actionLabel = if (eligibility.hasRif) null else kycStrings.reqRifAddAction,
            onAction = onAddRif,
            testTag = "kyc_req_rif_card",
            actionTestTag = "kyc_add_rif_button"
        )

        Spacer(Modifier.height(4.dp))

        Button(
            onClick = onProceedToFaceCheck,
            enabled = eligibility.canStartFaceCheck,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = IdgitalNavy,
                contentColor = Color.White
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("kyc_proceed_to_face_button")
        ) {
            Icon(
                imageVector = Icons.Rounded.PhotoCameraFront,
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = kycStrings.proceedToFaceButton,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun KycPrerequisiteCard(
    title: String,
    subtitle: String,
    completed: Boolean,
    warning: Boolean,
    icon: ImageVector,
    actionLabel: String?,
    onAction: () -> Unit,
    testTag: String,
    actionTestTag: String,
) {
    val accent = when {
        completed -> VerifiedEmerald
        warning -> WarningAmber
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (completed) VerifiedEmerald.copy(alpha = 0.45f)
            else if (warning) WarningAmber.copy(alpha = 0.55f)
            else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(accent.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = when {
                        completed -> Icons.Rounded.CheckCircle
                        warning -> Icons.Rounded.WarningAmber
                        else -> Icons.Rounded.ErrorOutline
                    },
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(24.dp)
                )
            }

            if (actionLabel != null) {
                OutlinedButton(
                    onClick = onAction,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag(actionTestTag)
                ) {
                    Text(text = actionLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun FaceCheckPhaseContent(
    cedulaBitmap: Bitmap?,
    isLoadingCedula: Boolean,
    selfieBitmap: Bitmap?,
    isVerifying: Boolean,
    errorMessage: String?,
    onUpdateCedulaPhoto: () -> Unit,
    onTakeSelfie: () -> Unit,
    onVerify: () -> Unit,
    onBackToRequirements: () -> Unit,
) {
    val kycStrings = LocalAppStrings.current.kyc

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = kycStrings.faceTitle,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = kycStrings.faceSubtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Side-by-side preview: Saved Cédula photo vs Live Selfie
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Saved Cédula card
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.weight(1f)
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(0.85f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        when {
                            cedulaBitmap != null -> Image(
                                bitmap = cedulaBitmap.asImageBitmap(),
                                contentDescription = kycStrings.savedCedulaLabel,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            isLoadingCedula -> CircularProgressIndicator(modifier = Modifier.size(28.dp))
                            else -> Icon(
                                imageVector = Icons.Rounded.Badge,
                                contentDescription = kycStrings.savedCedulaLabel,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(40.dp)
                            )
                        }
                    }
                    Text(
                        text = kycStrings.savedCedulaLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    TextButton(
                        onClick = onUpdateCedulaPhoto,
                        enabled = !isVerifying && !isLoadingCedula,
                        modifier = Modifier.testTag("kyc_update_cedula_photo_button")
                    ) {
                        Text(
                            text = kycStrings.updateCedulaPhotoButton,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Live Selfie card
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    width = if (selfieBitmap != null) 1.5.dp else 1.dp,
                    color = if (selfieBitmap != null) VerifiedEmerald else IdgitalNavy.copy(alpha = 0.35f)
                ),
                modifier = Modifier.weight(1f)
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(0.85f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(IdgitalNavy.copy(alpha = 0.06f)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (selfieBitmap != null) {
                            Image(
                                bitmap = selfieBitmap.asImageBitmap(),
                                contentDescription = kycStrings.liveSelfieLabel,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("kyc_selfie_preview")
                            )
                        } else {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(64.dp)
                                        .clip(CircleShape)
                                        .border(2.dp, IdgitalNavy.copy(alpha = 0.4f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Face,
                                        contentDescription = kycStrings.liveSelfieLabel,
                                        tint = IdgitalNavy,
                                        modifier = Modifier.size(36.dp)
                                    )
                                }
                                Text(
                                    text = kycStrings.selfiePlaceholder,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                    Text(
                        text = kycStrings.liveSelfieLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Inline error banner
        if (!errorMessage.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = AlertCrimson.copy(alpha = 0.1f),
                border = BorderStroke(1.dp, AlertCrimson.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = AlertCrimson,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = AlertCrimson
                    )
                }
            }
        }

        // Tips card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = kycStrings.tipsTitle,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                KycTipRow(Icons.Rounded.LightMode, kycStrings.tipLighting)
                KycTipRow(Icons.Rounded.PhotoCameraFront, kycStrings.tipCentered)
                KycTipRow(Icons.Rounded.RemoveRedEye, kycStrings.tipNoAccessories)
            }
        }

        // Actions
        OutlinedButton(
            onClick = onTakeSelfie,
            enabled = !isVerifying,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("kyc_take_selfie_button")
        ) {
            Icon(
                imageVector = if (selfieBitmap == null) Icons.Rounded.CameraAlt else Icons.Rounded.Refresh,
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (selfieBitmap == null) kycStrings.takeSelfieButton else kycStrings.retakeSelfieButton,
                fontWeight = FontWeight.SemiBold
            )
        }

        Button(
            onClick = onVerify,
            enabled = selfieBitmap != null && !isVerifying,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = VerifiedEmerald,
                contentColor = Color.White
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("kyc_verify_face_button")
        ) {
            if (isVerifying) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = Color.White,
                    strokeWidth = 2.dp
                )
                Spacer(Modifier.width(10.dp))
                Text(kycStrings.verifyingFace, fontWeight = FontWeight.SemiBold)
            } else {
                Icon(
                    imageVector = Icons.Rounded.VerifiedUser,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(kycStrings.verifyFaceButton, fontWeight = FontWeight.SemiBold)
            }
        }

        TextButton(
            onClick = onBackToRequirements,
            enabled = !isVerifying,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .height(48.dp)
        ) {
            Text(kycStrings.backToRequirements)
        }
    }
}

@Composable
private fun KycTipRow(icon: ImageVector, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = IdgitalNavy,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun VerifiedPhaseContent(
    record: KycRecord,
    isSpanish: Boolean,
    onReturnHome: () -> Unit,
    onReverify: () -> Unit,
) {
    val kycStrings = LocalAppStrings.current.kyc
    val formattedDate = remember(record.verifiedAt, isSpanish) {
        if (record.verifiedAt > 0L) {
            val locale = if (isSpanish) Locale("es", "VE") else Locale.ENGLISH
            SimpleDateFormat("dd MMM yyyy, HH:mm", locale).format(Date(record.verifiedAt))
        } else {
            "—"
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = VerifiedEmerald,
            shadowElevation = 4.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("kyc_verified_card")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VerifiedUser,
                        contentDescription = kycStrings.badgeVerified,
                        tint = Color.White,
                        modifier = Modifier.size(36.dp)
                    )
                }
                Text(
                    text = kycStrings.verifiedTitle,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = kycStrings.verifiedSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.9f),
                    textAlign = TextAlign.Center
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (record.holderName.isNotBlank()) {
                    KycDetailRow(kycStrings.holderLabel, record.holderName)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
                if (record.cedulaNumber.isNotBlank()) {
                    KycDetailRow("Cédula", record.cedulaNumber, mono = true)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
                if (record.rifNumber.isNotBlank()) {
                    KycDetailRow("RIF", record.rifNumber, mono = true)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
                KycDetailRow(kycStrings.verifiedOnLabel, formattedDate)
            }
        }

        Button(
            onClick = onReturnHome,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = IdgitalNavy, contentColor = Color.White),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("kyc_return_home_button")
        ) {
            Text(kycStrings.returnHomeButton, fontWeight = FontWeight.SemiBold)
        }

        OutlinedButton(
            onClick = onReverify,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("kyc_reverify_button")
        ) {
            Text(kycStrings.reverifyButton)
        }
    }
}

@Composable
private fun KycDetailRow(label: String, value: String, mono: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            fontFamily = if (mono) JetBrainsMono else null,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun RejectedPhaseContent(
    reason: String,
    confidenceScore: Int,
    onRetrySelfie: () -> Unit,
    onBackToRequirements: () -> Unit,
) {
    val kycStrings = LocalAppStrings.current.kyc

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = AlertCrimson.copy(alpha = 0.08f),
            border = BorderStroke(1.dp, AlertCrimson.copy(alpha = 0.35f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("kyc_rejected_card")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(60.dp)
                        .clip(CircleShape)
                        .background(AlertCrimson.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = kycStrings.rejectedTitle,
                        tint = AlertCrimson,
                        modifier = Modifier.size(32.dp)
                    )
                }
                Text(
                    text = kycStrings.rejectedTitle,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = AlertCrimson,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = reason,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
            }
        }

        Button(
            onClick = onRetrySelfie,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = IdgitalNavy, contentColor = Color.White),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("kyc_retry_button")
        ) {
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(kycStrings.retrySelfieButton, fontWeight = FontWeight.SemiBold)
        }

        TextButton(
            onClick = onBackToRequirements,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .height(48.dp)
        ) {
            Text(kycStrings.backToRequirements)
        }
    }
}
