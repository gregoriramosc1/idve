package com.example.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.local.IdgitalRepository
import com.example.data.network.BcvRateCache
import com.example.data.firebase.signOutUser
import com.example.data.model.AppLanguage
import com.example.data.model.DigitalDocument
import com.example.data.model.ThemeMode
import com.example.ui.components.IdgitalIsotipo
import com.example.ui.components.PinVerificationDialog
import com.example.ui.components.UnlockActionSheetDialog
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.i18n.strings
import com.example.data.kyc.KycStore
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.BiometricLockScreen
import com.example.ui.screens.DocumentsScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.KycVerificationScreen
import com.example.ui.screens.LockedDocumentViewerScreen
import com.example.ui.screens.PaymentsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.ShipmentsScreen
import com.example.ui.theme.IdgitalTheme
import com.example.util.BiometricHelper
import com.example.viewmodel.AppDestination
import com.example.viewmodel.DataUiState
import com.example.viewmodel.IdgitalViewModel
import com.example.viewmodel.ViewerMode
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.firebase.AuthProviderInfo
import com.example.data.firebase.findActivity
import com.example.util.AppLockGuard
import com.example.util.AppUpdateManager
import com.example.util.PersistedSession
import com.example.util.PushNotificationManager
import com.example.util.ShipmentReminderManager
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.launch

private fun FirebaseUser.toPersistedSession(): PersistedSession = PersistedSession(
    uid = uid,
    email = email.orEmpty(),
    displayName = displayName.orEmpty(),
    photoUrl = AuthProviderInfo.photoUrlString(this),
    isGoogleUser = AuthProviderInfo.isGoogleUser(this),
    hasPasswordProvider = AuthProviderInfo.hasPasswordProvider(this)
)

@Composable
fun IdgitalApp(
    pendingDestinationExtra: String? = null,
    onConsumeDestinationExtra: () -> Unit = {}
) {
    val context = LocalContext.current
    var activeSession by remember {
        mutableStateOf(
            Firebase.auth.currentUser?.toPersistedSession()?.also {
                AppUpdateManager.saveActiveSession(context, it)
            } ?: AppUpdateManager.loadActiveSession(context)
        )
    }
    var justSignedInFresh by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            val nextUser = auth.currentUser
            if (nextUser != null) {
                val rawSession = nextUser.toPersistedSession()
                val existingLocal = activeSession?.takeIf { it.uid == nextUser.uid }
                    ?: AppUpdateManager.loadActiveSession(context)?.takeIf { it.uid == nextUser.uid }
                val nextSession = if (rawSession.displayName.isBlank() && !existingLocal?.displayName.isNullOrBlank()) {
                    rawSession.copy(displayName = existingLocal!!.displayName)
                } else {
                    rawSession
                }
                if (activeSession == null) {
                    justSignedInFresh = true
                }
                AppUpdateManager.saveActiveSession(context, nextSession)
                activeSession = nextSession
            } else {
                // Keep cached local session alive across updates/token reloads;
                // only explicit sign-out calls AppUpdateManager.clearActiveSession().
                activeSession = AppUpdateManager.loadActiveSession(context)
            }
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val session = activeSession
    if (session == null) {
        IdgitalTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
            CompositionLocalProvider(LocalAppStrings provides AppLanguage.ES.strings()) {
                AuthScreen(
                    onAuthSuccess = {
                        justSignedInFresh = true
                        val fresh = Firebase.auth.currentUser?.toPersistedSession()
                        if (fresh != null) {
                            AppUpdateManager.saveActiveSession(context, fresh)
                        }
                        activeSession = fresh
                    }
                )
            }
        }
    } else {
        // Key by UID so switching accounts tears down listeners & creates fresh ViewModel
        key(session.uid) {
            AuthenticatedIdgitalShell(
                userId = session.uid,
                displayName = session.displayName,
                email = session.email,
                photoUrl = session.photoUrl,
                isGoogleUser = session.isGoogleUser,
                hasPasswordProvider = session.hasPasswordProvider,
                justSignedInFresh = justSignedInFresh,
                pendingDestinationExtra = pendingDestinationExtra,
                onConsumeDestinationExtra = onConsumeDestinationExtra,
                onDisplayNameUpdated = { newName ->
                    val updated = session.copy(displayName = newName)
                    AppUpdateManager.saveActiveSession(context, updated)
                    activeSession = updated
                },
                onSignedOut = {
                    justSignedInFresh = false
                    AppUpdateManager.clearActiveSession(context)
                    activeSession = null
                }
            )
        }
    }
}

