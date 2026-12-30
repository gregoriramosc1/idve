package com.example.data.legal

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.IdgitalNavy

enum class AiConsentPurpose {
    DOCUMENT_SCAN,
    PAYMENT_SCAN,
    SHIPMENT_LABEL_SCAN,
    KYC_FACE_MATCH,
}

/**
 * Tracks explicit, informed user consent before ANY photo or selfie is transmitted over HTTPS
 * to Google Gemini (via Firebase AI Logic). Declining always preserves offline/manual entry.
 */
object AiPrivacyConsentStore {
    private const val PREFS_NAME = "idve_ai_consent_prefs"

    fun hasConsented(context: Context, purpose: AiConsentPurpose): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean("consent_${purpose.name}", false)
    }

    fun recordConsent(context: Context, purpose: AiConsentPurpose) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean("consent_${purpose.name}", true)
            .putLong("consent_ts_${purpose.name}", System.currentTimeMillis())
            .apply()
    }

    fun revokeAll(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().clear().apply()
    }
}

@Composable
fun AiPhotoConsentDialog(
    purpose: AiConsentPurpose,
    isSpanish: Boolean,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
) {
    val (title, body, acceptLabel, declineLabel) = when (purpose) {
        AiConsentPurpose.DOCUMENT_SCAN -> if (isSpanish) {
            ConsentCopy(
                title = "Envío de foto a Google Gemini",
                body = "Para autocompletar los campos de tu documento, la imagen seleccionada o fotografiada se enviará de forma cifrada (HTTPS) al servicio Google Gemini mediante Firebase AI Logic únicamente para leer el texto visible.\n\n• No se envía tu galería ni otros documentos.\n• La copia guardada en tu teléfono se almacena cifrada (AES-256-GCM).\n• iDve no se conecta con SAIME, SENIAT, INTT ni IVSS.\n\nSi prefieres no enviar la foto, puedes llenar los campos manualmente.",
                accept = "Aceptar y escanear",
                decline = "Usar manual"
            )
        } else {
            ConsentCopy(
                title = "Sending photo to Google Gemini",
                body = "To auto-fill your document fields, the selected or captured image will be transmitted over HTTPS to Google Gemini (via Firebase AI Logic) strictly to extract visible text.\n\n• No other photos or documents are sent.\n• Your saved copy stays encrypted on this device (AES-256-GCM).\n• iDve does not connect to SAIME, SENIAT, INTT, or IVSS.\n\nIf you prefer not to send the photo, you can enter fields manually.",
                accept = "Accept & scan",
                decline = "Enter manually"
            )
        }

        AiConsentPurpose.PAYMENT_SCAN -> if (isSpanish) {
            ConsentCopy(
                title = "Envío de captura a Google Gemini",
                body = "Para detectar los datos bancarios de la imagen, la foto seleccionada se enviará de forma cifrada (HTTPS) a Google Gemini (Firebase AI Logic) únicamente para leer banco, teléfono, cédula/RIF o cuenta.\n\n• iDve no se conecta con ningún banco ni mueve dinero.\n• Si prefieres no enviar la imagen, puedes registrar los datos manualmente.",
                accept = "Aceptar y leer",
                decline = "Cancelar"
            )
        } else {
            ConsentCopy(
                title = "Sending screenshot to Google Gemini",
                body = "To extract bank details from this image, the selected photo will be transmitted over HTTPS to Google Gemini (Firebase AI Logic) strictly to read bank code, phone, ID, or account number.\n\n• iDve does not connect to any bank or process payments.\n• If you prefer not to send the image, enter the details manually.",
                accept = "Accept & read",
                decline = "Cancel"
            )
        }

        AiConsentPurpose.SHIPMENT_LABEL_SCAN -> if (isSpanish) {
            ConsentCopy(
                title = "Lectura de guía con Google Gemini",
                body = "El escaneo de código QR funciona directamente en tu teléfono. Si deseas analizar la foto completa de la etiqueta, la imagen se enviará por HTTPS a Google Gemini (Firebase AI Logic) únicamente para leer empresa, número de guía, origen y destino.\n\nPuedes cancelar y usar solo el escaneo QR local o escribir la guía manualmente.",
                accept = "Aceptar y analizar",
                decline = "Solo local"
            )
        } else {
            ConsentCopy(
                title = "Label reading with Google Gemini",
                body = "QR code scanning runs on-device. To read the full shipping label photo, the image will be sent over HTTPS to Google Gemini (Firebase AI Logic) strictly to extract carrier, tracking number, origin, and destination.\n\nYou can decline to stay on-device with QR or manual entry.",
                accept = "Accept & analyze",
                decline = "Stay local"
            )
        }

        AiConsentPurpose.KYC_FACE_MATCH -> if (isSpanish) {
            ConsentCopy(
                title = "Consentimiento para comparación facial",
                body = "Al continuar, la imagen de tu Cédula y tu selfie actual se enviarán cifradas por HTTPS a Google Gemini (Firebase AI Logic) únicamente para comparar visualmente si ambos rostros coinciden.\n\n• La selfie temporal se elimina de tu teléfono al terminar.\n• Esta verificación es una comparación visual asistida y NO constituye una validación oficial del SAIME ni de ningún organismo público.\n• El resultado se guarda únicamente en tu dispositivo.",
                accept = "Aceptar y continuar",
                decline = "Cancelar"
            )
        } else {
            ConsentCopy(
                title = "Consent for facial comparison",
                body = "By continuing, your Cédula image and current selfie will be sent over HTTPS to Google Gemini (Firebase AI Logic) strictly to compare whether both faces match.\n\n• The temporary selfie is deleted from your phone immediately after.\n• This check is an assisted visual comparison and is NOT an official SAIME or government verification.\n• The result is stored only on this device.",
                accept = "Accept & continue",
                decline = "Cancel"
            )
        }
    }

    AlertDialog(
        onDismissRequest = onDecline,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Rounded.PrivacyTip,
                    contentDescription = null,
                    tint = IdgitalNavy,
                    modifier = Modifier.size(24.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onAccept,
                colors = ButtonDefaults.buttonColors(
                    containerColor = IdgitalNavy,
                    contentColor = Color.White
                ),
                modifier = Modifier.testTag("ai_consent_accept_button")
            ) {
                Text(acceptLabel)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDecline,
                modifier = Modifier.testTag("ai_consent_decline_button")
            ) {
                Text(declineLabel)
            }
        }
    )
}

private data class ConsentCopy(
    val title: String,
    val body: String,
    val accept: String,
    val decline: String,
)
