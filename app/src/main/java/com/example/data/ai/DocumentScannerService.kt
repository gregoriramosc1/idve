package com.example.data.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import com.example.data.model.DocumentCategory
import com.example.data.model.ParcelCarrier
import com.example.data.model.PaymentMethodType
import com.example.data.model.VenezuelanBanks
import com.example.data.model.sanitizeHttpsUrl
import com.example.util.AttachmentStorageHelper
import com.example.util.VaultCrypto
import java.io.ByteArrayInputStream
import java.io.InputStream
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.File
import java.util.UUID

private const val TAG = "DocumentScannerAI"
private const val PRIMARY_TIMEOUT_MS = 30_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val MAX_IMAGE_EDGE_PX = 1280

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class ScannedDocumentResult(
    val category: DocumentCategory,
    val title: String,
    val documentNumber: String,
    val holderName: String,
    val issuer: String,
    val issueDate: String,
    val expiryDate: String,
    val lastUpdatedDate: String,
    val verificationUrl: String,
    val notes: String,
    val nationality: String = ""
)

data class ScannedPaymentResult(
    val alias: String,
    val methodType: PaymentMethodType,
    val bankCode: String,
    val bankName: String,
    val phoneNumber: String,
    val taxId: String,
    val accountNumber: String,
    val holderName: String
)

data class ScannedShipmentResult(
    val carrier: ParcelCarrier,
    val carrierName: String,
    val trackingNumber: String,
    val description: String,
    val origin: String,
    val destination: String,
    val trackingUrl: String,
    val notes: String
)

class DocumentScannerService {

    private val documentSchema = Schema.obj(
        properties = mapOf(
            "category" to Schema.enumeration(
                values = listOf("RIF", "LICENCIA", "VEHICULO", "ACADEMICO", "GREMIAL", "CEDULA", "IVSS", "FACTURA", "OTRO"),
                description = "Exact Venezuelan document category. Use CEDULA for Cédula de Identidad (SAIME), RIF for SENIAT, IVSS for Cuenta Individual / Seguro Social (IVSS), FACTURA for printed/digital invoices, thermal receipts, or purchase tickets."
            ),
            "title" to Schema.string(
                description = "Exact official title: 'Registro de Información Fiscal' for RIF, 'Cédula de Identidad' for CEDULA, 'Cuenta Individual' for IVSS, 'Factura — <Comercio>' for FACTURA."
            ),
            "documentNumber" to Schema.string(
                description = "ID number with prefix (V-, E-, J-, G-, P-, C-) and NO dots or spaces. Example Cédula/IVSS: V-20123456. Example RIF: J-12345678-9. For FACTURA: invoice/receipt/control number."
            ),
            "holderName" to Schema.string(
                description = "Full holder name in natural order: NOMBRES followed by APELLIDOS (never inverted, never labels). For companies use Razón Social. For FACTURA: customer name if printed, otherwise 'Consumidor Final'."
            ),
            "issuer" to Schema.string(description = "Issuing entity: SAIME, SENIAT, INTT, SAREN, SACS, MPPS, IVSS, University, or merchant/store name for FACTURA."),
            "issueDate" to Schema.string(
                description = "REQUIRED field. Issue date (F. EXPEDICIÓN / EXPEDICIÓN / EXP on Cédula; FECHA DE INSCRIPCIÓN on RIF; fecha de ingreso/inscripción on IVSS; fecha de emisión/compra on FACTURA) normalized as YYYY-MM-DD (or YYYY-MM if only month/year). NEVER put birth date (F. NACIMIENTO) here!"
            ),
            "expiryDate" to Schema.string(
                description = "Expiry date (F. VENCIMIENTO / VENCIMIENTO / VENCE / VENC on Cédula, Licencia, Carnet) or warranty limit date for FACTURA if printed, normalized as YYYY-MM-DD (or YYYY-MM if only month/year). Inspect the lower half and right side carefully — NEVER skip this on a Cédula! MUST be empty string for RIF, IVSS, or if not applicable/illegible."
            ),
            "lastUpdatedDate" to Schema.string(
                description = "Last updated or report emission date (FECHA DE ÚLTIMA ACTUALIZACIÓN / fecha de emisión o consulta) normalized as YYYY-MM-DD, mainly for RIF and IVSS."
            ),
            "verificationUrl" to Schema.string(description = "Verification URL or QR link if clearly visible, else empty"),
            "notes" to Schema.string(description = "Organized extra details e.g. for Cédula: 'Nacimiento: YYYY-MM-DD · Estado civil: ... · Condición: TRANSEÚNTE/RESIDENTE' (if extranjero); for RIF: fiscal address; for IVSS: semanas cotizadas, último patrono, estatus y nro. patronal; for FACTURA: total pagado (Bs./USD), RIF del comercio, nro. control/máquina fiscal, subtotal/IVA, método de pago y artículos principales."),
            "nationality" to Schema.string(description = "Country of origin / nationality printed on foreign Venezuelan Cédula de Identidad (yellow E- card, field 'NACIONALIDAD', e.g. 'España', 'Colombia', 'Portugal', 'Italia'). Empty string for Venezuelan V- IDs or when not visible.")
        ),
        optionalProperties = listOf("verificationUrl", "notes", "lastUpdatedDate", "nationality")
    )

