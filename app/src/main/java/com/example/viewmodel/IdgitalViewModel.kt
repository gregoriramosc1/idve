package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.IdgitalRepository
import com.example.data.model.AppLanguage
import com.example.data.model.DigitalDocument
import com.example.data.model.PaymentCurrency
import com.example.data.model.PaymentLog
import com.example.data.model.PaymentMethod
import com.example.data.model.ParcelShipment
import com.example.data.model.ParcelStatus
import com.example.data.model.ThemeMode
import com.example.data.model.UserProfile
import com.example.data.network.BcvRateCache
import com.example.data.network.BcvRateService
import com.example.data.network.BcvRates
import com.example.util.BiometricHelper
import com.example.util.Formatters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface DataUiState<out T> {
    data object Loading : DataUiState<Nothing>
    data class Success<T>(val data: T) : DataUiState<T>
    data class Error(val message: String) : DataUiState<Nothing>
}

enum class AppDestination {
    HOME, DOCUMENTS, PAYMENTS, SHIPMENTS, SETTINGS
}

enum class ViewerMode {
    NONE, PRIVATE, AUTHORITY_LOCKED
}

class IdgitalViewModel(
    private val repository: IdgitalRepository,
    private val currentUserId: String,
    private val userDisplayName: String,
    private val userEmail: String,
    private val initialLocked: Boolean = true,
    private val bcvService: BcvRateService = BcvRateService(),
    private val bcvRateCache: BcvRateCache? = null,
) : ViewModel() {

    val profileState: StateFlow<UserProfile?> = repository.observeProfile(currentUserId)
        .catch { error ->
            if (error is CancellationException) throw error
            emit(null)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    val documentsState: StateFlow<DataUiState<List<DigitalDocument>>> =
        repository.observeDocuments(currentUserId)
            .map<List<DigitalDocument>, DataUiState<List<DigitalDocument>>> { DataUiState.Success(it) }
            .catch { error ->
                if (error is CancellationException) throw error
                emit(DataUiState.Error(error.message ?: "Error al cargar documentos"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), DataUiState.Loading)

    val paymentMethodsState: StateFlow<DataUiState<List<PaymentMethod>>> =
        repository.observePaymentMethods(currentUserId)
            .map<List<PaymentMethod>, DataUiState<List<PaymentMethod>>> { DataUiState.Success(it) }
            .catch { error ->
                if (error is CancellationException) throw error
                emit(DataUiState.Error(error.message ?: "Error al cargar métodos de pago"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), DataUiState.Loading)

    val paymentLogsState: StateFlow<DataUiState<List<PaymentLog>>> =
        repository.observePaymentLogs(currentUserId)
            .map<List<PaymentLog>, DataUiState<List<PaymentLog>>> { DataUiState.Success(it) }
            .catch { error ->
                if (error is CancellationException) throw error
                emit(DataUiState.Error(error.message ?: "Error al cargar historial"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), DataUiState.Loading)

    val shipmentsState: StateFlow<DataUiState<List<ParcelShipment>>> =
        repository.observeShipments(currentUserId)
            .map<List<ParcelShipment>, DataUiState<List<ParcelShipment>>> { DataUiState.Success(it) }
            .catch { error ->
                if (error is CancellationException) throw error
                emit(DataUiState.Error(error.message ?: "Error al cargar guías"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), DataUiState.Loading)

    private val cachedRateSnapshot = bcvRateCache?.load()

    private val _bcvRates = MutableStateFlow(
        cachedRateSnapshot?.rates ?: BcvRates(
            usdToVes = FALLBACK_USD_RATE,
            eurToVes = FALLBACK_EUR_RATE,
            lastUpdatedLabel = "Referencia",
            isLive = false,
        )
    )
    val bcvRates: StateFlow<BcvRates> = _bcvRates.asStateFlow()

    private val _isSyncingBcv = MutableStateFlow(false)
    val isSyncingBcv: StateFlow<Boolean> = _isSyncingBcv.asStateFlow()

    private val _bcvSyncError = MutableStateFlow(false)
    val bcvSyncError: StateFlow<Boolean> = _bcvSyncError.asStateFlow()

    private var lastSuccessfulBcvSyncMillis: Long = 0L
    private var lastFailedBcvSyncMillis: Long = 0L

    private val _isWalletUnlocked = MutableStateFlow(!initialLocked)
    val isWalletUnlocked: StateFlow<Boolean> = _isWalletUnlocked.asStateFlow()

    private val _activeDestination = MutableStateFlow(AppDestination.HOME)
    val activeDestination: StateFlow<AppDestination> = _activeDestination.asStateFlow()

    private val _activeViewerDocId = MutableStateFlow<String?>(null)
    val activeViewerDocId: StateFlow<String?> = _activeViewerDocId.asStateFlow()

    private val _viewerMode = MutableStateFlow(ViewerMode.NONE)
    val viewerMode: StateFlow<ViewerMode> = _viewerMode.asStateFlow()

    // Calculator quick preset bridge
    private val _pendingCalcAmount = MutableStateFlow<String?>(null)
    val pendingCalcAmount: StateFlow<String?> = _pendingCalcAmount.asStateFlow()

    private val _pendingCalcConcept = MutableStateFlow<String?>(null)
    val pendingCalcConcept: StateFlow<String?> = _pendingCalcConcept.asStateFlow()

    private val _events = MutableSharedFlow<String>()
    val events: SharedFlow<String> = _events.asSharedFlow()

    private var initialLockApplied = false

    init {
        viewModelScope.launch {
            repository.ensureProfile(
                userId = currentUserId,
                displayName = userDisplayName.ifBlank { userEmail.substringBefore("@") },
                email = userEmail
            )
            syncBcvRates()
        }
        viewModelScope.launch {
            profileState.collect { profile ->
                if (profile != null && !initialLockApplied) {
                    initialLockApplied = true
                    if (!profile.appLockEnabled) {
                        _isWalletUnlocked.value = true
                    }
                }
            }
        }
    }

    fun emitMessage(message: String) {
        viewModelScope.launch {
            _events.emit(message)
        }
    }

    fun effectiveRates(profile: UserProfile?): BcvRates {
        val base = _bcvRates.value
        val customUsd = profile?.customBcvUsdRate?.takeIf { it > 0.0 }
        val customEur = profile?.customBcvEurRate?.takeIf { it > 0.0 }
        return if (customUsd != null || customEur != null) {
            base.copy(
                usdToVes = customUsd ?: base.usdToVes,
                eurToVes = customEur ?: base.eurToVes,
                isManualOverride = true,
                isLive = false
            )
        } else base
    }

    fun syncBcvRates(
        manual: Boolean = false,
        successMsgPrefix: String? = null,
        errorMsg: String? = null,
    ) {
        if (_isSyncingBcv.value) return
        viewModelScope.launch {
            _isSyncingBcv.value = true
            val result = bcvService.fetchLiveRates()
            result.onSuccess { live ->
                val now = System.currentTimeMillis()
                _bcvRates.value = live
                _bcvSyncError.value = false
                lastSuccessfulBcvSyncMillis = now
                lastFailedBcvSyncMillis = 0L
                bcvRateCache?.save(live, now)
                if (manual && !successMsgPrefix.isNullOrBlank()) {
                    _events.emit("$successMsgPrefix ${Formatters.formatRate(live.usdToVes)}")
                }
            }.onFailure {
                _bcvSyncError.value = true
                lastFailedBcvSyncMillis = System.currentTimeMillis()
                if (manual && !errorMsg.isNullOrBlank()) {
                    _events.emit(errorMsg)
                }
            }
            _isSyncingBcv.value = false
        }
    }

    fun syncBcvRatesIfStale(ignoreFailureBackoff: Boolean = false) {
        if (profileState.value?.autoSyncBcv == false) return
        if (_isSyncingBcv.value) return
        val now = System.currentTimeMillis()
        val isFresh = _bcvRates.value.isLive &&
            (now - lastSuccessfulBcvSyncMillis) < BCV_STALE_INTERVAL_MS
        if (isFresh) return
        if (!ignoreFailureBackoff && lastFailedBcvSyncMillis > 0L &&
            (now - lastFailedBcvSyncMillis) < BCV_RETRY_BACKOFF_MS
        ) {
            return
        }
        syncBcvRates(manual = false)
    }

    fun navigate(destination: AppDestination) {
        if (_viewerMode.value == ViewerMode.AUTHORITY_LOCKED) return
        _activeDestination.value = destination
        _viewerMode.value = ViewerMode.NONE
        _activeViewerDocId.value = null
    }

    fun openQuickPaymentPreset(amount: String, concept: String) {
        _pendingCalcAmount.value = amount
        _pendingCalcConcept.value = concept
        _activeDestination.value = AppDestination.PAYMENTS
    }

    fun consumePendingPreset() {
        _pendingCalcAmount.value = null
        _pendingCalcConcept.value = null
    }

    fun lockWallet() {
        _viewerMode.value = ViewerMode.NONE
        _activeViewerDocId.value = null
        _isWalletUnlocked.value = false
    }

    fun unlockWallet() {
        _isWalletUnlocked.value = true
    }

    fun openDocumentViewer(documentId: String, mode: ViewerMode) {
        _activeViewerDocId.value = documentId
        _viewerMode.value = mode
    }

    fun closeDocumentViewer() {
        _activeViewerDocId.value = null
        _viewerMode.value = ViewerMode.NONE
    }

    // --- PIN management ---

    fun setBackupPin(pin: String, onDone: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val salt = BiometricHelper.generateSalt()
            val hash = BiometricHelper.hashPin(pin, salt)
            val result = repository.updateProfileFields(
                currentUserId,
                mapOf("pinSalt" to salt, "pinHash" to hash)
            )
            onDone(result.isSuccess)
        }
    }

    fun rehashBackupPinIfNeeded(pin: String, profile: UserProfile?) {
        if (profile != null && BiometricHelper.needsPinRehash(profile.pinHash)) {
            setBackupPin(pin)
        }
    }

    fun clearBackupPin() {
        viewModelScope.launch {
            repository.updateProfileFields(
                currentUserId,
                mapOf("pinSalt" to null, "pinHash" to null)
            )
        }
    }

    // --- Profile updates ---

    fun updateThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            repository.updateProfileFields(currentUserId, mapOf("themeMode" to mode.name))
        }
    }

    fun updateLanguage(language: AppLanguage) {
        viewModelScope.launch {
            repository.updateProfileFields(currentUserId, mapOf("language" to language.name))
        }
    }

    fun updateDisplayName(
        rawName: String,
        successMsg: String,
        invalidMsg: String,
        onUpdated: (String) -> Unit = {}
    ) {
        val clean = com.example.data.firebase.sanitizeDisplayName(rawName)
        if (clean.length < 2) {
            emitMessage(invalidMsg)
            return
        }
        viewModelScope.launch {
            val res = repository.updateProfileFields(currentUserId, mapOf("displayName" to clean))
            if (res.isSuccess) {
                onUpdated(clean)
                _events.emit(successMsg)
            } else {
                _events.emit(res.exceptionOrNull()?.localizedMessage ?: invalidMsg)
            }
        }
    }

    fun updateBooleanSetting(field: String, value: Boolean) {
        viewModelScope.launch {
            repository.updateProfileFields(currentUserId, mapOf(field to value))
        }
    }

    fun updateManualRates(usd: Double?, eur: Double?) {
        viewModelScope.launch {
            repository.updateProfileFields(
                currentUserId,
                mapOf(
                    "customBcvUsdRate" to usd,
                    "customBcvEurRate" to eur
                )
            )
        }
    }

    // --- Documents CRUD ---

    fun saveDocument(
        doc: DigitalDocument,
        successMsg: String,
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = repository.saveDocument(doc.copy(userId = currentUserId))
            if (res.isSuccess) {
                _events.emit(successMsg)
                onComplete(true)
            } else {
                _events.emit(res.exceptionOrNull()?.localizedMessage ?: "Error al guardar")
                onComplete(false)
            }
        }
    }

    fun toggleDocumentLock(documentId: String, locked: Boolean) {
        viewModelScope.launch {
            val res = repository.toggleDocumentLock(documentId, locked)
            if (res.isFailure) {
                _events.emit(res.exceptionOrNull()?.localizedMessage ?: "Error al actualizar bloqueo")
            }
        }
    }

    fun deleteDocument(documentId: String, successMsg: String, attachmentUri: String? = null) {
        viewModelScope.launch {
            val res = repository.deleteDocument(documentId)
            if (res.isSuccess) {
                if (!attachmentUri.isNullOrBlank()) {
                    runCatching {
                        val file = com.example.util.AttachmentStorageHelper.resolveLocalFile(
                            android.net.Uri.parse(attachmentUri)
                        )
                        val sep = java.io.File.separator
                        val canonical = file?.canonicalPath.orEmpty()
                        if (file != null &&
                            file.exists() &&
                            file.isFile &&
                            file.parentFile?.name == "attachments" &&
                            canonical.contains("${sep}files${sep}attachments${sep}")
                        ) {
                            file.delete()
                        }
                    }
                }
                closeDocumentViewer()
                _events.emit(successMsg)
            } else {
                _events.emit(res.exceptionOrNull()?.localizedMessage ?: "Error al eliminar")
            }
        }
    }

    // --- Payment Methods CRUD ---

    fun savePaymentMethod(
        method: PaymentMethod,
        successMsg: String,
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = repository.savePaymentMethod(method.copy(userId = currentUserId))
            if (res.isSuccess) {
                _events.emit(successMsg)
                onComplete(true)
            } else {
                _events.emit(res.exceptionOrNull()?.localizedMessage ?: "Error al guardar")
                onComplete(false)
            }
        }
    }

    fun deletePaymentMethod(methodId: String, successMsg: String) {
        viewModelScope.launch {
            val res = repository.deletePaymentMethod(methodId)
            if (res.isSuccess) {
                _events.emit(successMsg)
            } else {
                _events.emit(res.exceptionOrNull()?.localizedMessage ?: "Error al eliminar")
            }
        }
    }

    // --- Payment Logs ---

    fun logPayment(
        concept: String,
        currency: PaymentCurrency,
        originalAmount: Double,
        bcvRate: Double,
        amountVes: Double,
        bankCode: String,
        bankName: String,
        reference: String = "",
        successMsg: String
    ) {
        viewModelScope.launch {
            val res = repository.logPayment(
                concept = concept,
                currency = currency,
                originalAmount = originalAmount,
                bcvRate = bcvRate,
                amountVes = amountVes,
                bankCode = bankCode,
                bankName = bankName,
                reference = reference
            )
            if (res.isSuccess) _events.emit(successMsg)
            else _events.emit(res.exceptionOrNull()?.localizedMessage ?: "Error al registrar pago")
        }
    }

    fun confirmPaymentLog(logId: String, reference: String, successMsg: String) {
        viewModelScope.launch {
            val res = repository.confirmPaymentLog(logId, reference)
            if (res.isSuccess) _events.emit(successMsg)
            else _events.emit(res.exceptionOrNull()?.localizedMessage ?: "Error al confirmar")
        }
    }

    fun deletePaymentLog(logId: String, successMsg: String) {
        viewModelScope.launch {
            val res = repository.deletePaymentLog(logId)
            if (res.isSuccess) _events.emit(successMsg)
            else _events.emit(res.exceptionOrNull()?.localizedMessage ?: "Error al eliminar registro")
        }
    }

    fun clearAllPaymentLogs(successMsg: String) {
        viewModelScope.launch {
            val res = repository.clearAllPaymentLogs()
            if (res.isSuccess) _events.emit(successMsg)
            else _events.emit(res.exceptionOrNull()?.localizedMessage ?: "Error al vaciar historial")
        }
    }

    // --- Parcel Shipments CRUD ---

    fun saveShipment(
        shipment: ParcelShipment,
        successMsg: String,
        onComplete: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = repository.saveShipment(shipment.copy(userId = currentUserId))
            if (res.isSuccess) {
                _events.emit(successMsg)
                onComplete(true)
            } else {
                _events.emit(res.exceptionOrNull()?.localizedMessage ?: "Error al guardar guía")
                onComplete(false)
            }
        }
    }

    fun updateShipmentStatus(shipmentId: String, newStatus: ParcelStatus, successMsg: String) {
        viewModelScope.launch {
            val res = repository.updateShipmentStatus(shipmentId, newStatus)
            if (res.isSuccess) _events.emit(successMsg)
            else _events.emit(res.exceptionOrNull()?.localizedMessage ?: "Error al actualizar estatus")
        }
    }

    fun markShipmentChecked(shipmentId: String) {
        viewModelScope.launch {
            repository.markShipmentChecked(shipmentId)
        }
    }

    fun deleteShipment(shipmentId: String, successMsg: String) {
        viewModelScope.launch {
            val res = repository.deleteShipment(shipmentId)
            if (res.isSuccess) _events.emit(successMsg)
            else _events.emit(res.exceptionOrNull()?.localizedMessage ?: "Error al eliminar guía")
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5000L
        const val BCV_STALE_INTERVAL_MS = 15 * 60 * 1000L
        const val BCV_RETRY_BACKOFF_MS = 20 * 1000L
        const val FALLBACK_USD_RATE = 950.65
        const val FALLBACK_EUR_RATE = 1014.43
    }
}
