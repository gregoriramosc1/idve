package com.example.util

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import android.widget.Toast
import com.example.data.model.DigitalDocument
import com.example.data.model.PaymentMethod
import com.example.data.model.PaymentMethodType
import com.example.data.model.sanitizeHttpsUrl
import java.util.Locale

enum class ShareTarget(val packageNames: List<String>) {
    WHATSAPP(listOf("com.whatsapp", "com.whatsapp.w4b")),
    TELEGRAM(listOf("org.telegram.messenger", "org.telegram.plus")),
    INSTAGRAM(listOf("com.instagram.android")),
    FACEBOOK(listOf("com.facebook.katana", "com.facebook.lite")),
    MESSENGER(listOf("com.facebook.orca", "com.facebook.mlite")),
    GENERIC(emptyList()),
}

object ShareHelper {

    fun digitsOnly(raw: String): String = raw.filter { it.isDigit() }

    fun formatPaymentMethodText(method: PaymentMethod, amountVes: Double? = null): String {
        return buildString {
            if (method.parsedType == PaymentMethodType.PAGO_MOVIL) {
                val bankCode = digitsOnly(method.bankCode)
                val taxIdDigits = digitsOnly(method.taxId)
                val phoneDigits = digitsOnly(method.phoneNumber)
                if (bankCode.isNotBlank()) appendLine(bankCode)
                if (taxIdDigits.isNotBlank()) appendLine(taxIdDigits)
                if (phoneDigits.isNotBlank()) appendLine(phoneDigits)
                if (amountVes != null && amountVes > 0.0) {
                    appendLine(String.format(Locale.US, "%.2f", amountVes))
                }
            } else {
                appendLine("🏦 *Datos de Transferencia — iDve*")
                appendLine("Banco: ${method.bankCode} - ${method.bankName}")
                if (method.accountNumber.isNotBlank()) appendLine("Cuenta: ${digitsOnly(method.accountNumber).ifBlank { method.accountNumber }}")
                appendLine("Cédula/RIF: ${method.taxId}")
                appendLine("Titular: ${method.holderName}")
                if (amountVes != null && amountVes > 0.0) {
                    appendLine("Monto: Bs. ${String.format(Locale.US, "%.2f", amountVes)}")
                }
            }
        }.trim()
    }

    fun formatPaymentQrPayload(method: PaymentMethod, amountVes: Double? = null): String {
        val base = if (method.parsedType == PaymentMethodType.PAGO_MOVIL) {
            "PAGOMOVIL|${method.bankCode}|${method.phoneNumber}|${method.taxId}|${method.holderName}"
        } else {
            "TRANSFERENCIA|${method.bankCode}|${method.accountNumber}|${method.taxId}|${method.holderName}"
        }
        return if (amountVes != null && amountVes > 0.0) {
            "$base|${String.format(Locale.US, "%.2f", amountVes)}"
        } else base
    }

    fun formatBankSmsCommand(method: PaymentMethod, amountVes: Double): String {
        val cleanPhone = method.phoneNumber.filter { it.isDigit() }
        val cleanId = method.taxId.replace("-", "").replace(" ", "").uppercase()
        val formattedAmount = String.format(Locale.US, "%.2f", amountVes).replace(".", ",")
        return "PAGAR ${method.bankCode} $cleanPhone $cleanId $formattedAmount"
    }

    fun formatDocumentVerificationText(doc: DigitalDocument): String {
        return buildString {
            appendLine("🔐 Verificación Digital — iDve (Identidad Digital Venezolana)")
            appendLine("Documento: ${doc.title}")
            appendLine("Número: ${doc.documentNumber}")
            appendLine("Titular: ${doc.holderName}")
            if (doc.isForeignCedula && doc.countryOfOrigin.isNotBlank()) {
                appendLine("País de procedencia: ${doc.countryOfOrigin}")
            }
            appendLine("Emisor: ${doc.issuer}")
            if (doc.issueDate.isNotBlank()) appendLine("Emisión: ${doc.issueDate}")
            if (doc.parsedCategory == com.example.data.model.DocumentCategory.RIF ||
                doc.parsedCategory == com.example.data.model.DocumentCategory.IVSS
            ) {
                if (doc.effectiveUpdateDate.isNotBlank()) appendLine("Última actualización: ${doc.effectiveUpdateDate}")
            } else if (doc.expiryDate.isNotBlank()) {
                appendLine("Vencimiento: ${doc.expiryDate}")
            }
            val safeUrl = sanitizeHttpsUrl(doc.verificationUrl)
            if (safeUrl.isNotBlank()) appendLine("Verificar: $safeUrl")
        }.trim()
    }