    private val paymentSchema = Schema.obj(
        properties = mapOf(
            "alias" to Schema.string(description = "Friendly account label e.g. Banesco Pago Móvil"),
            "methodType" to Schema.enumeration(
                values = listOf("PAGO_MOVIL", "TRANSFERENCIA"),
                description = "PAGO_MOVIL if phone-based, TRANSFERENCIA if 20-digit account number"
            ),
            "bankCode" to Schema.string(description = "4-digit Venezuelan bank code (e.g. 0102, 0105, 0108, 0134, 0172, 0191)"),
            "bankName" to Schema.string(description = "Bank name"),
            "phoneNumber" to Schema.string(description = "Venezuelan mobile phone number digits e.g. 04141234567 if visible"),
            "taxId" to Schema.string(description = "ID or RIF with prefix (V-, E-, J-, G-, P-, C-) if visible"),
            "accountNumber" to Schema.string(description = "20-digit bank account number digits if visible"),
            "holderName" to Schema.string(description = "Account holder name if visible")
        ),
        optionalProperties = listOf("phoneNumber", "accountNumber", "holderName", "taxId")
    )

    private val shipmentSchema = Schema.obj(
        properties = mapOf(
            "carrier" to Schema.enumeration(
                values = listOf("MRW", "ZOOM", "TEALCA", "DOMESA", "LIBERTY_EXPRESS", "OTRO"),
                description = "Exact Venezuelan courier company detected from logos, header, tracking terms, or URL."
            ),
            "carrierName" to Schema.string(
                description = "Display name of the courier company (e.g. 'MRW', 'Zoom', 'Tealca', 'Domesa', 'Liberty Express', or custom name if OTRO)."
            ),
            "trackingNumber" to Schema.string(
                description = "Primary guide / tracking number (guía / nro de envío / tracking), typically prominently printed in large bold digits at the top (e.g. '1737262666'). Do NOT use phone numbers, RIF/Cédula, security codes (Cod.Seg), or secondary order barcodes."
            ),
            "description" to Schema.string(
                description = "Short description of the package contents if visible. If contents are not listed, summarize briefly using sender/store or weight (e.g. 'Envío MercadoLibre · 1.20 kg' or 'Paquete 1.20 kg'). Never leave empty if any clue exists."
            ),
            "origin" to Schema.string(
                description = "Origin city (and branch/agency if concise, e.g. 'Caracas - La Urbina' or 'Caracas'). Read 'Origen:' first. Expand Venezuelan courier codes like CCS -> Caracas, VLN -> Valencia, MUN -> Maturín, MCBO/MAR -> Maracaibo, BRM/BQM -> Barquisimeto, PZO -> Puerto Ordaz, MRD -> Mérida, PMV -> Porlamar. Leave empty only if origin is completely absent."
            ),
            "destination" to Schema.string(
                description = "Destination city (and state if clearly printed, e.g. 'Maturín, Monagas' or 'Valencia, Carabobo'). Read 'Destino:' carefully — ignore empty PARROQUIA/MUNICIPIO labels, 'N/D', and phone numbers. Expand top-right destination hub code (e.g. MUN -> Maturín) only if consistent with the address."
            ),
            "trackingUrl" to Schema.string(
                description = "Official HTTPS tracking portal URL (always starting with https://). Convert any printed http:// courier URL to https://. Empty string if unsure."
            ),
            "notes" to Schema.string(
                description = "Concise summary of useful label metadata if readable: Remitente, Destinatario, Fecha, Peso, Cod.Seg, Teléfono, or secondary code. Keep under 280 characters."
            )
        ),
        optionalProperties = listOf("carrierName", "description", "origin", "destination", "trackingUrl", "notes")
    )

