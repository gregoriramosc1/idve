package com.example.data.legal

import android.content.Context
import com.example.data.model.AppLanguage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class LegalPolicyType {
    TERMS,
    PRIVACY,
    DATA_PROTECTION
}

data class LegalSection(
    val heading: String,
    val body: String
)

data class LegalPolicyDocument(
    val type: LegalPolicyType,
    val title: String,
    val shortTitle: String,
    val subtitle: String,
    val effectiveDate: String,
    val version: String,
    val sections: List<LegalSection>
)

object LegalPolicies {
    const val CURRENT_VERSION = "2026.1"

    fun getDocument(type: LegalPolicyType, language: AppLanguage): LegalPolicyDocument {
        return when (language) {
            AppLanguage.ES -> spanishDocument(type)
            AppLanguage.EN -> englishDocument(type)
        }
    }

    fun all(language: AppLanguage): List<LegalPolicyDocument> =
        LegalPolicyType.entries.map { getDocument(it, language) }

    private fun spanishDocument(type: LegalPolicyType): LegalPolicyDocument = when (type) {
        LegalPolicyType.TERMS -> LegalPolicyDocument(
            type = type,
            title = "Términos y Condiciones de Uso",
            shortTitle = "Términos y Condiciones",
            subtitle = "Condiciones para el uso de la billetera digital iDve — Identidad Digital Venezolana.",
            effectiveDate = "2026-01-01",
            version = CURRENT_VERSION,
            sections = listOf(
                LegalSection(
                    heading = "1. Objeto del servicio",
                    body = "iDve (Identidad Digital Venezolana) es una aplicación personal para organizar copias digitales de documentos de identidad, registros fiscales, licencias y datos de pago rápido (Pago Móvil y transferencias) en Venezuela. iDve no sustituye los documentos físicos ni actúa como ente emisor oficial (SAIME, SENIAT, INTT, SAREN, SACS)."
                ),
                LegalSection(
                    heading = "2. Registro y seguridad de la cuenta",
                    body = "Puedes acceder mediante tu cuenta de Google o mediante registro manual con correo electrónico y contraseña. Eres responsable de mantener la confidencialidad de tus credenciales, activar el bloqueo biométrico o PIN de respaldo y notificar cualquier uso no autorizado."
                ),
                LegalSection(
                    heading = "3. Exactitud de la información",
                    body = "La función de escaneo automático con fotografía utiliza reconocimiento asistido para facilitar el llenado de campos. Es tu responsabilidad revisar y verificar cada número, nombre y fecha (emisión, última actualización o vencimiento) antes de guardar o presentar un documento."
                ),
                LegalSection(
                    heading = "4. Uso permitido y Modo Autoridad",
                    body = "El Modo Autoridad permite mostrar únicamente un documento seleccionado manteniendo bloqueado el resto de la billetera. Te comprometes a utilizar la aplicación conforme a la ley vigente y a no cargar documentos falsificados, alterados o pertenecientes a terceros sin autorización."
                ),
                LegalSection(
                    heading = "5. Pagos y tasa de referencia BCV",
                    body = "La calculadora BCV muestra tasas oficiales o manuales con fines informativos para facilitar el cálculo de montos y la preparación de datos de Pago Móvil. iDve no procesa ni custodia dinero, ni realiza débitos bancarios directos."
                ),
                LegalSection(
                    heading = "6. Actualizaciones y vigencia",
                    body = "Podemos actualizar estos términos para reflejar mejoras técnicas o requisitos legales. El uso continuo de iDve tras la publicación de una nueva versión implica la aceptación de las condiciones actualizadas."
                )
            )
        )

        LegalPolicyType.PRIVACY -> LegalPolicyDocument(
            type = type,
            title = "Política de Privacidad",
            shortTitle = "Política de Privacidad",
            subtitle = "Cómo recopilamos, usamos y resguardamos tu información dentro de iDve.",
            effectiveDate = "2026-01-01",
            version = CURRENT_VERSION,
            sections = listOf(
                LegalSection(
                    heading = "1. Información que recopilamos",
                    body = "Recopilamos únicamente los datos necesarios para brindarte el servicio: tu nombre, correo electrónico, foto de perfil pública si inicias sesión con Google, preferencias de la app (tema, idioma, bloqueo) y los documentos o métodos de pago que decidas registrar voluntariamente."
                ),
                LegalSection(
                    heading = "2. Contraseñas y autenticación",
                    body = "iDve nunca almacena tu contraseña en texto plano en tu dispositivo. La autenticación se gestiona mediante proveedores seguros (Firebase Authentication / Google Identity) únicamente para identificar tu cuenta, y tu PIN local se protege mediante hash SHA-256 con sal aleatoria."
                ),
                LegalSection(
                    heading = "3. Uso de cámara, galería y archivos",
                    body = "Solo accedemos a las fotografías o archivos PDF que tú seleccionas explícitamente mediante la cámara o el selector seguro del sistema. No escaneamos tu galería en segundo plano ni solicitamos permisos amplios de almacenamiento."
                ),
                LegalSection(
                    heading = "4. Procesamiento de escaneo inteligente",
                    body = "Cuando utilizas la opción de autocompletar con foto, la imagen recortada se analiza temporalmente para extraer campos de texto (número, titular, emisor y fechas). No utilizamos tus documentos para publicidad ni los vendemos a terceros."
                ),
                LegalSection(
                    heading = "5. Compartir información",
                    body = "Tus documentos y métodos de pago son estrictamente privados y solo se comparten cuando tú pulsas explícitamente el botón de compartir hacia la aplicación que elijas (WhatsApp, Telegram, correo, etc.)."
                ),
                LegalSection(
                    heading = "6. Retención y eliminación",
                    body = "Puedes eliminar en cualquier momento documentos, métodos de pago, historial, guías o copias adjuntas desde la aplicación. Al no sincronizarse fuera del teléfono, toda tu información depende de la memoria del dispositivo y se elimina por completo si desinstalas la app."
                )
            )
        )

        LegalPolicyType.DATA_PROTECTION -> LegalPolicyDocument(
            type = type,
            title = "Política de Protección de Datos",
            shortTitle = "Protección de Datos",
            subtitle = "Medidas técnicas y derechos del titular sobre sus datos personales.",
            effectiveDate = "2026-01-01",
            version = CURRENT_VERSION,
            sections = listOf(
                LegalSection(
                    heading = "1. Almacenamiento local y aislamiento por cuenta",
                    body = "Todos tus documentos, archivos adjuntos, métodos de pago, historial y guías se guardan exclusivamente de forma local en el almacenamiento privado de tu teléfono, sin sincronización externa. Cada registro queda aislado bajo el identificador de la cuenta con la que iniciaste sesión."
                ),
                LegalSection(
                    heading = "2. Protección y controles locales",
                    body = "Las comunicaciones de inicio de sesión y verificación de tasas BCV viajan cifradas (HTTPS/TLS). Además, iDve incluye bloqueo automático con huella o credencial del dispositivo al salir y volver a la app, bloqueo individual por documento y protección contra capturas en Modo Autoridad."
                ),
                LegalSection(
                    heading = "3. Principio de minimización",
                    body = "Solicitamos exclusivamente la información indispensable para el funcionamiento de tu billetera digital. Los archivos PDF, imágenes adjuntas y registros permanecen únicamente en el espacio privado de la aplicación en tu dispositivo y se borran al desinstalarla."
                ),
                LegalSection(
                    heading = "4. Derechos de acceso, rectificación y supresión",
                    body = "Como titular de tus datos, tienes derecho a consultar, corregir, actualizar o eliminar toda tu información personal en cualquier momento directamente desde las pantallas de Documentos, Pagos y Configuración."
                ),
                LegalSection(
                    heading = "5. Recuperación de cuenta y consentimiento",
                    body = "Registramos tu aceptación de estas políticas junto con la versión y fecha correspondiente. Puedes revocar el acceso en cualquier momento cerrando sesión o eliminando tus registros, y recuperar el acceso a tu cuenta mediante correo de restablecimiento."
                ),
                LegalSection(
                    heading = "6. Contacto de soporte",
                    body = "Si tienes consultas sobre el tratamiento de tus datos personales, solicitudes de privacidad o seguridad de tu cuenta en iDve, puedes gestionarlo desde el apartado de Configuración o contactar al responsable de privacidad de la plataforma."
                )
            )
        )
    }

