package com.example.util

import android.content.Context
import android.net.Uri
import com.example.data.model.ParcelCarrier
import com.example.data.model.sanitizeHttpsUrl
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder
import kotlin.coroutines.resume

import com.example.data.ai.ScannedShipmentResult

data class ParsedParcelQr(
    val rawValue: String,
    val detectedCarrier: ParcelCarrier? = null,
    val carrierNameHint: String = "",
    val trackingNumber: String = "",
    val trackingUrl: String = "",
    val descriptionHint: String = "",
    val originHint: String = "",
    val destinationHint: String = "",
    val notesHint: String = "",
    val usedAiScan: Boolean = false
) {
    val hasStructuredData: Boolean
        get() = trackingNumber.isNotBlank() ||
            trackingUrl.isNotBlank() ||
            originHint.isNotBlank() ||
            destinationHint.isNotBlank()
}

/**
 * Parses QR / barcode payloads commonly found on Venezuelan parcel labels
 * (MRW, Zoom, Tealca, Domesa, Liberty Express). Enforces HTTPS-only tracking URLs.
 */
object ParcelQrParser {

    private val TRACKING_QUERY_KEYS = listOf(
        "guia", "nro_guia", "numero_guia", "tracking", "tracking_number",
        "nro", "numero", "num", "code", "codigo", "id", "n", "q", "r", "ref", "wr", "guide"
    )

    private val KEY_VALUE_TRACKING_REGEX = Regex(
        """(?i)(?:gu[ií]a|tracking|nro|n[uú]mero|c[oó]digo|ref)\s*[:=#\-]\s*([A-Z0-9][A-Z0-9\-_]{3,39})"""
    )

    private val STANDALONE_CODE_REGEX = Regex("""[A-Z0-9][A-Z0-9\-]{4,35}""")

    private val CONTROL_CHARS_REGEX = Regex("""[\u0000-\u001F\u007F]""")

    fun parse(rawInput: String): ParsedParcelQr {
        val cleaned = rawInput.replace(CONTROL_CHARS_REGEX, " ").trim().take(1024)
        if (cleaned.isEmpty()) return ParsedParcelQr(rawValue = "")

        // 1. JSON payload check
        if (cleaned.startsWith("{") && cleaned.endsWith("}")) {
            parseJson(cleaned)?.let { return it }
        }

        // 2. URL payload check (http/https)
        if (cleaned.startsWith("https://", ignoreCase = true) ||
            cleaned.startsWith("http://", ignoreCase = true)
        ) {
            return parseUrl(cleaned)
        }

        // 3. Key-value or plain text / raw tracking code
        val detectedCarrier = detectCarrierFromText(cleaned)
        val fromKeyValue = KEY_VALUE_TRACKING_REGEX.find(cleaned)?.groupValues?.getOrNull(1)
        val tracking = when {
            !fromKeyValue.isNullOrBlank() -> sanitizeTrackingNumber(fromKeyValue)
            else -> extractBestTrackingToken(cleaned)
        }
        val notes = if (tracking.isNotBlank() && cleaned.length > tracking.length + 12) {
            cleaned.take(240)
        } else {
            ""
        }

        return ParsedParcelQr(
            rawValue = cleaned,
            detectedCarrier = detectedCarrier,
            trackingNumber = tracking,
            trackingUrl = detectedCarrier?.defaultTrackingUrl.orEmpty(),
            notesHint = notes
        )
    }

    private fun parseJson(jsonText: String): ParsedParcelQr? {
        return runCatching {
            val obj = JSONObject(jsonText)
            val carrierRaw = listOf("carrier", "empresa", "courier", "compania")
                .firstNotNullOfOrNull { key -> obj.optString(key).takeIf { it.isNotBlank() } }
                .orEmpty()
            val trackingRaw = listOf("trackingNumber", "tracking", "guia", "numero", "codigo", "code", "id")
                .firstNotNullOfOrNull { key -> obj.optString(key).takeIf { it.isNotBlank() } }
                .orEmpty()
            val urlRaw = listOf("trackingUrl", "url", "link", "rastreo")
                .firstNotNullOfOrNull { key -> obj.optString(key).takeIf { it.isNotBlank() } }
                .orEmpty()
            val descRaw = listOf("description", "descripcion", "contenido", "item")
                .firstNotNullOfOrNull { key -> obj.optString(key).takeIf { it.isNotBlank() } }
                .orEmpty()
            val originRaw = listOf("origin", "origen", "from", "ciudadOrigen")
                .firstNotNullOfOrNull { key -> obj.optString(key).takeIf { it.isNotBlank() } }
                .orEmpty()
            val destRaw = listOf("destination", "destino", "to", "agencia", "ciudadDestino")
                .firstNotNullOfOrNull { key -> obj.optString(key).takeIf { it.isNotBlank() } }
                .orEmpty()

            val safeUrl = sanitizeHttpsUrl(urlRaw)
            val carrier = detectCarrierFromText("$carrierRaw $urlRaw")
            ParsedParcelQr(
                rawValue = jsonText,
                detectedCarrier = carrier,
                carrierNameHint = carrier?.displayName ?: carrierRaw.trim().take(60),
                trackingNumber = sanitizeTrackingNumber(trackingRaw),
                trackingUrl = safeUrl.ifBlank { carrier?.defaultTrackingUrl.orEmpty() },
                descriptionHint = descRaw.trim().take(120),
                originHint = originRaw.trim().take(100),
                destinationHint = destRaw.trim().take(100)
            )
        }.getOrNull()
    }

