package com.example.data.kyc

import android.content.Context
import android.net.Uri
import com.example.data.model.DocumentCategory
import com.example.data.model.DigitalDocument
import com.example.util.AttachmentStorageHelper

enum class KycStatus {
    NOT_STARTED,
    VERIFIED,
    REJECTED;

    companion object {
        fun fromRaw(raw: String?): KycStatus =
            entries.firstOrNull { it.name == raw } ?: NOT_STARTED
    }
}

data class KycRecord(
    val status: KycStatus = KycStatus.NOT_STARTED,
    val verifiedAt: Long = 0L,
    val confidenceScore: Int = 0,
    val cedulaDocId: String = "",
    val rifDocId: String = "",
    val cedulaNumber: String = "",
    val rifNumber: String = "",
    val holderName: String = "",
    val summary: String = "",
) {
    val isVerified: Boolean get() = status == KycStatus.VERIFIED
}

data class KycEligibility(
    val cedulaDoc: DigitalDocument? = null,
    val rifDoc: DigitalDocument? = null,
    val hasCedula: Boolean = false,
    val cedulaHasReadablePhoto: Boolean = false,
    val hasRif: Boolean = false,
) {
    val canStartFaceCheck: Boolean
        get() = cedulaDoc != null && cedulaHasReadablePhoto && rifDoc != null

    val completedPrerequisites: Int
        get() = (if (hasCedula && cedulaHasReadablePhoto) 1 else 0) + (if (hasRif) 1 else 0)
}

/**
 * Evaluates whether the user has uploaded the minimum required documents for KYC:
 * 1) Cédula de Identidad (with a readable photo/PDF attachment for face comparison)
 * 2) RIF
 */
fun evaluateKycEligibility(documents: List<DigitalDocument>): KycEligibility {
    val cedulaCandidates = documents
        .filter { it.parsedCategory == DocumentCategory.CEDULA }
        .sortedByDescending { it.updatedAt }

    // Prefer the most recently updated Cédula that actually has an attachment.
    val selectedCedula = cedulaCandidates.firstOrNull { isReadableAttachmentUri(it.attachmentUri) }
        ?: cedulaCandidates.firstOrNull()

    val selectedRif = documents
        .filter { it.parsedCategory == DocumentCategory.RIF }
        .maxByOrNull { it.updatedAt }

    val cedulaReadable = selectedCedula != null && isReadableAttachmentUri(selectedCedula.attachmentUri)

    return KycEligibility(
        cedulaDoc = selectedCedula,
        rifDoc = selectedRif,
        hasCedula = selectedCedula != null,
        cedulaHasReadablePhoto = cedulaReadable,
        hasRif = selectedRif != null,
    )
}

fun isReadableAttachmentUri(rawUri: String?): Boolean {
    val trimmed = rawUri?.trim().orEmpty()
    if (trimmed.isBlank()) return false
    val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return false
    val localFile = AttachmentStorageHelper.resolveLocalFile(uri)
    return if (localFile != null) {
        localFile.exists() && localFile.isFile && localFile.length() > 0L
    } else {
        // Non-file content:// URI — actual readability will be confirmed when decoding.
        !uri.scheme.isNullOrBlank()
    }
}

/**
 * Local-only per-user KYC verification badge store backed by SharedPreferences.
 * Survives app updates without touching Room schema migrations.
 */
object KycStore {
    private const val PREFS_NAME = "idve_kyc_prefs"

    private fun key(uid: String, field: String): String = "kyc_${uid}_${field}"

    fun load(context: Context, userId: String): KycRecord {
        if (userId.isBlank()) return KycRecord()
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val payloadRaw = prefs.getString(key(userId, "payload"), null)
        if (payloadRaw != null) {
            val decrypted = com.example.util.VaultCrypto.decryptString(payloadRaw) ?: return KycRecord()
            return runCatching {
                val json = org.json.JSONObject(decrypted)
                val status = KycStatus.fromRaw(json.optString("status"))
                if (status == KycStatus.NOT_STARTED) return KycRecord()
                KycRecord(
                    status = status,
                    verifiedAt = json.optLong("verified_at", 0L),
                    confidenceScore = json.optInt("confidence", 0).coerceIn(0, 100),
                    cedulaDocId = json.optString("cedula_doc_id"),
                    rifDocId = json.optString("rif_doc_id"),
                    cedulaNumber = json.optString("cedula_number"),
                    rifNumber = json.optString("rif_number"),
                    holderName = json.optString("holder_name"),
                    summary = json.optString("summary"),
                )
            }.getOrDefault(KycRecord())
        }

        // Legacy plaintext migration path
        val legacyStatusRaw = prefs.getString(key(userId, "status"), null) ?: return KycRecord()
        val status = KycStatus.fromRaw(legacyStatusRaw)
        if (status == KycStatus.NOT_STARTED) return KycRecord()
        val migrated = KycRecord(
            status = status,
            verifiedAt = prefs.getLong(key(userId, "verified_at"), 0L),
            confidenceScore = prefs.getInt(key(userId, "confidence"), 0).coerceIn(0, 100),
            cedulaDocId = prefs.getString(key(userId, "cedula_doc_id"), "").orEmpty(),
            rifDocId = prefs.getString(key(userId, "rif_doc_id"), "").orEmpty(),
            cedulaNumber = prefs.getString(key(userId, "cedula_number"), "").orEmpty(),
            rifNumber = prefs.getString(key(userId, "rif_number"), "").orEmpty(),
            holderName = prefs.getString(key(userId, "holder_name"), "").orEmpty(),
            summary = prefs.getString(key(userId, "summary"), "").orEmpty(),
        )
        save(context, userId, migrated)
        return migrated
    }

    fun save(context: Context, userId: String, record: KycRecord) {
        if (userId.isBlank()) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = org.json.JSONObject().apply {
            put("status", record.status.name)
            put("verified_at", record.verifiedAt)
            put("confidence", record.confidenceScore.coerceIn(0, 100))
            put("cedula_doc_id", record.cedulaDocId)
            put("rif_doc_id", record.rifDocId)
            put("cedula_number", record.cedulaNumber)
            put("rif_number", record.rifNumber)
            put("holder_name", record.holderName)
            put("summary", record.summary)
        }
        runCatching {
            val encrypted = com.example.util.VaultCrypto.encryptString(json.toString())
            prefs.edit()
                .putString(key(userId, "payload"), encrypted)
                .remove(key(userId, "status"))
                .remove(key(userId, "verified_at"))
                .remove(key(userId, "confidence"))
                .remove(key(userId, "cedula_doc_id"))
                .remove(key(userId, "rif_doc_id"))
                .remove(key(userId, "cedula_number"))
                .remove(key(userId, "rif_number"))
                .remove(key(userId, "holder_name"))
                .remove(key(userId, "summary"))
                .apply()
        }
    }

    fun clear(context: Context, userId: String) {
        if (userId.isBlank()) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .remove(key(userId, "payload"))
            .remove(key(userId, "status"))
            .remove(key(userId, "verified_at"))
            .remove(key(userId, "confidence"))
            .remove(key(userId, "cedula_doc_id"))
            .remove(key(userId, "rif_doc_id"))
            .remove(key(userId, "cedula_number"))
            .remove(key(userId, "rif_number"))
            .remove(key(userId, "holder_name"))
            .remove(key(userId, "summary"))
            .apply()
    }
}