    fun copyToClipboard(context: Context, label: String, text: String, feedback: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = ClipData.newPlainText(label, text).apply {
            description.extras = PersistableBundle().apply {
                val sensitiveKey = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    ClipDescription.EXTRA_IS_SENSITIVE
                } else {
                    "android.content.extra.IS_SENSITIVE"
                }
                putBoolean(sensitiveKey, true)
            }
        }
        clipboard?.setPrimaryClip(clip)
        Toast.makeText(context, feedback, Toast.LENGTH_SHORT).show()
    }

    fun shareText(
        context: Context,
        text: String,
        target: ShareTarget,
        fallbackMessage: String
    ) {
        val pm = context.packageManager
        val matchedPackage = target.packageNames.firstOrNull { pkg ->
            try {
                pm.getPackageInfo(pkg, 0)
                true
            } catch (_: Exception) {
                false
            }
        }

        if (matchedPackage != null) {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
                setPackage(matchedPackage)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                AppLockGuard.suppressNextRelock()
                context.startActivity(intent)
                return
            } catch (_: Exception) {
                // Fall through to web/generic share
            }
        }

        // For WhatsApp / Telegram, try universal web deep link if app isn't detected
        if (target == ShareTarget.WHATSAPP) {
            val webIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://api.whatsapp.com/send?text=${Uri.encode(text)}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (webIntent.resolveActivity(pm) != null) {
                AppLockGuard.suppressNextRelock()
                context.startActivity(webIntent)
                return
            }
        } else if (target == ShareTarget.TELEGRAM) {
            val webIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://t.me/share/url?url=${Uri.encode("https://idve.app")}&text=${Uri.encode(text)}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (webIntent.resolveActivity(pm) != null) {
                AppLockGuard.suppressNextRelock()
                context.startActivity(webIntent)
                return
            }
        }

        if (target != ShareTarget.GENERIC) {
            Toast.makeText(context, fallbackMessage, Toast.LENGTH_SHORT).show()
        }

        val chooser = Intent.createChooser(
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            },
            "iDve"
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            AppLockGuard.suppressNextRelock()
            context.startActivity(chooser)
        } catch (_: Exception) {
            // Safe ignore
        }
    }

    fun openWhatsAppSupport(
        context: Context,
        internationalPhoneDigits: String = "584142576871",
        prefilledMessage: String,
        errorMsg: String
    ) {
        val digits = internationalPhoneDigits.filter { it.isDigit() }
        val encoded = Uri.encode(prefilledMessage)
        val waUri = Uri.parse("https://wa.me/$digits?text=$encoded")
        val pm = context.packageManager
        val waPackage = ShareTarget.WHATSAPP.packageNames.firstOrNull { pkg ->
            try {
                pm.getPackageInfo(pkg, 0)
                true
            } catch (_: Exception) {
                false
            }
        }
        val intent = Intent(Intent.ACTION_VIEW, waUri).apply {
            if (waPackage != null) setPackage(waPackage)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            AppLockGuard.suppressNextRelock()
            context.startActivity(intent)
        } catch (_: Exception) {
            openExternalUrl(context, waUri.toString(), errorMsg)
        }
    }

    fun openExternalUrl(context: Context, url: String, errorMsg: String) {
        val trimmed = url.trim()
        if (!trimmed.startsWith("https://", ignoreCase = true)) {
            Toast.makeText(context, errorMsg, Toast.LENGTH_SHORT).show()
            return
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(trimmed)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            AppLockGuard.suppressNextRelock()
            context.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(context, errorMsg, Toast.LENGTH_SHORT).show()
        }
    }

    fun openAttachment(context: Context, uriString: String, mimeType: String?, errorMsg: String) {
        try {
            val uri = Uri.parse(uriString)
            // Never expose raw file:// URIs to external apps
            if (!uri.scheme.equals("content", ignoreCase = true) ||
                uri.authority != "${context.packageName}.fileprovider"
            ) {
                Toast.makeText(context, errorMsg, Toast.LENGTH_SHORT).show()
                return
            }
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType ?: "application/octet-stream")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            AppLockGuard.suppressNextRelock()
            context.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(context, errorMsg, Toast.LENGTH_SHORT).show()
        }
    }
}