    private fun parseUrl(rawUrl: String): ParsedParcelQr {
        val safeUrl = sanitizeHttpsUrl(rawUrl)
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull()
        val host = uri?.host.orEmpty().lowercase()
        val carrier = detectCarrierFromText(host) ?: detectCarrierFromText(rawUrl)

        val queryMap = parseQueryParams(uri?.rawQuery.orEmpty())
        val queryTracking = TRACKING_QUERY_KEYS.firstNotNullOfOrNull { key ->
            queryMap[key]?.takeIf { it.any(Char::isDigit) && it.length >= 4 }
        }

        val pathTracking = uri?.path
            ?.split('/')
            ?.asReversed()
            ?.firstOrNull { segment ->
                val clean = segment.trim()
                clean.length in 5..36 && clean.any(Char::isDigit) &&
                    clean.all { it.isLetterOrDigit() || it == '-' || it == '_' }
            }

        val tracking = sanitizeTrackingNumber(queryTracking ?: pathTracking.orEmpty())
        val resolvedUrl = safeUrl.ifBlank { carrier?.defaultTrackingUrl.orEmpty() }

        return ParsedParcelQr(
            rawValue = rawUrl,
            detectedCarrier = carrier,
            trackingNumber = tracking,
            trackingUrl = resolvedUrl
        )
    }

    private fun parseQueryParams(rawQuery: String): Map<String, String> {
        if (rawQuery.isBlank()) return emptyMap()
        return buildMap {
            rawQuery.split('&').forEach { pair ->
                val idx = pair.indexOf('=')
                if (idx > 0) {
                    val key = pair.substring(0, idx).lowercase()
                    val value = runCatching {
                        URLDecoder.decode(pair.substring(idx + 1), Charsets.UTF_8.name())
                    }.getOrDefault(pair.substring(idx + 1))
                    if (value.isNotBlank()) put(key, value)
                }
            }
        }
    }

    private fun detectCarrierFromText(text: String): ParcelCarrier? {
        val norm = text.lowercase()
        return when {
            norm.contains("mrw") -> ParcelCarrier.MRW
            norm.contains("zoom") -> ParcelCarrier.ZOOM
            norm.contains("tealca") -> ParcelCarrier.TEALCA
            norm.contains("domesa") -> ParcelCarrier.DOMESA
            norm.contains("liberty") -> ParcelCarrier.LIBERTY_EXPRESS
            else -> null
        }
    }

    private fun extractBestTrackingToken(raw: String): String {
        val upper = raw.uppercase().trim()
        if (upper.length in 4..36 && upper.none(Char::isWhitespace) && upper.any(Char::isDigit)) {
            return sanitizeTrackingNumber(upper)
        }
        val candidates = STANDALONE_CODE_REGEX.findAll(upper)
            .map { it.value }
            .filter { token -> token.any(Char::isDigit) }
            .toList()
        val best = candidates.maxByOrNull { it.count(Char::isDigit) * 10 + it.length }
        return sanitizeTrackingNumber(best.orEmpty())
    }

    fun sanitizeTrackingNumber(input: String): String {
        return input.trim()
            .uppercase()
            .replace(Regex("""[^A-Z0-9\-_]"""), "")
            .take(40)
    }

    /**
     * Merges an on-device QR/barcode decode with an AI full-label scan.
     * Prefers the richer printed label details (carrier, cities, guide number, notes)
     * while falling back cleanly to QR values whenever a field is empty.
     */
    fun mergeWithAi(
        qr: ParsedParcelQr?,
        ai: ScannedShipmentResult?
    ): ParsedParcelQr? {
        if (qr == null && ai == null) return null
        if (ai == null) return qr
        if (qr == null) {
            return ParsedParcelQr(
                rawValue = ai.trackingNumber.ifBlank { "${ai.carrierName} ${ai.destination}".trim() },
                detectedCarrier = ai.carrier,
                carrierNameHint = ai.carrierName,
                trackingNumber = ai.trackingNumber,
                trackingUrl = sanitizeHttpsUrl(ai.trackingUrl).ifBlank { ai.carrier.defaultTrackingUrl },
                descriptionHint = ai.description,
                originHint = ai.origin,
                destinationHint = ai.destination,
                notesHint = ai.notes,
                usedAiScan = true
            )
        }
        val carrier = if (ai.carrier != ParcelCarrier.OTRO) ai.carrier else (qr.detectedCarrier ?: ParcelCarrier.OTRO)
        val carrierName = when {
            carrier != ParcelCarrier.OTRO -> carrier.displayName
            ai.carrierName.isNotBlank() -> ai.carrierName
            qr.carrierNameHint.isNotBlank() -> qr.carrierNameHint
            else -> carrier.displayName
        }
        val tracking = ai.trackingNumber.ifBlank { qr.trackingNumber }
        val safeUrl = sanitizeHttpsUrl(ai.trackingUrl)
            .ifBlank { sanitizeHttpsUrl(qr.trackingUrl) }
            .ifBlank { carrier.defaultTrackingUrl }
        return ParsedParcelQr(
            rawValue = qr.rawValue.ifBlank { tracking },
            detectedCarrier = carrier,
            carrierNameHint = carrierName,
            trackingNumber = tracking,
            trackingUrl = safeUrl,
            descriptionHint = ai.description.ifBlank { qr.descriptionHint },
            originHint = ai.origin.ifBlank { qr.originHint },
            destinationHint = ai.destination.ifBlank { qr.destinationHint },
            notesHint = ai.notes.ifBlank { qr.notesHint },
            usedAiScan = true
        )
    }
}