@Composable
private fun AuthenticatedIdgitalShell(
    userId: String,
    displayName: String,
    email: String,
    photoUrl: String?,
    isGoogleUser: Boolean,
    hasPasswordProvider: Boolean,
    justSignedInFresh: Boolean,
    pendingDestinationExtra: String?,
    onConsumeDestinationExtra: () -> Unit,
    onDisplayNameUpdated: (String) -> Unit,
    onSignedOut: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val initialLocked = remember(userId) {
        !justSignedInFresh && AppLockGuard.isAppLockEnabledCached(context, userId)
    }

    val viewModel: IdgitalViewModel = viewModel(
        key = userId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) { "APPLICATION_KEY missing" }
                IdgitalViewModel(
                    repository = IdgitalRepository(app),
                    currentUserId = userId,
                    userDisplayName = displayName,
                    userEmail = email,
                    initialLocked = initialLocked,
                    bcvRateCache = BcvRateCache(app),
                )
            }
        }
    )

    val profile by viewModel.profileState.collectAsStateWithLifecycle()
    val documentsState by viewModel.documentsState.collectAsStateWithLifecycle()
    val paymentMethodsState by viewModel.paymentMethodsState.collectAsStateWithLifecycle()
    val paymentLogsState by viewModel.paymentLogsState.collectAsStateWithLifecycle()
    val shipmentsState by viewModel.shipmentsState.collectAsStateWithLifecycle()
    val bcvRatesRaw by viewModel.bcvRates.collectAsStateWithLifecycle()
    val isSyncingBcv by viewModel.isSyncingBcv.collectAsStateWithLifecycle()
    val isWalletUnlocked by viewModel.isWalletUnlocked.collectAsStateWithLifecycle()
    val activeDestination by viewModel.activeDestination.collectAsStateWithLifecycle()
    val activeViewerDocId by viewModel.activeViewerDocId.collectAsStateWithLifecycle()
    val viewerMode by viewModel.viewerMode.collectAsStateWithLifecycle()
    val pendingCalcAmount by viewModel.pendingCalcAmount.collectAsStateWithLifecycle()
    val pendingCalcConcept by viewModel.pendingCalcConcept.collectAsStateWithLifecycle()

    val effectiveRates = remember(bcvRatesRaw, profile) { viewModel.effectiveRates(profile) }
    val activeTheme = profile?.parsedThemeMode ?: ThemeMode.LIGHT
    val activeLanguage = profile?.parsedLanguage ?: AppLanguage.ES
    val dynamicColor = profile?.dynamicColorEnabled ?: false
    val strings = activeLanguage.strings()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    var openDocEditorSignal by remember { mutableStateOf(false) }
    var openPaymentEditorSignal by remember { mutableStateOf(false) }
    var openShipmentEditorSignal by remember { mutableStateOf(false) }
    var pendingUnlockDoc by remember { mutableStateOf<DigitalDocument?>(null) }
    var pendingDeleteDoc by remember { mutableStateOf<DigitalDocument?>(null) }
    var pendingPinTargetDocId by remember { mutableStateOf<String?>(null) }
    var pendingUnlockMode by remember { mutableStateOf(ViewerMode.AUTHORITY_LOCKED) }
    var showDocPinDialog by remember { mutableStateOf(false) }
    var docPinError by remember { mutableStateOf<String?>(null) }
    var showKycScreen by remember { mutableStateOf(false) }
    var kycRecord by remember(userId) { mutableStateOf(KycStore.load(context, userId)) }

    val lifecycleOwner = LocalLifecycleOwner.current
    var wasBackgrounded by remember { mutableStateOf(false) }

    var bypassLockForShipments by remember {
        mutableStateOf(pendingDestinationExtra == ShipmentReminderManager.DESTINATION_SHIPMENTS)
    }
    var pendingPostUnlockDestination by remember { mutableStateOf<AppDestination?>(null) }
    var pendingUpdateNotice by remember {
        mutableStateOf(AppUpdateManager.getPendingUpdateVersion(context) != null)
    }

    // If app unlocked automatically (appLockEnabled == false), show update notice once via snackbar
    LaunchedEffect(isWalletUnlocked, pendingUpdateNotice) {
        if (isWalletUnlocked && pendingUpdateNotice) {
            pendingUpdateNotice = false
            AppUpdateManager.clearPendingUpdateNotice(context)
            snackbarHostState.showSnackbar(strings.appUpdatedMessage)
        }
    }

    // Keep cached lock preference aligned with local profile
    LaunchedEffect(profile?.appLockEnabled) {
        profile?.appLockEnabled?.let { enabled ->
            AppLockGuard.setAppLockEnabledCached(context, userId, enabled)
        }
    }

    // Keep local reminder schedule synchronized with saved shipments
    LaunchedEffect(shipmentsState) {
        val shipments = (shipmentsState as? DataUiState.Success)?.data ?: return@LaunchedEffect
        ShipmentReminderManager.syncReminders(context, shipments)
    }

    // Automatically refresh stale/offline BCV rates when opening Home or Payments
    LaunchedEffect(activeDestination) {
        if (activeDestination == AppDestination.HOME || activeDestination == AppDestination.PAYMENTS) {
            viewModel.syncBcvRatesIfStale()
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            PushNotificationManager.syncTopicSubscriptions(context)
        }
    }

    // Request POST_NOTIFICATIONS once after unlock on Android 13+ so Firebase push messages can arrive
    LaunchedEffect(isWalletUnlocked) {
        if (isWalletUnlocked &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !ShipmentReminderManager.hasNotificationPermission(context) &&
            !PushNotificationManager.hasPromptedPermission(context)
        ) {
            PushNotificationManager.markPermissionPrompted(context)
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // Route taps from reminder notifications or Firebase Console push messages (keep lock for sensitive tabs)
    LaunchedEffect(pendingDestinationExtra, isWalletUnlocked) {
        val rawDest = pendingDestinationExtra ?: return@LaunchedEffect
        val targetDest = runCatching { AppDestination.valueOf(rawDest) }.getOrNull()
        if (targetDest == null) {
            onConsumeDestinationExtra()
            return@LaunchedEffect
        }
        if (targetDest == AppDestination.SHIPMENTS) {
            pendingPostUnlockDestination = null
            bypassLockForShipments = true
            viewModel.navigate(AppDestination.SHIPMENTS)
            onConsumeDestinationExtra()
        } else if (isWalletUnlocked) {
            pendingPostUnlockDestination = null
            bypassLockForShipments = false
            viewModel.navigate(targetDest)
            onConsumeDestinationExtra()
        } else {
            pendingPostUnlockDestination = targetDest
            bypassLockForShipments = false
            onConsumeDestinationExtra()
        }
    }

    // Re-lock sensitive vault whenever user leaves the app and comes back (Guías remains accessible without unlocking)
    DisposableEffect(lifecycleOwner, profile?.appLockEnabled, activeDestination, isWalletUnlocked) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    val isConfigChange = context.findActivity()?.isChangingConfigurations == true
                    if (!isConfigChange) {
                        wasBackgrounded = true
                    }
                }
                Lifecycle.Event.ON_START -> {
                    if (wasBackgrounded) {
                        wasBackgrounded = false
                        val suppressed = AppLockGuard.consumeRelockSuppression()
                        val lockEnabled = profile?.appLockEnabled
                            ?: AppLockGuard.isAppLockEnabledCached(context, userId)
                        if (!suppressed && lockEnabled && isWalletUnlocked) {
                            showKycScreen = false
                            bypassLockForShipments = activeDestination == AppDestination.SHIPMENTS
                            viewModel.lockWallet()
                        }
                        viewModel.syncBcvRatesIfStale(ignoreFailureBackoff = true)
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun performSignOut() {
        showKycScreen = false
        bypassLockForShipments = false
        pendingPostUnlockDestination = null
        ShipmentReminderManager.clearAll(context)
        com.example.util.VaultCrypto.purgeTemporaryCache(context)
        signOutUser(credentialManager, scope, onSignedOut)
    }

    fun navigateWithLockPolicy(dest: AppDestination) {
        if (isWalletUnlocked || dest == AppDestination.SHIPMENTS) {
            if (dest == AppDestination.SHIPMENTS && !isWalletUnlocked) {
                bypassLockForShipments = true
            }
            viewModel.navigate(dest)
        } else {
            pendingPostUnlockDestination = dest
            bypassLockForShipments = false
        }
    }

    fun requestOpenDocument(doc: DigitalDocument, mode: ViewerMode) {
        if (!doc.locked) {
            viewModel.openDocumentViewer(doc.id, mode)
            return
        }
        pendingPinTargetDocId = doc.id
        BiometricHelper.authenticate(
            context = context,
            title = strings.biometricPromptTitle,
            subtitle = doc.title,
            cancelLabel = strings.unlockWithPin,
            onSuccess = {
                pendingPinTargetDocId = null
                viewModel.openDocumentViewer(doc.id, mode)
            },
            onFallbackPin = {
                if (profile?.hasBackupPin == true) {
                    val waitSec = com.example.util.PinAttemptGuard.remainingLockoutSeconds(context)
                    pendingUnlockMode = mode
                    docPinError = if (waitSec > 0) {
                        if (activeLanguage == AppLanguage.ES) {
                            "Demasiados intentos. Espera ${waitSec}s."
                        } else {
                            "Too many attempts. Wait ${waitSec}s."
                        }
                    } else null
                    showDocPinDialog = true
                } else {
                    // Fail closed: do NOT open a locked document without biometric/device lock or PIN
                    pendingPinTargetDocId = null
                    viewModel.emitMessage(
                        if (activeLanguage == AppLanguage.ES) {
                            "Configura huella, bloqueo de pantalla o un PIN de respaldo en Ajustes para abrir documentos bloqueados."
                        } else {
                            "Configure fingerprint, screen lock, or a backup PIN in Settings to open locked documents."
                        }
                    )
                }
            },
            onError = {
                if (profile?.hasBackupPin == true) {
                    val waitSec = com.example.util.PinAttemptGuard.remainingLockoutSeconds(context)
                    pendingUnlockMode = mode
                    docPinError = if (waitSec > 0) {
                        if (activeLanguage == AppLanguage.ES) {
                            "Demasiados intentos. Espera ${waitSec}s."
                        } else {
                            "Too many attempts. Wait ${waitSec}s."
                        }
                    } else null
                    showDocPinDialog = true
                } else {
                    pendingPinTargetDocId = null
                    viewModel.emitMessage(strings.biometricNotAvailable)
                }
            }
        )
    }

    IdgitalTheme(themeMode = activeTheme, dynamicColor = dynamicColor) {
        CompositionLocalProvider(LocalAppStrings provides strings) {
            if (!isWalletUnlocked && !bypassLockForShipments) {
                BiometricLockScreen(
                    userEmail = email,
                    userDisplayName = profile?.displayName?.ifBlank { displayName } ?: displayName,
                    userPhotoUrl = photoUrl,
                    hasPasswordProvider = hasPasswordProvider,
                    profile = profile,
                    updateNoticeMessage = if (pendingUpdateNotice) strings.appUpdatedMessage else null,
                    onUnlocked = {
                        if (pendingUpdateNotice) {
                            pendingUpdateNotice = false
                            AppUpdateManager.clearPendingUpdateNotice(context)
                        }
                        val target = pendingPostUnlockDestination
                        pendingPostUnlockDestination = null
                        bypassLockForShipments = false
                        viewModel.unlockWallet()
                        if (target != null) {
                            viewModel.navigate(target)
                        }
                    },
                    onCreatePin = { pin -> viewModel.setBackupPin(pin) },
                    onRehashPin = { pin -> viewModel.rehashBackupPinIfNeeded(pin, profile) },
                    onSignOut = { performSignOut() },
                    onOpenShipments = {
                        pendingPostUnlockDestination = null
                        bypassLockForShipments = true
                        viewModel.navigate(AppDestination.SHIPMENTS)
                    }
                )
                return@CompositionLocalProvider
            }

            // If viewing a single document (Private or Authority Lock Mode) while vault is unlocked, hide ALL wallet chrome!
            val docsList = (documentsState as? DataUiState.Success)?.data.orEmpty()
            val viewerDoc = activeViewerDocId?.let { id -> docsList.firstOrNull { it.id == id } }
            if (isWalletUnlocked && viewerDoc != null && viewerMode != ViewerMode.NONE) {
                LockedDocumentViewerScreen(
                    document = viewerDoc,
                    mode = viewerMode,
                    profile = profile,
                    onExitViewer = { viewModel.closeDocumentViewer() },
                    onSwitchToAuthorityMode = {
                        viewModel.openDocumentViewer(viewerDoc.id, ViewerMode.AUTHORITY_LOCKED)
                    },
                    onToggleLock = { locked -> viewModel.toggleDocumentLock(viewerDoc.id, locked) },
                    onSaveEdit = { updated -> viewModel.saveDocument(updated, strings.savedSuccessfully) },
                    onDelete = {
                        viewModel.deleteDocument(
                            viewerDoc.id,
                            strings.deletedSuccessfully,
                            viewerDoc.attachmentUri
                        )
                    },
                    onRehashPin = { pin -> viewModel.rehashBackupPinIfNeeded(pin, profile) },
                    kycRecord = kycRecord
                )
                return@CompositionLocalProvider
            }

            if (isWalletUnlocked && showKycScreen) {
                KycVerificationScreen(
                    documents = docsList,
                    currentRecord = kycRecord,
                    isSpanish = activeLanguage == AppLanguage.ES,
                    onKycUpdated = { updated ->
                        KycStore.save(context, userId, updated)
                        kycRecord = updated
                    },
                    onNavigateToDocuments = { openEditor ->
                        showKycScreen = false
                        openDocEditorSignal = openEditor
                        viewModel.navigate(AppDestination.DOCUMENTS)
                    },
                    onUpdateDocument = { updated ->
                        viewModel.saveDocument(updated, strings.kyc.cedulaPhotoUpdated)
                    },
                    onBack = { showKycScreen = false },
                    screenshotProtectionEnabled = profile?.screenshotProtectionEnabled ?: true
                )
                return@CompositionLocalProvider
            }

            // Handle Back navigation cleanly: locked Guías returns to lock screen; unlocked secondary tabs return to Home
            BackHandler(enabled = (!isWalletUnlocked && bypassLockForShipments) || (isWalletUnlocked && activeDestination != AppDestination.HOME)) {
                if (!isWalletUnlocked) {
                    pendingPostUnlockDestination = null
                    bypassLockForShipments = false
                } else {
                    viewModel.navigate(AppDestination.HOME)
                }
            }

            val navItems = remember(strings) {
                listOf(
                    Triple(AppDestination.HOME, strings.navHome, Icons.Rounded.Home to Icons.Outlined.Home),
                    Triple(AppDestination.DOCUMENTS, strings.navDocuments, Icons.Rounded.Badge to Icons.Outlined.Badge),
                    Triple(AppDestination.PAYMENTS, strings.navPayments, Icons.Rounded.AccountBalanceWallet to Icons.Outlined.AccountBalanceWallet),
                    Triple(AppDestination.SHIPMENTS, strings.shipments.navShipments, Icons.Rounded.LocalShipping to Icons.Outlined.LocalShipping),
                    Triple(AppDestination.SETTINGS, strings.navSettings, Icons.Rounded.Settings to Icons.Outlined.Settings),
                )
            }

            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useNavRail = maxWidth >= 600.dp

                Scaffold(
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    contentWindowInsets = WindowInsets.safeDrawing,
                    bottomBar = {
                        if (!useNavRail) {
                            NavigationBar {
                                navItems.forEach { (dest, label, icons) ->
                                    val selected = (if (isWalletUnlocked) activeDestination else AppDestination.SHIPMENTS) == dest
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { navigateWithLockPolicy(dest) },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) icons.first else icons.second,
                                                contentDescription = label
                                            )
                                        },
                                        label = {
                                            Text(
                                                text = label,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        },
                                        modifier = Modifier.testTag("nav_${dest.name.lowercase()}")
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        if (useNavRail) {
                            NavigationRail(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .windowInsetsPadding(WindowInsets.safeDrawing),
                                header = {
                                    Box(modifier = Modifier.padding(vertical = 12.dp)) {
                                        IdgitalIsotipo(size = 40.dp)
                                    }
                                }
                            ) {
                                navItems.forEach { (dest, label, icons) ->
                                    val selected = (if (isWalletUnlocked) activeDestination else AppDestination.SHIPMENTS) == dest
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { navigateWithLockPolicy(dest) },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) icons.first else icons.second,
                                                contentDescription = label
                                            )
                                        },
                                        label = {
                                            Text(
                                                text = label,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        },
                                        modifier = Modifier.testTag("rail_${dest.name.lowercase()}")
                                    )
                                }
                            }
                        }

                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            AnimatedContent(
                                targetState = if (isWalletUnlocked) activeDestination else AppDestination.SHIPMENTS,
                                transitionSpec = {
                                    fadeIn(animationSpec = tween(160)) togetherWith
                                        fadeOut(animationSpec = tween(100))
                                },
                                label = "main_nav_transition"
                            ) { dest ->
                                when (dest) {
                                    AppDestination.HOME -> HomeScreen(
                                        displayName = profile?.displayName?.ifBlank { displayName } ?: displayName,
                                        documentsState = documentsState,
                                        paymentMethodsState = paymentMethodsState,
                                        shipmentsState = shipmentsState,
                                        bcvRates = effectiveRates,
                                        isSyncingBcv = isSyncingBcv,
                                        onSyncBcv = {
                                            viewModel.syncBcvRates(
                                                manual = true,
                                                successMsgPrefix = strings.bcvRateUpdatedPrefix,
                                                errorMsg = strings.bcvRateSyncFailed,
                                            )
                                        },
                                        onLockWallet = {
                                            showKycScreen = false
                                            bypassLockForShipments = false
                                            viewModel.lockWallet()
                                        },
                                        onOpenSettings = { viewModel.navigate(AppDestination.SETTINGS) },
                                        onSeeAllDocuments = { viewModel.navigate(AppDestination.DOCUMENTS) },
                                        onAddDocument = {
                                            openDocEditorSignal = true
                                            viewModel.navigate(AppDestination.DOCUMENTS)
                                        },
                                        onSelectDocument = { doc -> pendingUnlockDoc = doc },
                                        onSeeAllPayments = { viewModel.navigate(AppDestination.PAYMENTS) },
                                        onAddPaymentMethod = {
                                            openPaymentEditorSignal = true
                                            viewModel.navigate(AppDestination.PAYMENTS)
                                        },
                                        onSeeAllShipments = { viewModel.navigate(AppDestination.SHIPMENTS) },
                                        onAddShipment = {
                                            openShipmentEditorSignal = true
                                            viewModel.navigate(AppDestination.SHIPMENTS)
                                        },
                                        onQuickPresetClick = { amount, concept ->
                                            viewModel.openQuickPaymentPreset(amount, concept)
                                        },
                                        kycRecord = kycRecord,
                                        onOpenKyc = { showKycScreen = true }
                                    )

                                    AppDestination.DOCUMENTS -> DocumentsScreen(
                                        documentsState = documentsState,
                                        defaultHolderName = profile?.displayName?.ifBlank { displayName } ?: displayName,
                                        defaultDocLock = profile?.documentLockDefault ?: true,
                                        openEditorSignal = openDocEditorSignal,
                                        onConsumeEditorSignal = { openDocEditorSignal = false },
                                        onSelectDocument = { doc -> pendingUnlockDoc = doc },
                                        onSaveDocument = { doc, done ->
                                            viewModel.saveDocument(doc, strings.savedSuccessfully) { ok ->
                                                if (ok) done()
                                            }
                                        },
                                        onDeleteDocument = { doc -> pendingDeleteDoc = doc },
                                        onOpenSettings = { viewModel.navigate(AppDestination.SETTINGS) }
                                    )

                                    AppDestination.PAYMENTS -> PaymentsScreen(
                                        paymentMethodsState = paymentMethodsState,
                                        paymentLogsState = paymentLogsState,
                                        bcvRates = effectiveRates,
                                        isSyncingBcv = isSyncingBcv,
                                        defaultHolderName = profile?.displayName?.ifBlank { displayName } ?: displayName,
                                        pendingAmount = pendingCalcAmount,
                                        pendingConcept = pendingCalcConcept,
                                        openEditorSignal = openPaymentEditorSignal,
                                        onConsumePendingPreset = { viewModel.consumePendingPreset() },
                                        onConsumeEditorSignal = { openPaymentEditorSignal = false },
                                        onSyncBcv = {
                                            viewModel.syncBcvRates(
                                                manual = true,
                                                successMsgPrefix = strings.bcvRateUpdatedPrefix,
                                                errorMsg = strings.bcvRateSyncFailed,
                                            )
                                        },
                                        onSaveMethod = { method, done ->
                                            viewModel.savePaymentMethod(method, strings.savedSuccessfully) { ok ->
                                                if (ok) done()
                                            }
                                        },
                                        onDeleteMethod = { id ->
                                            viewModel.deletePaymentMethod(id, strings.deletedSuccessfully)
                                        },
                                        onLogPayment = { concept, cur, orig, rate, ves, bCode, bName ->
                                            viewModel.logPayment(
                                                concept, cur, orig, rate, ves, bCode, bName,
                                                successMsg = strings.savedSuccessfully
                                            )
                                        },
                                        onConfirmPayment = { logId, ref ->
                                            viewModel.confirmPaymentLog(logId, ref, strings.savedSuccessfully)
                                        },
                                        onDeletePaymentLog = { logId ->
                                            viewModel.deletePaymentLog(logId, strings.deletedSuccessfully)
                                        },
                                        onClearPaymentLogs = {
                                            viewModel.clearAllPaymentLogs(strings.historyCleared)
                                        },
                                        onOpenSettings = { viewModel.navigate(AppDestination.SETTINGS) }
                                    )

                                    AppDestination.SHIPMENTS -> ShipmentsScreen(
                                        shipmentsState = shipmentsState,
                                        openEditorSignal = openShipmentEditorSignal,
                                        onConsumeEditorSignal = { openShipmentEditorSignal = false },
                                        onSaveShipment = { shipment, done ->
                                            viewModel.saveShipment(shipment, strings.savedSuccessfully) { ok ->
                                                if (ok) done()
                                            }
                                        },
                                        onUpdateStatus = { id, status ->
                                            viewModel.updateShipmentStatus(id, status, strings.savedSuccessfully)
                                        },
                                        onMarkChecked = { id ->
                                            viewModel.markShipmentChecked(id)
                                        },
                                        onDeleteShipment = { id ->
                                            viewModel.deleteShipment(id, strings.deletedSuccessfully)
                                        },
                                        onOpenSettings = { navigateWithLockPolicy(AppDestination.SETTINGS) },
                                        onShowMessage = { msg -> viewModel.emitMessage(msg) },
                                        isWalletLocked = !isWalletUnlocked,
                                        onRequestUnlock = {
                                            pendingPostUnlockDestination = null
                                            bypassLockForShipments = false
                                        }
                                    )

                                    AppDestination.SETTINGS -> SettingsScreen(
                                        userId = userId,
                                        userEmail = email,
                                        userDisplayName = profile?.displayName?.ifBlank { displayName } ?: displayName,
                                        userPhotoUrl = photoUrl,
                                        isGoogleUser = isGoogleUser,
                                        hasPasswordProvider = hasPasswordProvider,
                                        profile = profile,
                                        bcvRates = effectiveRates,
                                        onUpdateTheme = { viewModel.updateThemeMode(it) },
                                        onUpdateLanguage = { viewModel.updateLanguage(it) },
                                        onUpdateBooleanSetting = { field, value ->
                                            if (field == "appLockEnabled") {
                                                AppLockGuard.setAppLockEnabledCached(context, userId, value)
                                            }
                                            viewModel.updateBooleanSetting(field, value)
                                        },
                                        onUpdateManualRates = { usd, eur ->
                                            viewModel.updateManualRates(usd, eur)
                                        },
                                        onCreateOrChangePin = { pin -> viewModel.setBackupPin(pin) },
                                        onRemovePin = { viewModel.clearBackupPin() },
                                        onSignOut = { performSignOut() },
                                        onShowMessage = { msg -> viewModel.emitMessage(msg) },
                                        onUpdateDisplayName = { newName ->
                                            viewModel.updateDisplayName(
                                                rawName = newName,
                                                successMsg = strings.nameUpdatedSuccess,
                                                invalidMsg = strings.editNameInvalidError,
                                                onUpdated = { clean ->
                                                    onDisplayNameUpdated(clean)
                                                    scope.launch {
                                                        com.example.data.firebase.updateUserDisplayName(clean)
                                                    }
                                                }
                                            )
                                        },
                                        countryOfOrigin = com.example.data.model.resolveUserCountryOfOrigin(
                                            (documentsState as? DataUiState.Success)?.data.orEmpty()
                                        ),
                                        kycRecord = kycRecord,
                                        onOpenKyc = { showKycScreen = true }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Document unlock mode chooser (Authority Lock Mode vs Private View)
            pendingUnlockDoc?.let { doc ->
                UnlockActionSheetDialog(
                    document = doc,
                    onDismiss = { pendingUnlockDoc = null },
                    onOpenPrivate = {
                        pendingUnlockDoc = null
                        requestOpenDocument(doc, ViewerMode.PRIVATE)
                    },
                    onOpenAuthorityMode = {
                        pendingUnlockDoc = null
                        requestOpenDocument(doc, ViewerMode.AUTHORITY_LOCKED)
                    },
                    onDeleteClick = {
                        pendingUnlockDoc = null
                        pendingDeleteDoc = doc
                    }
                )
            }

            pendingDeleteDoc?.let { doc ->
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { pendingDeleteDoc = null },
                    title = { Text(strings.deleteDocument) },
                    text = { Text("${strings.confirmDeleteDoc}\n\n${doc.title}") },
                    confirmButton = {
                        androidx.compose.material3.TextButton(
                            onClick = {
                                pendingDeleteDoc = null
                                viewModel.deleteDocument(
                                    doc.id,
                                    strings.deletedSuccessfully,
                                    doc.attachmentUri
                                )
                            },
                            modifier = Modifier.testTag("confirm_delete_document_button")
                        ) {
                            Text(strings.delete, color = com.example.ui.theme.AlertCrimson)
                        }
                    },
                    dismissButton = {
                        androidx.compose.material3.TextButton(onClick = { pendingDeleteDoc = null }) {
                            Text(strings.cancel)
                        }
                    }
                )
            }

            if (showDocPinDialog) {
                val targetDocId = pendingPinTargetDocId
                PinVerificationDialog(
                    title = strings.enterPinTitle,
                    errorMessage = docPinError,
                    onDismiss = {
                        showDocPinDialog = false
                        pendingPinTargetDocId = null
                    },
                    onPinSubmitted = { entered ->
                        val waitSec = com.example.util.PinAttemptGuard.remainingLockoutSeconds(context)
                        if (waitSec > 0) {
                            docPinError = if (activeLanguage == AppLanguage.ES) {
                                "Demasiados intentos. Espera ${waitSec}s."
                            } else {
                                "Too many attempts. Wait ${waitSec}s."
                            }
                        } else if (BiometricHelper.verifyPin(entered, profile?.pinSalt, profile?.pinHash)) {
                            com.example.util.PinAttemptGuard.reset(context)
                            viewModel.rehashBackupPinIfNeeded(entered, profile)
                            showDocPinDialog = false
                            pendingPinTargetDocId = null
                            if (!targetDocId.isNullOrBlank()) {
                                viewModel.openDocumentViewer(targetDocId, pendingUnlockMode)
                            }
                        } else {
                            val lockedSec = com.example.util.PinAttemptGuard.recordFailure(context)
                            docPinError = if (lockedSec > 0) {
                                if (activeLanguage == AppLanguage.ES) {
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
        }
    }
}
