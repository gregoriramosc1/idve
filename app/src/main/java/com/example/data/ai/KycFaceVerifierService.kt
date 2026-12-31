package com.example.data.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import com.example.util.AttachmentStorageHelper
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

private const val TAG = "KycFaceVerifier"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val MAX_FACE_IMAGE_EDGE_PX = 1024

private val KYC_TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val KYC_NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val KYC_TRANSIENT_PHRASES = listOf(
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

data class FaceMatchResult(
    val matched: Boolean,
    val confidenceScore: Int,
    val cedulaFaceVisible: Boolean,
    val selfieFaceVisible: Boolean,
    val livenessOk: Boolean,
    val summary: String,
    val failureReason: String,
)

class KycFaceVerifierService {

    private val faceMatchSchema = Schema.obj(
        properties = mapOf(
            "facesMatch" to Schema.boolean(
                description = "True only if the face in the live selfie clearly belongs to the same person as the portrait photo printed on the Venezuelan Cédula de Identidad."
            ),
            "confidenceScore" to Schema.integer(
                description = "Match confidence percentage from 0 to 100. Use >= 75 only when key facial features (eyes, nose, jawline, ears, brows, proportions) clearly match accounting for normal aging and lighting."
            ),
            "cedulaFaceVisible" to Schema.boolean(
                description = "True if the first image contains a clearly visible, unobstructed human portrait on a Cédula / ID document."
            ),
            "selfieFaceVisible" to Schema.boolean(
                description = "True if the second image contains one clearly visible, unobstructed human face."
            ),
            "livenessOk" to Schema.boolean(
                description = "True if the second image appears to be a genuine live selfie of a real person (not a photo of another screen, printed photo, avatar, or drawing)."
            ),
            "summary" to Schema.string(
                description = "Concise one-sentence explanation written in Spanish (or matching requested language) describing the verification result. Never mention AI, models, or cloud."
            ),
            "failureReason" to Schema.string(
                description = "If not verified, short actionable reason for the user (e.g. poor lighting, sunglasses, face cut off, different person, blurry ID photo). Empty string if matched."
            ),
        ),
        optionalProperties = listOf("failureReason")
    )

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = faceMatchSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL)
        )
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || KYC_NON_TRANSIENT_HTTP_REGEX.containsMatchIn(message)) {
                return false
            }
            return KYC_TRANSIENT_HTTP_REGEX.containsMatchIn(message) ||
                KYC_TRANSIENT_PHRASES.any { it in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary KYC model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(TAG, "Primary KYC model transient failure; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun verifyFaceMatch(
        cedulaBitmap: Bitmap,
        selfieBitmap: Bitmap,
        isSpanish: Boolean = true,
    ): Result<FaceMatchResult> {
        return try {
            val languageDirective = if (isSpanish) "español" else "inglés"
            val promptContent = content {
                text(
                    "Realizas una comparación visual asistida de coincidencia facial (NO es una validación oficial de SAIME ni de ningún organismo estatal) entre DOS imágenes:\n" +
                        "- Imagen 1: Documento de identidad (Cédula) guardado previamente por el usuario.\n" +
                        "- Imagen 2: Selfie actual tomada por el usuario.\n\n" +
                        "REGLAS OBLIGATORIAS:\n" +
                        "1. Comprueba primero que en la Imagen 1 sea visible un retrato facial claro de un documento de identidad (cedulaFaceVisible).\n" +
                        "2. Comprueba que en la Imagen 2 aparezca exactamente un rostro humano claro, sin gafas oscuras ni obstrucciones (selfieFaceVisible).\n" +
                        "3. Verifica que la Imagen 2 parezca una foto real de una persona (no una foto tomada a otra pantalla, impresora, póster o caricatura) (livenessOk).\n" +
                        "4. Compara la estructura facial (ojos, cejas, nariz, labios, forma de mandíbula y orejas, proporción facial), tolerando diferencias normales de iluminación, ángulo leve, peinado, vello facial o edad.\n" +
                        "5. Devuelve facesMatch = true y confidenceScore >= 70 ÚNICAMENTE si estás convencido de que ambas imágenes corresponden a la misma persona.\n" +
                        "6. Si no coinciden o falta claridad, pon facesMatch = false y explica brevemente por qué en failureReason.\n" +
                        "7. Redacta summary y failureReason en $languageDirective, de forma clara, breve y respetuosa, aclarando que es una verificación visual asistida."
                )
                image(cedulaBitmap)
                image(selfieBitmap)
            }

            val jsonString = runWithFallback { model ->
                val buffer = StringBuilder()
                model.generateContentStream(promptContent).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) buffer.append(delta)
                }
                buffer.toString()
            }

            if (jsonString.isBlank()) {
                return Result.failure(
                    IllegalStateException(
                        if (isSpanish) {
                            "No se recibió respuesta durante la verificación facial. Intenta nuevamente."
                        } else {
                            "No response was received during facial verification. Please try again."
                        }
                    )
                )
            }

            val json = JSONObject(jsonString)
            val result = evaluateFaceMatchDecision(
                facesMatch = json.optBoolean("facesMatch", false),
                confidenceScore = json.optInt("confidenceScore", 0),
                cedulaFaceVisible = json.optBoolean("cedulaFaceVisible", false),
                selfieFaceVisible = json.optBoolean("selfieFaceVisible", false),
                livenessOk = json.optBoolean("livenessOk", false),
                summary = json.optString("summary").trim(),
                failureReason = json.optString("failureReason").trim(),
            )
            Result.success(result)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "KYC face match timed out", e)
            Result.failure(
                Exception(
                    if (isSpanish) {
                        "Tiempo agotado al verificar tu rostro. Revisa tu conexión e intenta de nuevo."
                    } else {
                        "Facial verification timed out. Check your connection and try again."
                    }
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "KYC face match failed", e)
            Result.failure(com.example.util.mapAiFailure(e, isSpanish = isSpanish))
        }
    }

    companion object {
        const val MIN_PASS_CONFIDENCE = 70

        /**
         * Pure decision gate ensuring all identity checks pass simultaneously.
         */
        fun evaluateFaceMatchDecision(
            facesMatch: Boolean,
            confidenceScore: Int,
            cedulaFaceVisible: Boolean,
            selfieFaceVisible: Boolean,
            livenessOk: Boolean,
            summary: String,
            failureReason: String,
        ): FaceMatchResult {
            val safeConfidence = confidenceScore.coerceIn(0, 100)
            val passed = facesMatch &&
                cedulaFaceVisible &&
                selfieFaceVisible &&
                livenessOk &&
                safeConfidence >= MIN_PASS_CONFIDENCE

            return FaceMatchResult(
                matched = passed,
                confidenceScore = safeConfidence,
                cedulaFaceVisible = cedulaFaceVisible,
                selfieFaceVisible = selfieFaceVisible,
                livenessOk = livenessOk,
                summary = summary,
                failureReason = if (passed) "" else failureReason,
            )
        }

        /**
         * Loads a scaled Bitmap from a saved document attachment URI (supports both images and PDF page 0).
         */
        suspend fun loadDocumentBitmap(
            context: Context,
            attachmentUri: String?,
            mimeType: String? = null,
            maxEdgePx: Int = MAX_FACE_IMAGE_EDGE_PX,
        ): Bitmap? = withContext(Dispatchers.IO) {
            val trimmed = attachmentUri?.trim().orEmpty()
            if (trimmed.isBlank()) return@withContext null
            val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return@withContext null

            val isPdf = AttachmentStorageHelper.detectIsPdf(context, uri, null, mimeType)
            if (isPdf) {
                renderPdfFirstPage(context, uri, maxOf(maxEdgePx, 1400))
            } else {
                DocumentScannerService.decodeScaledBitmap(context, uri, maxEdgePx)
            }
        }

        private fun renderPdfFirstPage(
            context: Context,
            uri: Uri,
            maxEdgePx: Int,
        ): Bitmap? {
            var pfd: ParcelFileDescriptor? = null
            var tempCopy: File? = null
            return try {
                val pair = AttachmentStorageHelper.openDecryptedPdfFd(context, uri) ?: return null
                pfd = pair.first
                tempCopy = pair.second
                PdfRenderer(pfd).use { renderer ->
                    if (renderer.pageCount <= 0) return null
                    renderer.openPage(0).use { page ->
                        val longest = maxOf(page.width, page.height).coerceAtLeast(1)
                        val scale = (maxEdgePx.toFloat() / longest.toFloat()).coerceIn(0.5f, 2.5f)
                        val targetW = (page.width * scale).toInt().coerceAtLeast(1)
                        val targetH = (page.height * scale).toInt().coerceAtLeast(1)
                        val bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bitmap
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to render PDF Cédula page for KYC: ${e.javaClass.simpleName}")
                null
            } finally {
                runCatching { pfd?.close() }
                tempCopy?.let { runCatching { it.delete() } }
            }
        }

        /**
         * Safely deletes a temporary selfie file strictly confined inside cacheDir.
         */
        fun deleteTemporaryCapture(context: Context, uri: Uri?) {
            if (uri == null) return
            com.example.util.VaultCrypto.deleteTempScanUri(context, uri)
            runCatching {
                val cacheCanonical = context.cacheDir.canonicalPath + File.separator
                val direct = AttachmentStorageHelper.resolveLocalFile(uri)
                if (direct != null && direct.canonicalPath.startsWith(cacheCanonical) && direct.exists()) {
                    direct.delete()
                }
            }
        }
    }
}