/**
 * Decodes QR codes and common shipping barcodes from a user-selected gallery image
 * using on-device ML Kit Barcode Scanning (no network or API key required).
 */
object QrImageDecoder {
    fun buildScannerOptions(): BarcodeScannerOptions {
        return BarcodeScannerOptions.Builder()
            .setBarcodeFormats(
                Barcode.FORMAT_QR_CODE,
                Barcode.FORMAT_CODE_128,
                Barcode.FORMAT_CODE_39,
                Barcode.FORMAT_DATA_MATRIX,
                Barcode.FORMAT_AZTEC,
                Barcode.FORMAT_PDF417
            )
            .build()
    }

    suspend fun decodeFromUri(context: Context, uri: Uri): Result<String> {
        val image = runCatching { InputImage.fromFilePath(context, uri) }
            .getOrElse { return Result.failure(it) }
        val scanner = BarcodeScanning.getClient(buildScannerOptions())

        return suspendCancellableCoroutine { cont ->
            scanner.process(image)
                .addOnSuccessListener { barcodes ->
                    val value = barcodes.firstNotNullOfOrNull { it.rawValue?.trim()?.takeIf(String::isNotEmpty) }
                    if (cont.isActive) {
                        if (value != null) {
                            cont.resume(Result.success(value))
                        } else {
                            cont.resume(Result.failure(NoSuchElementException("QR_NOT_FOUND")))
                        }
                    }
                }
                .addOnFailureListener { error ->
                    if (cont.isActive) cont.resume(Result.failure(error))
                }
                .addOnCompleteListener {
                    scanner.close()
                }
            cont.invokeOnCancellation {
                scanner.close()
            }
        }
    }
}

/**
 * Combined on-device QR/barcode + Firebase AI Logic full shipping label reader.
 * Always extracts both sources when available and merges them so carrier logo,
 * tracking number, origin city, destination city, description, and notes auto-fill cleanly.
 */
object ShipmentLabelAnalyzer {
    private const val LABEL_MAX_EDGE_PX = 1600

    suspend fun analyzeFromUri(
        context: Context,
        uri: Uri
    ): Result<ParsedParcelQr> {
        val qrRaw = QrImageDecoder.decodeFromUri(context, uri).getOrNull()
        val parsedQr = qrRaw?.let { ParcelQrParser.parse(it) }

        val bitmap = com.example.data.ai.DocumentScannerService.decodeScaledBitmap(
            context = context,
            uri = uri,
            maxEdgePx = LABEL_MAX_EDGE_PX
        )
        if (bitmap == null) {
            return if (parsedQr != null && parsedQr.rawValue.isNotBlank()) {
                Result.success(parsedQr)
            } else {
                Result.failure(IllegalStateException("IMAGE_DECODE_FAILED"))
            }
        }

        val aiResult = try {
            com.example.data.ai.DocumentScannerService().scanShipmentLabel(
                bitmap = bitmap,
                qrRawHint = qrRaw.orEmpty()
            )
        } finally {
            runCatching { bitmap.recycle() }
        }

        return aiResult.fold(
            onSuccess = { scanned ->
                val merged = ParcelQrParser.mergeWithAi(parsedQr, scanned)
                if (merged != null && merged.hasStructuredData) {
                    Result.success(merged)
                } else if (parsedQr != null && parsedQr.rawValue.isNotBlank()) {
                    Result.success(parsedQr)
                } else {
                    Result.failure(NoSuchElementException("LABEL_NOT_FOUND"))
                }
            },
            onFailure = { aiError ->
                // Graceful fallback: if offline/AI unavailable but QR decoded cleanly, still fill from QR
                if (parsedQr != null && parsedQr.rawValue.isNotBlank()) {
                    Result.success(parsedQr)
                } else {
                    Result.failure(aiError)
                }
            }
        )
    }
}