    private fun buildConfig(schema: Schema, level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = schema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryDocModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(documentSchema, ThinkingLevel.MEDIUM)
        )
    }

    private val fallbackDocModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(documentSchema, ThinkingLevel.MINIMAL)
        )
    }

    private val primaryPayModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(paymentSchema, ThinkingLevel.LOW)
        )
    }

    private val fallbackPayModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(paymentSchema, ThinkingLevel.MINIMAL)
        )
    }

    private val primaryShipmentModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(shipmentSchema, ThinkingLevel.LOW)
        )
    }

    private val fallbackShipmentModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(shipmentSchema, ThinkingLevel.MINIMAL)
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model transient failure; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun scanDocument(bitmap: Bitmap): Result<ScannedDocumentResult> {
        return try {
            val promptContent = content {
                image(bitmap)
                text(
                    "Analiza cuidadosamente esta imagen de un documento oficial venezolano y extrae cada dato con máxima precisión.\n" +
                        "REGLAS ESTRICTAS POR DOCUMENTO:\n" +
                        "1) CÉDULA DE IDENTIDAD (SAIME):\n" +
                        "- category: CEDULA, title: 'Cédula de Identidad', issuer: 'SAIME'.\n" +
                        "- documentNumber: Lee la letra (V o E) seguida del número SIN puntos ni espacios (ej: 'V 20.123.456' -> 'V-20123456').\n" +
                        "- holderName: Lee primero el campo NOMBRES y luego APELLIDOS en orden natural 'NOMBRES APELLIDOS' (ej: 'Juan Carlos Pérez Gómez'). NO inviertas el orden ni incluyas etiquetas como 'NOMBRES'.\n" +
                        "- FECHAS DE LA CÉDULA (¡LEE LAS TRES CON CUIDADO!):\n" +
                        "  * F. NACIMIENTO / NAC: NO va en issueDate ni en expiryDate; ponla en notes ('Nacimiento: YYYY-MM-DD').\n" +
                        "  * F. EXPEDICIÓN / EXP / EMISIÓN: va en issueDate (YYYY-MM-DD o YYYY-MM).\n" +
                        "  * F. VENCIMIENTO / VENC / VENCE: va en expiryDate (YYYY-MM-DD o YYYY-MM). Revisa especialmente la línea inferior, al lado o debajo de F. EXPEDICIÓN, cerca de la firma del Director o en formato mes/año (ej: 10/2034 o OCT 2034). NO omitas expiryDate si está impresa.\n" +
                        "- notes: Si son legibles, incluye 'Nacimiento: YYYY-MM-DD · Estado civil: ...'.\n" +
                        "- CÉDULA DE EXTRANJERO (amarilla, prefijo 'E' o etiqueta 'EXTRANJERO'): lee con mucha atención el campo 'NACIONALIDAD' (ej: 'ESPAÑA', 'COLOMBIA', 'PORTUGAL', 'ITALIA') y colócalo en 'nationality' (país de procedencia limpio, ej: 'España'). Además incluye 'Condición: ...' (ej: TRANSEÚNTE / RESIDENTE) en notes.\n" +
                        "2) RIF (SENIAT):\n" +
                        "- category: RIF, title: 'Registro de Información Fiscal', issuer: 'SENIAT'.\n" +
                        "- documentNumber: Prefijo V-, E-, J-, G-, P- o C- seguido de los dígitos sin puntos ni espacios (conserva el guion del dígito verificador si aparece, ej: 'J-12345678-9').\n" +
                        "- holderName: Nombre completo o Razón Social limpio.\n" +
                        "- issueDate: Fecha de inscripción/emisión en YYYY-MM-DD.\n" +
                        "- lastUpdatedDate: Fecha de última actualización en YYYY-MM-DD.\n" +
                        "- expiryDate: DEBE quedar vacío (el RIF no vence).\n" +
                        "3) INTT (4 documentos oficiales, issuer: 'INTT'):\n" +
                        "   * Certificado de Circulación: category: VEHICULO, title: 'Certificado de Circulación'.\n" +
                        "   * Título del Vehículo (certificado de registro / título de propiedad): category: VEHICULO, title: 'Título del Vehículo'.\n" +
                        "   * Licencia de Conducir: category: LICENCIA, title: 'Licencia de Conducir (1ra|2da|3ra|4ta|5ta)' según el grado impreso (ej: 'Licencia de Conducir (3ra)').\n" +
                        "   * Certificado Médico Vial: category: OTRO, title: 'Certificado Médico Vial'.\n" +
                        "   Extrae número, titular, issueDate y expiryDate en YYYY-MM-DD y detalles en notes.\n" +
                        "4) IVSS — CUENTA INDIVIDUAL (Instituto Venezolano de los Seguros Sociales):\n" +
                        "- category: IVSS, title: 'Cuenta Individual', issuer: 'IVSS'.\n" +
                        "- documentNumber: Cédula del asegurado con prefijo V- o E- sin puntos ni espacios (ej: 'V-18765432').\n" +
                        "- holderName: Nombre completo del asegurado.\n" +
                        "- issueDate: Fecha de ingreso o primera inscripción si aparece (YYYY-MM-DD).\n" +
                        "- lastUpdatedDate: Fecha de emisión o consulta del reporte (YYYY-MM-DD).\n" +
                        "- expiryDate: DEBE quedar vacío (no vence).\n" +
                        "- notes: Resume ordenadamente semanas cotizadas, último patrono/empresa, estatus (activo/cesante/pensionado) y nro. patronal si son legibles.\n" +
                        "5) FACTURA / RECIBO IMPRESO (papel térmico, factura fiscal o digital):\n" +
                        "- category: FACTURA.\n" +
                        "- title: 'Factura — <Nombre del comercio>' (si no se distingue el comercio usa 'Factura de Compra').\n" +
                        "- issuer: Nombre comercial o razón social del comercio/proveedor.\n" +
                        "- documentNumber: Nro. de factura, recibo o control (si no hay, usa nro. de operación o referencia corta).\n" +
                        "- holderName: Nombre del cliente si aparece; si no aparece usa 'Consumidor Final'.\n" +
                        "- issueDate: Fecha de emisión/compra en YYYY-MM-DD.\n" +
                        "- expiryDate: Fecha límite de garantía si se indica explícitamente; si no, vacío.\n" +
                        "- notes: Resumen ordenado con Total pagado (Bs./USD), RIF del comercio, Nro. control / máquina fiscal, Subtotal / IVA, método de pago y artículos principales.\n" +
                        "6) Otros (SAREN / Títulos universitarios, SACS/MPPS): extrae número, titular, emisor, issueDate y expiryDate en YYYY-MM-DD y detalles en notes.\n" +
                        "Si la foto está girada, lee igualmente el texto correctamente. Si un campo no es legible déjalo vacío."
                )
            }

            val jsonString = runWithFallback(primaryDocModel, fallbackDocModel) { model ->
                val buffer = StringBuilder()
                model.generateContentStream(promptContent).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) buffer.append(delta)
                }
                buffer.toString()
            }

            if (jsonString.isBlank()) {
                return Result.failure(IllegalStateException("No se pudo leer información de la imagen."))
            }

            val json = JSONObject(jsonString)
            val rawNotes = json.optString("notes").trim()
            val rawCategory = DocumentCategory.fromRaw(json.optString("category", "OTRO"))
            val rawIssuer = json.optString("issuer").ifBlank { rawCategory.defaultIssuer }.trim()
            val rawTitle = json.optString("title").trim()
            val isIvssDoc = rawCategory == DocumentCategory.IVSS ||
                rawIssuer.lowercase().contains("ivss") ||
                rawIssuer.lowercase().contains("seguros sociales") ||
                rawTitle.lowercase().contains("cuenta individual")
            val category = if (isIvssDoc) DocumentCategory.IVSS else rawCategory
            val isInttDoc = !isIvssDoc && category != DocumentCategory.FACTURA && (
                rawIssuer.lowercase().contains("intt") ||
                    category == DocumentCategory.LICENCIA ||
                    category == DocumentCategory.VEHICULO ||
                    rawTitle.lowercase().contains("médico vial") ||
                    rawTitle.lowercase().contains("medico vial")
                )
            val normalizedIssuer = when {
                category == DocumentCategory.CEDULA -> "SAIME"
                category == DocumentCategory.RIF -> "SENIAT"
                category == DocumentCategory.IVSS -> "IVSS"
                isInttDoc -> "INTT"
                else -> rawIssuer.ifBlank { category.defaultIssuer }
            }
            val normalizedTitle = when {
                category == DocumentCategory.CEDULA -> "Cédula de Identidad"
                category == DocumentCategory.RIF -> "Registro de Información Fiscal"
                category == DocumentCategory.IVSS -> "Cuenta Individual"
                category == DocumentCategory.FACTURA -> {
                    when {
                        rawTitle.isNotBlank() -> rawTitle
                        normalizedIssuer.isNotBlank() && normalizedIssuer != DocumentCategory.FACTURA.defaultIssuer -> "Factura — $normalizedIssuer"
                        else -> "Factura de Compra"
                    }
                }
                category == DocumentCategory.VEHICULO && isInttDoc -> {
                    val normTitle = rawTitle.lowercase()
                    if (normTitle.contains("título") || normTitle.contains("titulo") || normTitle.contains("propiedad")) {
                        "Título del Vehículo"
                    } else {
                        "Certificado de Circulación"
                    }
                }
                category == DocumentCategory.OTRO && isInttDoc -> "Certificado Médico Vial"
                else -> rawTitle.ifBlank { category.name }
            }
            val normalizedHolder = normalizeHolderName(json.optString("holderName")).ifBlank {
                if (category == DocumentCategory.FACTURA) "Consumidor Final" else ""
            }
            val rawExpiry = json.optString("expiryDate").trim()
                .ifBlank { json.optString("fechaVencimiento").trim() }
                .ifBlank { json.optString("vencimiento").trim() }
                .ifBlank { extractExpiryDateFromText(rawNotes) }
            val normalizedNumber = normalizeDocumentNumber(json.optString("documentNumber"), category)
            val isForeignId = category == DocumentCategory.CEDULA && normalizedNumber.uppercase().startsWith("E")
            val normalizedNationality = if (isForeignId) {
                com.example.data.model.normalizeCountryOfOrigin(
                    json.optString("nationality").ifBlank {
                        com.example.data.model.extractForeignCountryFromNotes(rawNotes)
                    }
                )
            } else ""
            val finalNotes = if (isForeignId && normalizedNationality.isNotBlank()) {
                com.example.data.model.upsertCountryOfOriginInNotes(rawNotes, normalizedNationality)
            } else rawNotes
            val result = ScannedDocumentResult(
                category = category,
                title = normalizedTitle,
                documentNumber = normalizedNumber,
                holderName = normalizedHolder,
                issuer = normalizedIssuer,
                issueDate = normalizeIsoDate(json.optString("issueDate")),
                expiryDate = if (category == DocumentCategory.RIF || category == DocumentCategory.IVSS) "" else normalizeIsoDate(rawExpiry),
                lastUpdatedDate = normalizeIsoDate(json.optString("lastUpdatedDate")),
                verificationUrl = json.optString("verificationUrl").trim(),
                notes = finalNotes,
                nationality = normalizedNationality
            )
            Result.success(result)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Document scan timed out", e)
            Result.failure(Exception("Tiempo agotado al analizar la foto. Intenta de nuevo."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Document scan failed", e)
            Result.failure(com.example.util.mapAiFailure(e, isSpanish = true))
        }
    }

    suspend fun scanPaymentMethod(bitmap: Bitmap): Result<ScannedPaymentResult> {
        return try {
            val promptContent = content {
                image(bitmap)
                text(
                    "Analiza esta imagen o captura de datos bancarios de Venezuela (Pago Móvil, tarjeta de coordenadas/información, " +
                        "captura de banco o transferencia). Extrae código de banco de 4 dígitos (ej. 0102 Venezuela, 0105 Mercantil, " +
                        "0108 Provincial, 0134 Banesco, 0172 Bancamiga, 0191 BNC), nombre del banco, teléfono (si es Pago Móvil), " +
                        "número de cuenta de 20 dígitos (si es transferencia), cédula/RIF con prefijo (V-, E-, J-, G-, P-, C-) y titular. " +
                        "Si un campo no aparece déjalo vacío."
                )
            }

            val jsonString = runWithFallback(primaryPayModel, fallbackPayModel) { model ->
                val buffer = StringBuilder()
                model.generateContentStream(promptContent).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) buffer.append(delta)
                }
                buffer.toString()
            }

            if (jsonString.isBlank()) {
                return Result.failure(IllegalStateException("No se pudieron detectar datos bancarios en la imagen."))
            }

            val json = JSONObject(jsonString)
            val methodType = PaymentMethodType.fromRaw(json.optString("methodType", "PAGO_MOVIL"))
            val rawBankCode = json.optString("bankCode").filter { it.isDigit() }.take(4)
            val bankInfo = if (rawBankCode.length == 4) {
                VenezuelanBanks.byCode(rawBankCode)
            } else {
                val rawName = json.optString("bankName").lowercase()
                VenezuelanBanks.list.firstOrNull { rawName.isNotBlank() && it.name.lowercase().contains(rawName) }
                    ?: VenezuelanBanks.byCode("0134")
            }

            val result = ScannedPaymentResult(
                alias = json.optString("alias").ifBlank { "${bankInfo.name} ${if (methodType == PaymentMethodType.PAGO_MOVIL) "Pago Móvil" else "Cuenta"}" },
                methodType = methodType,
                bankCode = bankInfo.code,
                bankName = bankInfo.name,
                phoneNumber = json.optString("phoneNumber").filter { it.isDigit() },
                taxId = json.optString("taxId").trim().uppercase(),
                accountNumber = json.optString("accountNumber").filter { it.isDigit() },
                holderName = json.optString("holderName").trim()
            )
            Result.success(result)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Payment scan timed out", e)
            Result.failure(Exception("Tiempo agotado al leer los datos bancarios. Intenta de nuevo."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Payment scan failed", e)
            Result.failure(com.example.util.mapAiFailure(e, isSpanish = true))
        }
    }

    suspend fun scanShipmentLabel(
        bitmap: Bitmap,
        qrRawHint: String = ""
    ): Result<ScannedShipmentResult> {
        return try {
            val qrHintSection = if (qrRawHint.isNotBlank()) {
                "\nDATO DETECTADO EN CÓDIGO QR/BARRAS DE LA MISMA IMAGEN: \"${qrRawHint.take(400)}\". " +
                    "Úsalo para confirmar la empresa o número de guía, pero prioriza el texto impreso de la etiqueta si es más claro."
            } else {
                ""
            }
            val promptContent = content {
                image(bitmap)
                text(
                    "Analiza cuidadosamente esta foto de una guía, etiqueta o recibo de encomienda de Venezuela " +
                        "(MRW, Zoom, Tealca, Domesa, Liberty Express u otra empresa) y extrae TODOS los datos visibles.\n" +
                        "REGLAS ESTRICTAS:\n" +
                        "1) carrier y carrierName: Identifica la empresa por logo, encabezado, códigos o términos al pie " +
                        "(por ejemplo 'ZOOM' o 'zoom.red' -> ZOOM / 'Zoom'; 'MRW' -> MRW; 'TEALCA' -> TEALCA; 'DOMESA' -> DOMESA; 'Liberty Express' -> LIBERTY_EXPRESS).\n" +
                        "2) trackingNumber: Extrae el número de guía PRINCIPAL impreso en grande (ej. '1737262666'). " +
                        "NO confundas con teléfono, RIF/Cédula, código de seguridad (Cod.Seg) ni códigos secundarios del pie.\n" +
                        "3) origin: Lee la línea 'Origen:' (y el código de agencia si aplica). Extrae el NOMBRE DE LA CIUDAD " +
                        "(ej. 'CCS - ZOOM LA URBINA' -> 'Caracas - La Urbina'). Si solo aparece un código IATA/ciudad venezolano, conviértelo al nombre real " +
                        "(CCS=Caracas, MUN=Maturín, VLN=Valencia, MAR/MCBO=Maracaibo, BRM/BQM=Barquisimeto, PZO=Puerto Ordaz, PMV=Porlamar, " +
                        "MRD=Mérida, CUM=Cumaná, CBL=Ciudad Bolívar, BNS/BRN=Barinas, PLC/BLA=Barcelona / Puerto La Cruz, STD/SCT=San Cristóbal).\n" +
                        "4) destination: Lee la línea 'Destino:' completa para obtener la CIUDAD y ESTADO destino (ej. '...; MATURIN; MONAGAS; VENEZUELA' -> 'Maturín, Monagas'). " +
                        "NO incluyas teléfonos, 'PARROQUIA: ;', 'MUNICIPIO: ;', ni 'N/D'. Prioriza la dirección explícita de 'Destino:' sobre códigos sueltos como 'MER' junto al peso.\n" +
                        "5) description: Si el contenido está escrito úsalo; si no, crea una descripción breve útil (ej. 'Envío MercadoLibre · 1.20 kg' o 'Paquete 1.20 kg').\n" +
                        "6) trackingUrl: Siempre con https:// (si la guía dice http://www.zoom.red usa https://zoom.red).\n" +
                        "7) notes: Resume de forma ordenada remitente, destinatario, fecha, peso, Cod.Seg y teléfono si son legibles (sin inventar datos).\n" +
                        "Si la imagen está inclinada o ligeramente girada, lee igualmente el texto con precisión." +
                        qrHintSection
                )
            }

            val jsonString = runWithFallback(primaryShipmentModel, fallbackShipmentModel) { model ->
                val buffer = StringBuilder()
                model.generateContentStream(promptContent).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) buffer.append(delta)
                }
                buffer.toString()
            }

            if (jsonString.isBlank()) {
                return Result.failure(IllegalStateException("No se pudo leer información de la guía en la imagen."))
            }

            val json = JSONObject(jsonString)
            val result = normalizeShipmentScan(
                rawCarrier = json.optString("carrier"),
                rawCarrierName = json.optString("carrierName"),
                rawTrackingNumber = json.optString("trackingNumber"),
                rawDescription = json.optString("description"),
                rawOrigin = json.optString("origin"),
                rawDestination = json.optString("destination"),
                rawTrackingUrl = json.optString("trackingUrl"),
                rawNotes = json.optString("notes"),
                fallbackText = qrRawHint
            )
            Result.success(result)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Shipment label scan timed out", e)
            Result.failure(Exception("Tiempo agotado al leer la guía. Intenta de nuevo."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Shipment label scan failed", e)
            Result.failure(com.example.util.mapAiFailure(e, isSpanish = true))
        }
    }

    companion object {
        private val DATE_DMY_REGEX = Regex("^(\\d{1,2})[/\\-.\\s](\\d{1,2})[/\\-.\\s](\\d{4})$")
        private val DATE_YMD_REGEX = Regex("^(\\d{4})[/\\-.\\s](\\d{1,2})[/\\-.\\s](\\d{1,2})$")
        private val DATE_MY_REGEX = Regex("^(\\d{1,2})[/\\-.\\s](\\d{4})$")
        private val DATE_SPANISH_DMY_REGEX = Regex("^(\\d{1,2})[/\\-.\\s]+(?:de\\s+)?([A-Za-zÁÉÍÓÚáéíóú]+)\\.?[/\\-.\\s]+(?:de\\s+)?(\\d{4})$", RegexOption.IGNORE_CASE)
        private val DATE_SPANISH_MY_REGEX = Regex("^([A-Za-zÁÉÍÓÚáéíóú]+)\\.?[/\\-.\\s]+(?:de\\s+)?(\\d{4})$", RegexOption.IGNORE_CASE)
        private val NOTES_EXPIRY_REGEX = Regex(
            "(?:f\\.?\\s*)?(?:vencimiento|venc\\.?|vence|expir[ay]|exp\\.?\\s*date)[:\\s]+([0-9]{4}[/\\-.][0-9]{1,2}[/\\-.][0-9]{1,2}|[0-9]{1,2}[/\\-.][0-9]{1,2}[/\\-.][0-9]{4}|[0-9]{1,2}[/\\-.][0-9]{4}|[A-Za-z]{3,10}[\\s/\\-.]+[0-9]{4})",
            RegexOption.IGNORE_CASE
        )

        private val SPANISH_MONTHS = mapOf(
            "ene" to "01", "enero" to "01", "jan" to "01",
            "feb" to "02", "febrero" to "02",
            "mar" to "03", "marzo" to "03",
            "abr" to "04", "abril" to "04", "apr" to "04",
            "may" to "05", "mayo" to "05",
            "jun" to "06", "junio" to "06",
            "jul" to "07", "julio" to "07",
            "ago" to "08", "agosto" to "08", "aug" to "08",
            "sep" to "09", "set" to "09", "sept" to "09", "septiembre" to "09", "setiembre" to "09",
            "oct" to "10", "octubre" to "10",
            "nov" to "11", "noviembre" to "11",
            "dic" to "12", "diciembre" to "12", "dec" to "12"
        )

        /**
         * Defensive extraction if an expiry date was placed inside the notes field.
         */
        fun extractExpiryDateFromText(text: String): String {
            if (text.isBlank()) return ""
            return NOTES_EXPIRY_REGEX.find(text)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        }

        /**
         * Normalizes scanned Venezuelan document numbers (strips dots/spaces, keeps valid prefix).
         */
        fun normalizeDocumentNumber(raw: String, category: DocumentCategory): String {
            val cleaned = raw.trim().uppercase()
                .replace(".", "")
                .replace(" ", "")
                .replace("–", "-")
                .replace("—", "-")
            if (cleaned.isBlank()) return ""
            return when (category) {
                DocumentCategory.CEDULA, DocumentCategory.IVSS -> {
                    val prefix = if (cleaned.startsWith("E")) "E" else "V"
                    val digits = cleaned.filter { it.isDigit() }
                    if (digits.isBlank()) "" else "$prefix-$digits"
                }
                DocumentCategory.RIF -> {
                    val first = cleaned.firstOrNull()?.toString().orEmpty()
                    val prefix = if (first in listOf("V", "E", "J", "G", "P", "C")) first else "V"
                    val body = if (first in listOf("V", "E", "J", "G", "P", "C")) cleaned.drop(1) else cleaned
                    val digitsAndDash = body.removePrefix("-").filter { it.isDigit() || it == '-' }.trim('-')
                    if (digitsAndDash.isBlank()) "" else "$prefix-$digitsAndDash"
                }
                else -> cleaned
            }
        }

        /**
         * Normalizes DD/MM/YYYY, YYYY/MM/DD, MM/YYYY, and Spanish month dates (e.g. "OCT 2034",
         * "15 OCT 2034") into strict YYYY-MM-DD (or YYYY-MM) format.
         */
        fun normalizeIsoDate(raw: String): String {
            val cleaned = raw.trim().replace(Regex("\\s+"), " ")
            if (cleaned.isBlank()) return ""
            DATE_YMD_REGEX.matchEntire(cleaned)?.let { m ->
                val y = m.groupValues[1]
                val mo = m.groupValues[2].padStart(2, '0')
                val d = m.groupValues[3].padStart(2, '0')
                return "$y-$mo-$d"
            }
            DATE_DMY_REGEX.matchEntire(cleaned)?.let { m ->
                val d = m.groupValues[1].padStart(2, '0')
                val mo = m.groupValues[2].padStart(2, '0')
                val y = m.groupValues[3]
                return "$y-$mo-$d"
            }
            DATE_SPANISH_DMY_REGEX.matchEntire(cleaned)?.let { m ->
                val d = m.groupValues[1].padStart(2, '0')
                val mo = SPANISH_MONTHS[m.groupValues[2].lowercase()]
                val y = m.groupValues[3]
                if (mo != null) return "$y-$mo-$d"
            }
            DATE_MY_REGEX.matchEntire(cleaned)?.let { m ->
                val mo = m.groupValues[1].padStart(2, '0')
                val y = m.groupValues[2]
                return "$y-$mo"
            }
            DATE_SPANISH_MY_REGEX.matchEntire(cleaned)?.let { m ->
                val mo = SPANISH_MONTHS[m.groupValues[1].lowercase()]
                val y = m.groupValues[2]
                if (mo != null) return "$y-$mo"
            }
            return cleaned
        }

        /**
         * Collapses whitespace and formats ALL-CAPS scanned names into readable Title Case.
         */
        fun normalizeHolderName(raw: String): String {
            val collapsed = raw.trim().replace(Regex("\\s+"), " ")
            if (collapsed.isBlank()) return ""
            val isAllUpper = collapsed.any { it.isLetter() } && collapsed == collapsed.uppercase()
            if (!isAllUpper) return collapsed
            return collapsed.split(" ").joinToString(" ") { word ->
                val lower = word.lowercase()
                if (lower in setOf("de", "del", "la", "las", "los", "y", "c.a.", "s.a.")) {
                    lower
                } else {
                    lower.replaceFirstChar { ch -> ch.uppercase() }
                }
            }.replaceFirstChar { ch -> ch.uppercase() }
        }

        private val VENEZUELAN_CITY_CODES = mapOf(
            "CCS" to "Caracas",
            "MUN" to "Maturín",
            "VLN" to "Valencia",
            "MAR" to "Maracaibo",
            "MCBO" to "Maracaibo",
            "BRM" to "Barquisimeto",
            "BQM" to "Barquisimeto",
            "PZO" to "Puerto Ordaz",
            "CBL" to "Ciudad Bolívar",
            "PMV" to "Porlamar",
            "BLA" to "Barcelona",
            "PLC" to "Puerto La Cruz",
            "BNA" to "Barcelona",
            "MRD" to "Mérida",
            "VIG" to "El Vigía",
            "STD" to "San Cristóbal",
            "SCT" to "San Cristóbal",
            "SCB" to "San Cristóbal",
            "CUM" to "Cumaná",
            "BNS" to "Barinas",
            "BRN" to "Barinas",
            "LSP" to "Punto Fijo",
            "COR" to "Coro",
            "VLV" to "Valera",
            "AGV" to "Acarigua",
            "GNR" to "Guanare",
            "SFD" to "San Fernando de Apure",
            "SJV" to "San Juan de los Morros",
            "LFR" to "La Fría",
            "VRA" to "La Guaira",
            "GRC" to "Guarenas",
            "GTT" to "Guatire",
            "CLZ" to "Calabozo",
            "TUP" to "Tucupita",
            "PAY" to "Puerto Ayacucho",
            "TGR" to "El Tigre",
            "CBV" to "Cabimas",
            "SNC" to "San Carlos",
            "SFP" to "San Felipe",
            "LTV" to "Los Teques",
            "MRY" to "Maracay",
            "MYC" to "Maracay"
        )

        private val CITY_CODE_PREFIX_REGEX = Regex("^([A-Z]{3,4})\\s*[-–/\\s]\\s*(.+)$")
        private val LABEL_PREFIX_REGEX = Regex("^(?:origen|destino|ciudad|agencia)\\s*:\\s*", RegexOption.IGNORE_CASE)

        fun normalizeCarrierFromHints(
            rawCarrier: String,
            rawCarrierName: String,
            rawTrackingUrl: String = "",
            rawNotes: String = ""
        ): ParcelCarrier {
            val combined = "$rawCarrier $rawCarrierName $rawTrackingUrl $rawNotes".lowercase()
            return when {
                combined.contains("liberty") -> ParcelCarrier.LIBERTY_EXPRESS
                combined.contains("domesa") -> ParcelCarrier.DOMESA
                combined.contains("tealca") -> ParcelCarrier.TEALCA
                combined.contains("zoom") -> ParcelCarrier.ZOOM
                combined.contains("mrw") -> ParcelCarrier.MRW
                else -> ParcelCarrier.fromRaw(rawCarrier.trim().uppercase())
            }
        }

        fun normalizeShipmentCity(raw: String): String {
            var cleaned = raw.trim()
                .replace(LABEL_PREFIX_REGEX, "")
                .replace(Regex("\\s+"), " ")
                .trim(' ', '-', ';', ',', '.')
            if (cleaned.isBlank() || cleaned.equals("N/D", ignoreCase = true)) return ""

            // Expand standalone code like "CCS" or "MUN"
            VENEZUELAN_CITY_CODES[cleaned.uppercase()]?.let { return it }

            // Expand leading code like "CCS - Zoom La Urbina" -> "Caracas - Zoom La Urbina"
            CITY_CODE_PREFIX_REGEX.matchEntire(cleaned)?.let { match ->
                val code = match.groupValues[1].uppercase()
                val rest = match.groupValues[2].trim()
                val expanded = VENEZUELAN_CITY_CODES[code]
                if (expanded != null && !rest.lowercase().contains(expanded.lowercase())) {
                    cleaned = "$expanded - $rest"
                }
            }

            // Convert ALL-CAPS city strings like "MATURIN, MONAGAS" into readable Title Case
            val isAllUpper = cleaned.any { it.isLetter() } && cleaned == cleaned.uppercase()
            val formatted = if (isAllUpper) {
                cleaned.split(" ").joinToString(" ") { token ->
                    val lower = token.lowercase()
                    when (lower) {
                        "de", "del", "la", "las", "los", "y", "s.r.l", "c.a.", "s.a." -> lower
                        else -> lower.replaceFirstChar { it.uppercase() }
                    }
                }.replaceFirstChar { it.uppercase() }
            } else {
                cleaned
            }
            return formatted.take(100)
        }

        fun normalizeShipmentScan(
            rawCarrier: String,
            rawCarrierName: String,
            rawTrackingNumber: String,
            rawDescription: String,
            rawOrigin: String,
            rawDestination: String,
            rawTrackingUrl: String,
            rawNotes: String,
            fallbackText: String = ""
        ): ScannedShipmentResult {
            val carrier = normalizeCarrierFromHints(
                rawCarrier = rawCarrier,
                rawCarrierName = rawCarrierName,
                rawTrackingUrl = rawTrackingUrl,
                rawNotes = "$rawNotes $fallbackText"
            )
            val resolvedCarrierName = when {
                carrier != ParcelCarrier.OTRO -> carrier.displayName
                rawCarrierName.isNotBlank() -> rawCarrierName.trim().take(60)
                else -> carrier.displayName
            }
            val cleanedTracking = rawTrackingNumber.trim()
                .uppercase()
                .replace(Regex("""[^A-Z0-9\-_]"""), "")
                .take(40)
            val upgradedUrl = rawTrackingUrl.trim().let { url ->
                if (url.startsWith("http://", ignoreCase = true)) {
                    "https://" + url.substringAfter("://")
                } else {
                    url
                }
            }
            val safeUrl = sanitizeHttpsUrl(upgradedUrl).ifBlank { carrier.defaultTrackingUrl }
            return ScannedShipmentResult(
                carrier = carrier,
                carrierName = resolvedCarrierName,
                trackingNumber = cleanedTracking,
                description = rawDescription.trim().replace(Regex("\\s+"), " ").take(120),
                origin = normalizeShipmentCity(rawOrigin),
                destination = normalizeShipmentCity(rawDestination),
                trackingUrl = safeUrl,
                notes = rawNotes.trim().replace(Regex("\\s+"), " ").take(320)
            )
        }

        fun createCameraCaptureUri(context: Context): Uri {
            val dir = File(context.cacheDir, "scan_photos").apply { mkdirs() }
            val file = File(dir, "scan_${UUID.randomUUID()}.jpg")
            return FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
        }

        suspend fun decodeScaledBitmap(
            context: Context,
            uri: Uri,
            maxEdgePx: Int = MAX_IMAGE_EDGE_PX
        ): Bitmap? =
            withContext(Dispatchers.IO) {
                try {
                    val localFile = AttachmentStorageHelper.resolveLocalFile(uri)
                    val encryptedBytes: ByteArray? = if (
                        localFile != null &&
                        localFile.exists() &&
                        localFile.length() > 0L &&
                        (AttachmentStorageHelper.isInsideAttachmentsDir(context, localFile) ||
                            VaultCrypto.isEncryptedFile(localFile))
                    ) {
                        VaultCrypto.readDecryptedBytes(localFile)
                    } else {
                        null
                    }

                    val openStream: () -> InputStream? = {
                        if (encryptedBytes != null) {
                            ByteArrayInputStream(encryptedBytes)
                        } else {
                            AttachmentStorageHelper.openSourceStream(context, uri)
                        }
                    }

                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    openStream()?.use {
                        BitmapFactory.decodeStream(it, null, bounds)
                    }
                    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

                    var sampleSize = 1
                    val longest = maxOf(bounds.outWidth, bounds.outHeight)
                    while (longest / sampleSize > maxEdgePx * 2) {
                        sampleSize *= 2
                    }

                    val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                    val raw = openStream()?.use {
                        BitmapFactory.decodeStream(it, null, decodeOpts)
                    } ?: return@withContext null

                    val rotation = try {
                        openStream()?.use { stream ->
                            val exif = ExifInterface(stream)
                            when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                                else -> 0f
                            }
                        } ?: 0f
                    } catch (_: Exception) {
                        0f
                    }

                    val scale = minOf(
                        1f,
                        maxEdgePx.toFloat() / maxOf(raw.width, raw.height).toFloat()
                    )
                    if (rotation == 0f && scale >= 0.99f) {
                        raw
                    } else {
                        val matrix = Matrix().apply {
                            if (scale < 0.99f) postScale(scale, scale)
                            if (rotation != 0f) postRotate(rotation)
                        }
                        val transformed = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
                        if (transformed !== raw) raw.recycle()
                        transformed
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to decode bitmap from URI: ${e.javaClass.simpleName}")
                    null
                }
            }
    }
}
