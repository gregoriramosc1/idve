package com.example.data.local

import android.content.Context
import com.example.data.model.AppLanguage
import com.example.data.model.DigitalDocument
import com.example.data.model.DocumentAccent
import com.example.data.model.DocumentCategory
import com.example.data.model.ParcelCarrier
import com.example.data.model.ParcelShipment
import com.example.data.model.ParcelStatus
import com.example.data.model.PaymentCurrency
import com.example.data.model.PaymentLog
import com.example.data.model.PaymentMethod
import com.example.data.model.PaymentMethodType
import com.example.data.model.PaymentStatus
import com.example.data.model.SHIPMENT_REMINDER_INTERVALS_HOURS
import com.example.data.model.ThemeMode
import com.example.data.model.UserProfile
import com.example.data.model.sanitizeHttpsUrl
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

class IdgitalRepository(
    private val db: IdgitalDatabase,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        IdgitalDatabase.getInstance(context.applicationContext)
    )

    private val profileDao get() = db.userProfileDao()
    private val documentDao get() = db.digitalDocumentDao()
    private val paymentMethodDao get() = db.paymentMethodDao()
    private val paymentLogDao get() = db.paymentLogDao()
    private val shipmentDao get() = db.parcelShipmentDao()

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Inicia sesión para acceder a tus registros.")

    // --- User Profile ---

    fun observeProfile(userId: String): Flow<UserProfile?> =
        profileDao.observeProfile(userId)

    suspend fun ensureProfile(
        userId: String,
        displayName: String,
        email: String
    ): Result<Unit> = try {
        val uid = requireUserId()
        check(uid == userId) { "La cuenta activa no coincide." }
        val existing = profileDao.getProfile(uid)
        if (existing == null) {
            val now = System.currentTimeMillis()
            profileDao.upsert(
                UserProfile(
                    id = uid,
                    userId = uid,
                    displayName = displayName.take(100),
                    email = email.take(160),
                    themeMode = ThemeMode.LIGHT.name,
                    language = AppLanguage.ES.name,
                    dynamicColorEnabled = false,
                    appLockEnabled = true,
                    documentLockDefault = true,
                    screenshotProtectionEnabled = true,
                    autoSyncBcv = true,
                    createdAt = now,
                    updatedAt = now,
                )
            )
        }
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun updateProfileFields(
        userId: String,
        updates: Map<String, Any?>
    ): Result<Unit> = try {
        val uid = requireUserId()
        check(uid == userId) { "La cuenta activa no coincide." }
        val now = System.currentTimeMillis()
        var profile = profileDao.getProfile(uid) ?: UserProfile(
            id = uid,
            userId = uid,
            displayName = auth.currentUser?.displayName.orEmpty().take(100),
            email = auth.currentUser?.email.orEmpty().take(160),
            createdAt = now,
            updatedAt = now
        )
        updates.forEach { (key, value) ->
            profile = when (key) {
                "displayName" -> profile.copy(displayName = (value as? String)?.take(100) ?: profile.displayName)
                "themeMode" -> profile.copy(themeMode = ThemeMode.fromRaw(value as? String).name)
                "language" -> profile.copy(language = AppLanguage.fromRaw(value as? String).name)
                "dynamicColorEnabled" -> profile.copy(dynamicColorEnabled = value as? Boolean ?: profile.dynamicColorEnabled)
                "appLockEnabled" -> profile.copy(appLockEnabled = value as? Boolean ?: profile.appLockEnabled)
                "documentLockDefault" -> profile.copy(documentLockDefault = value as? Boolean ?: profile.documentLockDefault)
                "screenshotProtectionEnabled" -> profile.copy(screenshotProtectionEnabled = value as? Boolean ?: profile.screenshotProtectionEnabled)
                "autoSyncBcv" -> profile.copy(autoSyncBcv = value as? Boolean ?: profile.autoSyncBcv)
                "customBcvUsdRate" -> profile.copy(customBcvUsdRate = (value as? Number)?.toDouble())
                "customBcvEurRate" -> profile.copy(customBcvEurRate = (value as? Number)?.toDouble())
                "pinHash" -> profile.copy(pinHash = value as? String)
                "pinSalt" -> profile.copy(pinSalt = value as? String)
                else -> profile
            }
        }
        profileDao.upsert(profile.copy(id = uid, userId = uid, updatedAt = now))
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    // --- Digital Documents ---

    fun observeDocuments(userId: String): Flow<List<DigitalDocument>> =
        documentDao.observeByUser(userId).map { list ->
            list.sortedByDescending { maxOf(it.updatedAt, it.createdAt) }
        }

    suspend fun saveDocument(doc: DigitalDocument): Result<String> = try {
        val uid = requireUserId()
        val title = doc.title.trim().take(120)
        val number = doc.documentNumber.trim().take(60)
        val holder = doc.holderName.trim().take(120)
        val issuer = doc.issuer.trim().take(100)
        require(title.isNotEmpty() && number.isNotEmpty() && holder.isNotEmpty() && issuer.isNotEmpty()) {
            "Campos obligatorios incompletos"
        }

        val now = System.currentTimeMillis()
        val isNew = doc.id.isBlank()
        val id = if (isNew) UUID.randomUUID().toString() else doc.id
        val existing = if (isNew) null else documentDao.getByIdAndUser(id, uid)
        val createdAt = existing?.createdAt?.takeIf { it > 0L } ?: now

        val sanitized = DigitalDocument(
            id = id,
            userId = uid,
            title = title,
            category = DocumentCategory.fromRaw(doc.category).name,
            documentNumber = number,
            holderName = holder,
            issuer = issuer,
            issueDate = doc.issueDate.trim().take(30),
            expiryDate = doc.expiryDate.trim().take(30),
            lastUpdatedDate = doc.lastUpdatedDate.trim().take(30),
            verificationUrl = sanitizeHttpsUrl(doc.verificationUrl).take(500),
            qrPayload = doc.qrPayload.trim().take(800),
            notes = doc.notes.trim().take(500),
            attachmentUri = doc.attachmentUri?.takeIf { it.isNotBlank() }?.take(500),
            attachmentName = doc.attachmentName?.takeIf { it.isNotBlank() }?.take(160),
            attachmentMimeType = doc.attachmentMimeType?.takeIf { it.isNotBlank() }?.take(100),
            locked = doc.locked,
            accentKey = DocumentAccent.fromRaw(doc.accentKey).name,
            createdAt = createdAt,
            updatedAt = now,
        )
        documentDao.upsert(sanitized)
        Result.success(id)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun toggleDocumentLock(documentId: String, locked: Boolean): Result<Unit> = try {
        val uid = requireUserId()
        require(documentId.isNotBlank()) { "Document ID required" }
        documentDao.updateLock(documentId, uid, locked, System.currentTimeMillis())
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun deleteDocument(documentId: String): Result<Unit> = try {
        val uid = requireUserId()
        require(documentId.isNotBlank()) { "Document ID required" }
        documentDao.deleteByIdAndUser(documentId, uid)
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    // --- Payment Methods ---

    fun observePaymentMethods(userId: String): Flow<List<PaymentMethod>> =
        paymentMethodDao.observeByUser(userId).map { list ->
            list.sortedWith(
                compareByDescending<PaymentMethod> { it.primaryMethod }
                    .thenByDescending { maxOf(it.updatedAt, it.createdAt) }
            )
        }

    suspend fun savePaymentMethod(method: PaymentMethod): Result<String> = try {
        val uid = requireUserId()
        val alias = method.alias.trim().take(80)
        val bankCode = method.bankCode.trim().take(10)
        val bankName = method.bankName.trim().take(100)
        val taxId = method.taxId.trim().take(30)
        val holder = method.holderName.trim().take(120)
        require(alias.isNotEmpty() && bankCode.length >= 4 && bankName.isNotEmpty() && taxId.isNotEmpty() && holder.isNotEmpty()) {
            "Campos obligatorios incompletos"
        }

        val now = System.currentTimeMillis()
        val isNew = method.id.isBlank()
        val id = if (isNew) UUID.randomUUID().toString() else method.id
        val existing = if (isNew) null else paymentMethodDao.getByIdAndUser(id, uid)
        val createdAt = existing?.createdAt?.takeIf { it > 0L } ?: now

        val sanitized = PaymentMethod(
            id = id,
            userId = uid,
            alias = alias,
            methodType = PaymentMethodType.fromRaw(method.methodType).name,
            bankCode = bankCode,
            bankName = bankName,
            phoneNumber = method.phoneNumber.trim().take(24),
            taxId = taxId,
            accountNumber = method.accountNumber.trim().take(30),
            holderName = holder,
            primaryMethod = method.primaryMethod,
            createdAt = createdAt,
            updatedAt = now,
        )
        paymentMethodDao.upsert(sanitized)
        Result.success(id)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun deletePaymentMethod(methodId: String): Result<Unit> = try {
        val uid = requireUserId()
        require(methodId.isNotBlank()) { "Method ID required" }
        paymentMethodDao.deleteByIdAndUser(methodId, uid)
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    // --- Payment Logs ---

    fun observePaymentLogs(userId: String): Flow<List<PaymentLog>> =
        paymentLogDao.observeByUser(userId).map { list ->
            list.sortedByDescending { maxOf(it.createdAt, it.updatedAt) }
        }

    suspend fun logPayment(
        concept: String,
        currency: PaymentCurrency,
        originalAmount: Double,
        bcvRate: Double,
        amountVes: Double,
        bankCode: String,
        bankName: String,
        reference: String = ""
    ): Result<Unit> = try {
        val uid = requireUserId()
        require(concept.isNotBlank() && originalAmount > 0 && bcvRate > 0 && amountVes > 0) {
            "Monto o concepto inválido"
        }
        val now = System.currentTimeMillis()
        val trimmedRef = reference.trim().take(60)
        val entry = PaymentLog(
            id = UUID.randomUUID().toString(),
            userId = uid,
            concept = concept.trim().take(120),
            currency = currency.name,
            originalAmount = originalAmount,
            bcvRate = bcvRate,
            amountVes = amountVes,
            bankCode = bankCode.trim().take(10),
            bankName = bankName.trim().take(100),
            reference = trimmedRef,
            status = if (trimmedRef.isNotBlank()) PaymentStatus.CONFIRMADO.name else PaymentStatus.PREPARADO.name,
            createdAt = now,
            updatedAt = now,
        )
        paymentLogDao.upsert(entry)
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun confirmPaymentLog(logId: String, reference: String): Result<Unit> = try {
        val uid = requireUserId()
        require(logId.isNotBlank()) { "Log ID required" }
        paymentLogDao.confirmLog(
            id = logId,
            userId = uid,
            reference = reference.trim().take(60),
            status = PaymentStatus.CONFIRMADO.name,
            updatedAt = System.currentTimeMillis()
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun deletePaymentLog(logId: String): Result<Unit> = try {
        val uid = requireUserId()
        require(logId.isNotBlank()) { "Log ID required" }
        paymentLogDao.deleteByIdAndUser(logId, uid)
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun clearAllPaymentLogs(): Result<Unit> = try {
        val uid = requireUserId()
        paymentLogDao.clearAllByUser(uid)
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    // --- Parcel Shipments ---

    fun observeShipments(userId: String): Flow<List<ParcelShipment>> =
        shipmentDao.observeByUser(userId).map { list ->
            list.sortedWith(
                compareByDescending<ParcelShipment> { it.parsedStatus.isActive }
                    .thenByDescending { maxOf(it.updatedAt, it.createdAt) }
            )
        }

    suspend fun saveShipment(shipment: ParcelShipment): Result<String> = try {
        val uid = requireUserId()
        val safeCarrier = ParcelCarrier.fromRaw(shipment.carrier)
        val safeStatus = ParcelStatus.fromRaw(shipment.status)
        val carrierName = shipment.carrierName.trim().ifBlank { safeCarrier.displayName }.take(80)
        val trackingNumber = shipment.trackingNumber.trim().take(80)
        val description = shipment.description.trim().take(120)
        require(carrierName.isNotEmpty() && trackingNumber.isNotEmpty() && description.isNotEmpty()) {
            "Completa la empresa, el número de guía y la descripción."
        }
        val safeInterval = shipment.reminderIntervalHours
            .takeIf { it in SHIPMENT_REMINDER_INTERVALS_HOURS } ?: 12
        val safeUrl = sanitizeHttpsUrl(shipment.trackingUrl).ifBlank { safeCarrier.defaultTrackingUrl }
        val safeReminder = if (safeStatus == ParcelStatus.ENTREGADO) false else shipment.reminderEnabled

        val now = System.currentTimeMillis()
        val isNew = shipment.id.isBlank()
        val id = if (isNew) UUID.randomUUID().toString() else shipment.id
        val existing = if (isNew) null else shipmentDao.getByIdAndUser(id, uid)
        val createdAt = existing?.createdAt?.takeIf { it > 0L } ?: now

        val sanitized = ParcelShipment(
            id = id,
            userId = uid,
            carrier = safeCarrier.name,
            carrierName = carrierName,
            trackingNumber = trackingNumber,
            description = description,
            origin = shipment.origin.trim().take(80),
            destination = shipment.destination.trim().take(80),
            status = safeStatus.name,
            trackingUrl = safeUrl,
            reminderEnabled = safeReminder,
            reminderIntervalHours = safeInterval,
            notes = shipment.notes.trim().take(500),
            lastCheckedAt = shipment.lastCheckedAt?.takeIf { it >= 0L },
            createdAt = createdAt,
            updatedAt = now,
        )
        shipmentDao.upsert(sanitized)
        Result.success(id)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun updateShipmentStatus(
        shipmentId: String,
        newStatus: ParcelStatus,
        checkedAtMillis: Long = System.currentTimeMillis()
    ): Result<Unit> = try {
        val uid = requireUserId()
        require(shipmentId.isNotBlank()) { "Shipment ID required" }
        val existing = shipmentDao.getByIdAndUser(shipmentId, uid)
        val reminderEnabled = if (newStatus == ParcelStatus.ENTREGADO) {
            false
        } else {
            existing?.reminderEnabled ?: true
        }
        shipmentDao.updateStatus(
            id = shipmentId,
            userId = uid,
            status = newStatus.name,
            checkedAt = checkedAtMillis,
            reminderEnabled = reminderEnabled,
            updatedAt = System.currentTimeMillis()
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun markShipmentChecked(
        shipmentId: String,
        checkedAtMillis: Long = System.currentTimeMillis()
    ): Result<Unit> = try {
        val uid = requireUserId()
        require(shipmentId.isNotBlank()) { "Shipment ID required" }
        shipmentDao.markChecked(
            id = shipmentId,
            userId = uid,
            checkedAt = checkedAtMillis,
            updatedAt = System.currentTimeMillis()
        )
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun deleteShipment(shipmentId: String): Result<Unit> = try {
        val uid = requireUserId()
        require(shipmentId.isNotBlank()) { "Shipment ID required" }
        shipmentDao.deleteByIdAndUser(shipmentId, uid)
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }
}
