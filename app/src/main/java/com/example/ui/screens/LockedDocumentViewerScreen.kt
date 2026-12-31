package com.example.ui.screens

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.clip
import com.example.data.firebase.findActivity
import com.example.data.kyc.KycRecord
import com.example.data.model.DigitalDocument
import com.example.data.model.UserProfile
import com.example.ui.components.DocumentCredentialCard
import com.example.ui.components.PinVerificationDialog
import com.example.ui.components.QrCodeImage
import com.example.ui.components.gradientColors
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.VerifiedEmerald
import com.example.util.BiometricHelper
import com.example.util.PinAttemptGuard
import com.example.util.SecureWindowGuard
import com.example.util.ShareHelper
import com.example.util.ShareTarget
import com.example.viewmodel.ViewerMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Displays either Private unlocked view or Exclusive Authority Lock Mode.
 * In AUTHORITY_LOCKED mode:
 * - FLAG_SECURE blocks screenshots (if enabled in settings)
 * - Back button is intercepted and requires biometric/PIN verification to exit
 * - Zero navigation chrome, no other documents, no payments, no settings exposed.
 */
@Composable
fun LockedDocumentViewerScreen(
    document: DigitalDocument,
    mode: ViewerMode,
    profile: UserProfile?,
    onExitViewer: () -> Unit,
    onSwitchToAuthorityMode: () -> Unit,
    onToggleLock: (Boolean) -> Unit,
    onSaveEdit: (DigitalDocument) -> Unit,
    onDelete: () -> Unit,
    onRehashPin: ((String) -> Unit)? = null,
    kycRecord: KycRecord = KycRecord()
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val isAuthorityLocked = mode == ViewerMode.AUTHORITY_LOCKED
    val screenshotProtection = profile?.screenshotProtectionEnabled ?: true

    var showEditSheet by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showExitPinDialog by remember { mutableStateOf(false) }
    var showExitLockRequiredDialog by remember { mutableStateOf(false) }
    var showAttachmentViewer by remember { mutableStateOf(false) }
    var pinError by remember { mutableStateOf<String?>(null) }

    val (docAccentStart, _) = document.parsedAccent.gradientColors()

    // Apply ref-counted FLAG_SECURE on both PRIVATE and AUTHORITY_LOCKED document views
    DisposableEffect(screenshotProtection) {
        val activity: Activity? = context.findActivity()
        if (screenshotProtection) {
            SecureWindowGuard.acquire(activity)
        }
        onDispose {
            if (screenshotProtection) {
                SecureWindowGuard.release(activity)
            }
        }
    }

    fun requestUnlockToExit() {
        BiometricHelper.authenticate(
            context = context,
            title = strings.biometricPromptTitle,
            subtitle = strings.unlockToExit,
            cancelLabel = strings.unlockWithPin,
            onSuccess = onExitViewer,
            onFallbackPin = {
                if (profile?.hasBackupPin == true) {
                    val waitSec = PinAttemptGuard.remainingLockoutSeconds(context)
                    pinError = if (waitSec > 0) {
                        if (strings.cancel == "Cancelar") {
                            "Demasiados intentos. Espera ${waitSec}s."
                        } else {
                            "Too many attempts. Wait ${waitSec}s."
                        }
                    } else null
                    showExitPinDialog = true
                } else {
                    // Fail closed: never exit Authority Mode without authentication
                    showExitLockRequiredDialog = true
                }
            },
            onError = {
                if (profile?.hasBackupPin == true) {
                    val waitSec = PinAttemptGuard.remainingLockoutSeconds(context)
                    pinError = if (waitSec > 0) {
                        if (strings.cancel == "Cancelar") {
                            "Demasiados intentos. Espera ${waitSec}s."
                        } else {
                            "Too many attempts. Wait ${waitSec}s."
                        }
                    } else null
                    showExitPinDialog = true
                } else {
                    showExitLockRequiredDialog = true
                }
            }
        )
    }

    // Show full-screen in-app PDF/image attachment viewer without leaving the app!
    if (showAttachmentViewer && !document.attachmentUri.isNullOrBlank()) {
        InAppAttachmentViewerScreen(
            attachmentUri = document.attachmentUri,
            attachmentName = document.attachmentName,
            mimeType = document.attachmentMimeType,
            headerColor = docAccentStart,
            onClose = { showAttachmentViewer = false },
            onReplaceAttachment = if (!isAuthorityLocked) {
                { newUri, newName, newMime ->
                    onSaveEdit(
                        document.copy(
                            attachmentUri = newUri,
                            attachmentName = newName,
                            attachmentMimeType = newMime
                        )
                    )
                }
            } else {
                null
            },
            screenshotProtectionEnabled = screenshotProtection
        )
        return
    }

    // Intercept hardware Back button in Authority Lock Mode!
    BackHandler {
        if (isAuthorityLocked) {
            requestUnlockToExit()
        } else {
            onExitViewer()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .align(Alignment.TopCenter)
        ) {
            // Top bar
            if (isAuthorityLocked) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = docAccentStart
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VerifiedUser,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.authorityModeBanner,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = strings.authorityModeDesc,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.8f)
                            )
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        IconButton(onClick = onExitViewer, modifier = Modifier.testTag("viewer_back_button")) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = strings.cancel)
                        }
                        Text(
                            text = document.title,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row {
                        IconButton(onClick = { showEditSheet = true }, modifier = Modifier.testTag("viewer_edit_button")) {
                            Icon(Icons.Rounded.Edit, contentDescription = strings.editDocument)
                        }
                        IconButton(onClick = { showDeleteConfirm = true }, modifier = Modifier.testTag("viewer_delete_button")) {
                            Icon(Icons.Rounded.Delete, contentDescription = strings.deleteDocument, tint = AlertCrimson)
                        }
                    }
                }
            }

            // Scrollable document detail
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Prominent KYC Verified seal in Authority Mode
                if (isAuthorityLocked && kycRecord.isVerified) {
                    val isSpanish = strings.cancel == "Cancelar"
                    val formattedDate = remember(kycRecord.verifiedAt, isSpanish) {
                        if (kycRecord.verifiedAt > 0L) {
                            val locale = if (isSpanish) Locale("es", "VE") else Locale.ENGLISH
                            SimpleDateFormat("dd MMM yyyy", locale).format(Date(kycRecord.verifiedAt))
                        } else {
                            ""
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = VerifiedEmerald.copy(alpha = 0.12f),
                        border = BorderStroke(1.5.dp, VerifiedEmerald.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("authority_kyc_verified_badge")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(VerifiedEmerald),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.VerifiedUser,
                                    contentDescription = if (isSpanish) "KYC verificado" else "KYC verified",
                                    tint = Color.White,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = if (isSpanish) "KYC verificado" else "KYC verified",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = VerifiedEmerald
                                )
                                Text(
                                    text = buildString {
                                        append(strings.kyc.verifiedSubtitle)
                                        if (formattedDate.isNotBlank()) {
                                            append(" · $formattedDate")
                                        }
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // Full unmasked credential card inside viewer!
                DocumentCredentialCard(
                    document = document.copy(locked = false),
                    onClick = {},
                    showShimmer = true
                )

                // Scannable Verifiable QR Code
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = strings.qrVerificationTitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        QrCodeImage(
                            content = document.effectiveQrPayload,
                            size = 210.dp,
                            contentDescription = strings.qrVerificationTitle
                        )
                        Text(
                            text = strings.scanToVerify,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                // Metadata rows
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        DetailRow(strings.documentNumberLabel, document.documentNumber, mono = true)
                        DetailRow(strings.holderNameLabel, document.holderName)
                        if (document.isForeignCedula && document.countryOfOrigin.isNotBlank()) {
                            DetailRow(strings.countryOfOriginLabel, document.countryOfOrigin)
                        }
                        DetailRow(strings.issuerLabel, document.issuer)
                        if (document.issueDate.isNotBlank()) DetailRow(strings.issueDateLabel, document.issueDate, mono = true)
                        if (document.parsedCategory == com.example.data.model.DocumentCategory.RIF) {
                            if (document.effectiveUpdateDate.isNotBlank()) {
                                DetailRow(strings.lastUpdatedDateLabel, document.effectiveUpdateDate, mono = true)
                            }
                        } else if (document.expiryDate.isNotBlank()) {
                            DetailRow(strings.expiryDateLabel, document.expiryDate, mono = true)
                        }
                        if (document.verificationUrl.isNotBlank()) DetailRow(strings.verificationUrlLabel, document.verificationUrl)
                        if (document.notes.isNotBlank()) DetailRow(strings.notesLabel, document.notes)
                    }
                }

                // In-app attachment viewer button if PDF/Image attached
                if (!document.attachmentUri.isNullOrBlank()) {
                    OutlinedButton(
                        onClick = { showAttachmentViewer = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("open_attachment_in_app_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.AttachFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "${strings.openAttachment}: ${document.attachmentName ?: "PDF"}",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Private view actions (hidden in Authority Mode!)
                if (!isAuthorityLocked) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                ShareHelper.copyToClipboard(
                                    context,
                                    document.title,
                                    document.documentNumber,
                                    strings.copied
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.copyNumber, maxLines = 1)
                        }
                        FilledTonalButton(
                            onClick = {
                                ShareHelper.shareText(
                                    context,
                                    ShareHelper.formatDocumentVerificationText(document),
                                    ShareTarget.GENERIC,
                                    strings.appNotInstalledFallback
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.shareData, maxLines = 1)
                        }
                    }

                    Button(
                        onClick = onSwitchToAuthorityMode,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("enter_authority_mode_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = docAccentStart,
                            contentColor = Color.White
                        )
                    ) {
                        Icon(Icons.Rounded.VerifiedUser, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(strings.openAuthorityMode, maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = { onToggleLock(!document.locked) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(
                            imageVector = if (document.locked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (document.locked) "${strings.lockedLabel} · ${strings.lockIndividuallyLabel}" else strings.unlockedLabel,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Bottom Unlock Bar for Authority Lock Mode
            if (isAuthorityLocked) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 8.dp
                ) {
                    Box(modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
                        Button(
                            onClick = { requestUnlockToExit() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("authority_unlock_exit_button"),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = docAccentStart,
                                contentColor = Color.White
                            )
                        ) {
                            Icon(Icons.Rounded.Fingerprint, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(strings.unlockToExit, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    if (showEditSheet) {
        DocumentEditorBottomSheet(
            initial = document,
            defaultHolderName = document.holderName,
            defaultLocked = document.locked,
            onDismiss = { showEditSheet = false },
            onSave = { updated ->
                onSaveEdit(updated)
                showEditSheet = false
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(strings.deleteDocument) },
            text = { Text(strings.confirmDeleteDoc) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete()
                    }
                ) {
                    Text(strings.delete, color = AlertCrimson)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(strings.cancel)
                }
            }
        )
    }

    if (showExitPinDialog) {
        PinVerificationDialog(
            title = strings.enterPinTitle,
            subtitle = strings.unlockToExit,
            errorMessage = pinError,
            onDismiss = { showExitPinDialog = false },
            onPinSubmitted = { entered ->
                val waitSec = PinAttemptGuard.remainingLockoutSeconds(context)
                if (waitSec > 0) {
                    pinError = if (strings.cancel == "Cancelar") {
                        "Demasiados intentos. Espera ${waitSec}s."
                    } else {
                        "Too many attempts. Wait ${waitSec}s."
                    }
                } else if (BiometricHelper.verifyPin(entered, profile?.pinSalt, profile?.pinHash)) {
                    PinAttemptGuard.reset(context)
                    onRehashPin?.invoke(entered)
                    showExitPinDialog = false
                    onExitViewer()
                } else {
                    val lockedSec = PinAttemptGuard.recordFailure(context)
                    pinError = if (lockedSec > 0) {
                        if (strings.cancel == "Cancelar") {
                            "Demasiados intentos. Espera ${lockedSec}s."
                        } else {
                            "Too many attempts. Wait ${lockedSec}s."
                        }
                    } else {
                        strings.pinIncorrect
                    }
                }
            }
        )
    }

    if (showExitLockRequiredDialog) {
        val isSpanish = strings.cancel == "Cancelar"
        AlertDialog(
            onDismissRequest = { showExitLockRequiredDialog = false },
            title = {
                Text(if (isSpanish) "Autenticación requerida" else "Authentication required")
            },
            text = {
                Text(
                    if (isSpanish) {
                        "Para salir del Modo Autoridad se requiere tu huella, bloqueo de pantalla o un PIN de respaldo configurado en Ajustes."
                    } else {
                        "Exiting Authority Mode requires your fingerprint, device screen lock, or a backup PIN configured in Settings."
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = { showExitLockRequiredDialog = false }) {
                    Text(if (isSpanish) "Entendido" else "OK")
                }
            }
        )
    }
}

@Composable
private fun DetailRow(
    label: String,
    value: String,
    mono: Boolean = false
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            fontFamily = if (mono) JetBrainsMono else null,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