    private fun englishDocument(type: LegalPolicyType): LegalPolicyDocument = when (type) {
        LegalPolicyType.TERMS -> LegalPolicyDocument(
            type = type,
            title = "Terms and Conditions of Use",
            shortTitle = "Terms & Conditions",
            subtitle = "Rules governing the use of the iDve — Identidad Digital Venezolana digital wallet.",
            effectiveDate = "2026-01-01",
            version = CURRENT_VERSION,
            sections = listOf(
                LegalSection(
                    heading = "1. Purpose of the service",
                    body = "iDve is a personal digital wallet designed to organize digital copies of identity documents, tax records, licenses, and quick payment details (Pago Móvil and bank transfers). iDve does not replace physical documents or act as an official issuing authority."
                ),
                LegalSection(
                    heading = "2. Registration and account security",
                    body = "You may access iDve with your Google account or via manual email and password registration. You are responsible for keeping your credentials confidential, enabling biometric or PIN lock, and reporting unauthorized access."
                ),
                LegalSection(
                    heading = "3. Accuracy of scanned information",
                    body = "Photo auto-fill helps pre-populate document fields. You are responsible for reviewing and confirming every number, name, and date (issue, last updated, or expiry) before saving or presenting a document."
                ),
                LegalSection(
                    heading = "4. Permitted use & Authority Mode",
                    body = "Authority Mode lets you display a single selected document while keeping the rest of your wallet locked. You agree to use the app lawfully and not to upload falsified or unauthorized documents."
                ),
                LegalSection(
                    heading = "5. Payments & BCV reference rate",
                    body = "The BCV calculator shows reference or manual exchange rates to help estimate amounts and prepare Pago Móvil details. iDve does not hold funds or execute direct bank transfers."
                ),
                LegalSection(
                    heading = "6. Updates",
                    body = "We may update these terms as the app evolves or legal obligations change. Continued use after an update indicates acceptance of the revised terms."
                )
            )
        )

        LegalPolicyType.PRIVACY -> LegalPolicyDocument(
            type = type,
            title = "Privacy Policy",
            shortTitle = "Privacy Policy",
            subtitle = "How we collect, use, and protect your information inside iDve.",
            effectiveDate = "2026-01-01",
            version = CURRENT_VERSION,
            sections = listOf(
                LegalSection(
                    heading = "1. Information we collect",
                    body = "We collect only what is needed to deliver the service: your name, email, Google profile photo when signing in with Google, app preferences, and the documents or payment methods you voluntarily store."
                ),
                LegalSection(
                    heading = "2. Passwords and authentication",
                    body = "iDve never stores plaintext passwords on your device. Authentication is handled by Firebase Authentication / Google Identity strictly to identify your account, and any local backup PIN is stored as a salted SHA-256 hash."
                ),
                LegalSection(
                    heading = "3. Camera, gallery, and files",
                    body = "We only access photos or PDFs you explicitly select via the camera or system file picker. We do not scan your gallery in the background or request broad storage permissions."
                ),
                LegalSection(
                    heading = "4. Smart scan processing",
                    body = "When you use photo auto-fill, the cropped image is analyzed solely to extract visible text fields. Your documents are never used for ads or sold to third parties."
                ),
                LegalSection(
                    heading = "5. Sharing",
                    body = "Your documents and payment methods remain private unless you explicitly tap Share and choose a destination app."
                ),
                LegalSection(
                    heading = "6. Retention and deletion",
                    body = "You can delete any document, payment method, history record, tracking guide, or local attachment inside the app at any time. Because records are not synced outside your phone, all data depends on device storage and is completely removed if you uninstall the app."
                )
            )
        )

        LegalPolicyType.DATA_PROTECTION -> LegalPolicyDocument(
            type = type,
            title = "Data Protection Policy",
            shortTitle = "Data Protection",
            subtitle = "Technical safeguards and data subject rights for your personal records.",
            effectiveDate = "2026-01-01",
            version = CURRENT_VERSION,
            sections = listOf(
                LegalSection(
                    heading = "1. Local storage & per-account isolation",
                    body = "All documents, attachments, payment methods, history logs, and tracking guides are stored exclusively on your device inside the app's private storage, with no external sync. Every record is isolated under the signed-in account identifier."
                ),
                LegalSection(
                    heading = "2. Encryption and local protection",
                    body = "Sign-in requests and BCV rate checks use HTTPS/TLS encryption. iDve also provides automatic biometric/device-credential lock when returning to the app, individual document locks, and screenshot blocking in Authority Mode."
                ),
                LegalSection(
                    heading = "3. Data minimization",
                    body = "We only request information strictly necessary for wallet functionality. Attached PDFs, images, and records remain solely inside the app's private storage directory on your device and are deleted when the app is uninstalled."
                ),
                LegalSection(
                    heading = "4. Your rights",
                    body = "You may access, correct, update, or delete your personal information directly from Documents, Payments, and Settings at any time."
                ),
                LegalSection(
                    heading = "5. Consent & account recovery",
                    body = "We record your acceptance version and date for these policies. You may sign out at any time or recover access via password reset email."
                ),
                LegalSection(
                    heading = "6. Privacy inquiries",
                    body = "For questions about personal data handling or account security, review the Settings section or contact the platform privacy administrator."
                )
            )
        )
    }
}

