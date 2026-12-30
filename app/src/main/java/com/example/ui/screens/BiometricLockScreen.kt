package com.example.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import com.example.data.firebase.verifyAccountPassword
import com.example.data.model.UserProfile
import com.example.ui.components.PinVerificationDialog
import com.example.ui.i18n.*
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.IdgitalNavy
import com.example.ui.theme.IdgitalNavySoft
import com.example.ui.theme.VerifiedEmerald
import com.example.util.AppLockGuard
import com.example.util.BiometricHelper
import kotlinx.coroutines.launch

@Composable
fun BiometricLockScreen(
    userEmail: String,
    userDisplayName: String,
    userPhotoUrl: String? = null,
    hasPasswordProvider: Boolean = false,
    profile: UserProfile?,
    updateNoticeMessage: String? = null,
    onUnlocked: () -> Unit,
    onCreatePin: (String) -> Unit,
    onSignOut: () -> Unit,
    onOpenShipments: (() -> Unit)? = null,
    onRehashPin: ((String) -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val strings = LocalAppStrings.current
    var showPinDialog by remember { mutableStateOf(false) }
    var showPasswordDialog by remember { mutableStateOf(false) }
    var isCreatingPin by remember { mutableStateOf(false) }
    var pinError by remember { mutableStateOf<String?>(null) }
    var statusNotice by remember { mutableStateOf<String?>(null) }

    val biometricAvailable = remember(context) { BiometricHelper.isBiometricAvailable(context) }

    fun triggerBiometric() {
        statusNotice = null
        BiometricHelper.authenticate(
            context = context,
            title = strings.biometricPromptTitle,
            subtitle = strings.biometricPromptSubtitle,
            cancelLabel = if (hasPasswordProvider && profile?.hasBackupPin != true) {
                strings.unlockWithPassword
            } else {
                strings.unlockWithPin
            },
            onSuccess = onUnlocked,
            onFallbackPin = {
                statusNotice = if (!biometricAvailable) strings.biometricNotAvailable else null
                if (profile?.hasBackupPin == true) {
                    val waitSec = com.example.util.PinAttemptGuard.remainingLockoutSeconds(context)
                    isCreatingPin = false
                    pinError = if (waitSec > 0) {
                        if (strings.cancel == "Cancelar") "Demasiados intentos. Espera ${waitSec}s." else "Too many attempts. Wait ${waitSec}s."
                    } else null
                    showPinDialog = true
                } else if (hasPasswordProvider) {
                    showPasswordDialog = true
                } else if (!biometricAvailable) {
                    isCreatingPin = true
                    pinError = null
                    showPinDialog = true
                } else {
                    statusNotice = strings.biometricPromptSubtitle
                }
            },
            onError = { err ->
                statusNotice = err
            }
        )
    }

    LaunchedEffect(Unit) {
        if (biometricAvailable) {
            triggerBiometric()
        }
    }

    val pulse = rememberInfiniteTransition(label = "bio_pulse")
    val outerScale = pulse.animateFloat(
        initialValue = 1f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )
    val outerAlpha = pulse.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_alpha"
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(IdgitalNavy, IdgitalNavySoft, IdgitalNavy)
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 480.dp)
                .heightIn(min = maxHeight)
                .align(Alignment.TopCenter)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Brand & Account chip with profile photo
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                com.example.ui.components.IdgitalBrandHeader(
                    subtitle = strings.tagline,
                    isotipoSize = 68.dp,
                    onDarkBackground = true
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.White.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(start = 6.dp, end = 16.dp, top = 5.dp, bottom = 5.dp)
                    ) {
                        val initial = (userDisplayName.firstOrNull() ?: userEmail.firstOrNull() ?: 'I').uppercase()
                        if (!userPhotoUrl.isNullOrBlank()) {
                            SubcomposeAsyncImage(
                                model = userPhotoUrl,
                                contentDescription = userDisplayName.ifBlank { userEmail },
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape),
                                error = {
                                    LockAvatarFallback(initial)
                                },
                                loading = {
                                    LockAvatarFallback(initial)
                                }
                            )
                        } else {
                            LockAvatarFallback(initial)
                        }
                        Text(
                            text = userDisplayName.ifBlank { userEmail },
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (!updateNoticeMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = VerifiedEmerald.copy(alpha = 0.22f),
                        border = BorderStroke(1.dp, VerifiedEmerald.copy(alpha = 0.65f)),
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .testTag("lock_screen_update_banner")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = updateNoticeMessage,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                                color = Color.White,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }

            // Center Biometric Scanner Orb
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier
                            .size(164.dp)
                            .graphicsLayer {
                                scaleX = outerScale.value
                                scaleY = outerScale.value
                                alpha = outerAlpha.value
                            }
                            .clip(CircleShape)
                            .background(Color.White)
                    )
                    Surface(
                        modifier = Modifier
                            .size(120.dp)
                            .clip(CircleShape)
                            .clickable { triggerBiometric() }
                            .testTag("fingerprint_orb_button"),
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.14f),
                        border = BorderStroke(2.dp, Color.White.copy(alpha = 0.4f))
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Fingerprint,
                                contentDescription = strings.unlockWithFingerprint,
                                tint = Color.White,
                                modifier = Modifier.size(62.dp)
                            )
                        }
                    }
                }

                Text(
                    text = strings.walletLockedTitle,
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = statusNotice ?: strings.walletLockedSubtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.78f),
                    textAlign = TextAlign.Center
                )
            }

            // Bottom Actions
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Button(
                    onClick = { triggerBiometric() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("biometric_unlock_button"),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = IdgitalNavy
                    )
                ) {
                    Icon(Icons.Rounded.Fingerprint, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = strings.unlockWithFingerprint,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (hasPasswordProvider) {
                    OutlinedButton(
                        onClick = { showPasswordDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("password_unlock_button"),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                    ) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = strings.unlockWithPassword,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }

                if (profile?.hasBackupPin == true || (!biometricAvailable && !hasPasswordProvider)) {
                    OutlinedButton(
                        onClick = {
                            if (profile?.hasBackupPin == true) {
                                isCreatingPin = false
                                val waitSec = com.example.util.PinAttemptGuard.remainingLockoutSeconds(context)
                                pinError = if (waitSec > 0) {
                                    if (strings.cancel == "Cancelar") "Demasiados intentos. Espera ${waitSec}s." else "Too many attempts. Wait ${waitSec}s."
                                } else null
                            } else {
                                isCreatingPin = true
                                pinError = null
                            }
                            showPinDialog = true
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("pin_unlock_button"),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                    ) {
                        Icon(Icons.Rounded.Pin, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (profile?.hasBackupPin == true) strings.unlockWithPin else strings.configurePin,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }

                if (onOpenShipments != null) {
                    TextButton(
                        onClick = onOpenShipments,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("open_shipments_without_lock_button"),
                        colors = ButtonDefaults.textButtonColors(contentColor = Color.White)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LocalShipping,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = strings.shipments.openWithoutLockButton,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                TextButton(
                    onClick = onSignOut,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("lock_screen_sign_out_button"),
                    colors = ButtonDefaults.textButtonColors(contentColor = Color.White.copy(alpha = 0.78f))
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(strings.signOut)
                }
            }
        }
    }

    if (showPinDialog) {
        PinVerificationDialog(
            title = if (isCreatingPin) strings.createPinTitle else strings.enterPinTitle,
            subtitle = if (isCreatingPin) strings.pinNotConfigured else null,
            isCreating = isCreatingPin,
            errorMessage = pinError,
            onDismiss = { showPinDialog = false },
            onPinSubmitted = { entered ->
                if (isCreatingPin) {
                    com.example.util.PinAttemptGuard.reset(context)
                    onCreatePin(entered)
                    showPinDialog = false
                    onUnlocked()
                } else {
                    val waitSec = com.example.util.PinAttemptGuard.remainingLockoutSeconds(context)
                    if (waitSec > 0) {
                        pinError = if (strings.cancel == "Cancelar") {
                            "Demasiados intentos. Espera ${waitSec}s."
                        } else {
                            "Too many attempts. Wait ${waitSec}s."
                        }
                    } else if (BiometricHelper.verifyPin(entered, profile?.pinSalt, profile?.pinHash)) {
                        com.example.util.PinAttemptGuard.reset(context)
                        onRehashPin?.invoke(entered)
                        showPinDialog = false
                        onUnlocked()
                    } else {
                        val lockedSec = com.example.util.PinAttemptGuard.recordFailure(context)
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
            }
        )
    }

    if (showPasswordDialog) {
        AccountPasswordUnlockDialog(
            userEmail = userEmail,
            onDismiss = { showPasswordDialog = false },
            onVerifyPassword = { password, onResult ->
                scope.launch {
                    val res = verifyAccountPassword(password)
                    res.onSuccess { ok ->
                        if (ok) {
                            showPasswordDialog = false
                            onUnlocked()
                        } else {
                            onResult(strings.passwordIncorrectError)
                        }
                    }.onFailure { err ->
                        onResult(err.localizedMessage ?: strings.passwordIncorrectError)
                    }
                }
            }
        )
    }
}

@Composable
private fun LockAvatarFallback(initial: String) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.22f)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initial,
            style = MaterialTheme.typography.labelMedium,
            color = Color.White,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun AccountPasswordUnlockDialog(
    userEmail: String,
    onDismiss: () -> Unit,
    onVerifyPassword: (password: String, onError: (String) -> Unit) -> Unit
) {
    val strings = LocalAppStrings.current
    var password by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var verifying by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!verifying) onDismiss() },
        title = { Text(strings.enterAccountPasswordTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = userEmail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                PasswordInputField(
                    value = password,
                    onValueChange = {
                        password = it
                        errorMsg = null
                    },
                    label = strings.passwordLabel,
                    testTag = "lock_password_input",
                    isError = errorMsg != null,
                    supportingText = errorMsg
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (password.isBlank()) {
                        errorMsg = strings.requiredFieldError
                    } else {
                        verifying = true
                        onVerifyPassword(password) { msg ->
                            verifying = false
                            errorMsg = msg
                        }
                    }
                },
                enabled = !verifying,
                modifier = Modifier.testTag("lock_password_confirm_button")
            ) {
                if (verifying) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                } else {
                    Text(strings.unlockToExit)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !verifying) {
                Text(strings.cancel, color = AlertCrimson)
            }
        }
    )
}