object LegalConsentStore {
    private const val PREFS_NAME = "idve_legal_prefs"
    private const val KEY_ACCEPTED_GLOBAL = "policies_accepted_global"
    private const val KEY_VERSION_GLOBAL = "policies_version_global"
    private const val KEY_TIMESTAMP_GLOBAL = "policies_timestamp_global"

    fun hasAcceptedCurrentVersion(context: Context, userId: String? = null): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!userId.isNullOrBlank()) {
            val userVersion = prefs.getString("policies_version_$userId", null)
            val userAccepted = prefs.getBoolean("policies_accepted_$userId", false)
            if (userAccepted && userVersion == LegalPolicies.CURRENT_VERSION) return true
        }
        val globalVersion = prefs.getString(KEY_VERSION_GLOBAL, null)
        return prefs.getBoolean(KEY_ACCEPTED_GLOBAL, false) && globalVersion == LegalPolicies.CURRENT_VERSION
    }

    fun recordAcceptance(context: Context, userId: String? = null) {
        val now = System.currentTimeMillis()
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().apply {
            putBoolean(KEY_ACCEPTED_GLOBAL, true)
            putString(KEY_VERSION_GLOBAL, LegalPolicies.CURRENT_VERSION)
            putLong(KEY_TIMESTAMP_GLOBAL, now)
            if (!userId.isNullOrBlank()) {
                putBoolean("policies_accepted_$userId", true)
                putString("policies_version_$userId", LegalPolicies.CURRENT_VERSION)
                putLong("policies_timestamp_$userId", now)
            }
        }.apply()
    }

    fun formattedAcceptedDate(context: Context, userId: String? = null, language: AppLanguage): String? {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val ts = if (!userId.isNullOrBlank()) {
            prefs.getLong("policies_timestamp_$userId", 0L).takeIf { it > 0L }
                ?: prefs.getLong(KEY_TIMESTAMP_GLOBAL, 0L)
        } else {
            prefs.getLong(KEY_TIMESTAMP_GLOBAL, 0L)
        }
        if (ts <= 0L) return null
        val locale = if (language == AppLanguage.ES) Locale("es", "VE") else Locale.US
        return SimpleDateFormat("dd/MM/yyyy", locale).format(Date(ts))
    }
}
