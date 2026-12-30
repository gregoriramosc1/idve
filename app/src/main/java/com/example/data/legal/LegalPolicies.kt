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
    const val CURRENT_VERSION = "2026.2"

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
            effectiveDate = "2026-12-29",
            version = CURRENT_VERSION,
            sections = listOf(
                LegalSection(
                    heading = "1. Objeto del servicio e independencia institucional",
                    body = "iDve (Identidad Digital Venezolana) es una aplicación personal para organizar copias digitales de documentos de identidad, registros fiscales, licencias y datos de pago rápido (Pago Móvil y transferencias). iDve NO sustituye documentos físicos ni está afiliada, autorizada ni conectada con SAIME, SENIAT, INTT, IVSS, SAREN, SACS, BCV ni con ningún banco o entidad financiera."
                ),
                LegalSection(
                    heading = "2. Registro y seguridad de la cuenta",
                    body = "Puedes acceder mediante tu cuenta de Google o mediante registro manual con correo electrónico y contraseña a través de Firebase Authentication. Eres responsable de mantener la confidencialidad de tus credenciales, activar el bloqueo biométrico o PIN de respaldo y resguardar tu dispositivo."
                ),
                LegalSection(
                    heading = "3. Escáner de fotos y comparación facial asistida (Google Gemini)",
                    body = "El llenado manual y el escaneo de códigos QR funcionan directamente en tu teléfono. Cuando decides usar el escáner con foto (documentos, capturas de pago o etiquetas de envío) o la comparación facial de verificación (Cédula + selfie), las imágenes seleccionadas se transmiten cifradas por HTTPS al servicio Google Gemini mediante Firebase AI Logic únicamente para extraer texto visible o comparar rasgos faciales. Antes de enviar cualquier imagen te pedimos consentimiento explícito. La verificación facial es una comparación visual asistida y NO constituye validación oficial del SAIME. Revisa siempre cada número, nombre y fecha antes de guardar o presentar un documento."
                ),
                LegalSection(
                    heading = "4. Uso permitido y Modo Autoridad",
                    body = "El Modo Autoridad permite mostrar únicamente un documento seleccionado manteniendo bloqueado el resto de la billetera con biometría o PIN. Te comprometes a utilizar la aplicación conforme a la ley vigente y a no cargar documentos falsificados, alterados o pertenecientes a terceros sin autorización."
                ),
                LegalSection(
                    heading = "5. Pagos y tasa de referencia BCV",
                    body = "iDve NO se conecta con bancos, NO consulta saldos, NO custodia dinero y NO realiza débitos ni transferencias. Los botones de Pago Móvil solo copian texto o preparan un borrador SMS en tu teléfono. La calculadora muestra una tasa referencial USD/EUR obtenida de fuentes públicas de terceros (ve.dolarapi.com, rates.dolarvzla.com o dolarbeta.com) o ingresada manualmente por ti."
                ),
                LegalSection(
                    heading = "6. Actualizaciones y vigencia",
                    body = "Podemos actualizar estos términos para reflejar mejoras técnicas, de privacidad o requisitos legales. Cuando cambie la versión de las políticas te mostraremos las condiciones actualizadas."
                )
            )
        )

        LegalPolicyType.PRIVACY -> LegalPolicyDocument(
            type = type,
            title = "Política de Privacidad",
            shortTitle = "Política de Privacidad",
            subtitle = "Cómo recopilamos, usamos, enviamos y resguardamos tu información dentro de iDve.",
            effectiveDate = "2026-12-29",
            version = CURRENT_VERSION,
            sections = listOf(
                LegalSection(
                    heading = "1. Información que recopilamos",
                    body = "Recopilamos únicamente los datos necesarios para brindarte el servicio: tu nombre, correo electrónico, foto de perfil pública si inicias sesión con Google, preferencias de la app (tema, idioma, bloqueo) y los documentos, métodos de pago o guías que decidas registrar voluntariamente."
                ),
                LegalSection(
                    heading = "2. Contraseñas y autenticación",
                    body = "iDve nunca almacena tu contraseña en texto plano en tu dispositivo. La autenticación se gestiona mediante Firebase Authentication / Google Identity únicamente para identificar tu cuenta. Tu PIN de respaldo local se protege con PBKDF2-HMAC-SHA256 (120.000 iteraciones y sal aleatoria) y bloqueo temporal tras intentos fallidos."
                ),
                LegalSection(
                    heading = "3. Uso de cámara, galería y archivos",
                    body = "Solo accedemos a las fotografías o archivos PDF que tú seleccionas explícitamente mediante la cámara o el selector seguro del sistema. No escaneamos tu galería en segundo plano ni solicitamos permisos amplios de almacenamiento. Las fotos temporales de escaneo y selfie se eliminan de la memoria caché tras finalizar."
                ),
                LegalSection(
                    heading = "4. Envío explícito de imágenes a Google Gemini",
                    body = "Tus documentos guardados NO se sincronizan ni se suben a un servidor externo. Únicamente cuando pulsas escanear una foto (documento, captura bancaria o etiqueta de envío) o iniciar la comparación facial, y tras aceptar el aviso de consentimiento, esa imagen se envía cifrada por HTTPS a Google Gemini (Firebase AI Logic) para su lectura o comparación puntual. No usamos tus imágenes para publicidad ni las vendemos a terceros. Si prefieres no enviar fotos, puedes llenar todos los formularios manualmente y usar el lector QR local."
                ),
                LegalSection(
                    heading = "5. Conexiones externas y compartición",
                    body = "iDve no tiene conexión directa con bancos, SAIME, SENIAT, INTT, IVSS ni con el portal oficial del BCV. Solo realizamos peticiones HTTPS para autenticar tu sesión (Firebase Auth), recibir avisos y promociones opcionales (Firebase Messaging / FCM, controlables en Ajustes), consultar tasas referenciales públicas (ve.dolarapi.com, rates.dolarvzla.com o dolarbeta.com) y procesar las fotos que tú autorizas enviar a Google Gemini. Solo compartes documentos o datos bancarios cuando tú pulsas explícitamente el botón Compartir."
                ),
                LegalSection(
                    heading = "6. Retención y eliminación",
                    body = "Puedes eliminar en cualquier momento documentos, métodos de pago, historial, guías o copias adjuntas desde la aplicación. Al no sincronizarse tus registros fuera del teléfono, toda tu información local depende del dispositivo y se elimina por completo si desinstalas la app."
                )
            )
        )

        LegalPolicyType.DATA_PROTECTION -> LegalPolicyDocument(
            type = type,
            title = "Política de Protección de Datos",
            shortTitle = "Protección de Datos",
            subtitle = "Medidas técnicas de cifrado y derechos del titular sobre sus datos personales.",
            effectiveDate = "2026-12-29",
            version = CURRENT_VERSION,
            sections = listOf(
                LegalSection(
                    heading = "1. Almacenamiento local cifrado y aislamiento por cuenta",
                    body = "Tus registros (documentos, métodos de pago, historial y guías) se guardan en el almacenamiento privado del teléfono, aislados por identificador de cuenta y sin sincronización externa. Los archivos adjuntos (fotos y PDF), el estado de sesión local y el resultado de verificación visual se cifran en reposo con AES-256-GCM usando una clave resguardada en Android Keystore."
                ),
                LegalSection(
                    heading = "2. Cifrado en tránsito y controles locales",
                    body = "Toda comunicación de red exige cifrado HTTPS/TLS (el tráfico HTTP sin cifrar está bloqueado). Además, iDve incluye bloqueo automático con biometría o credencial del dispositivo, PIN de respaldo con PBKDF2-HMAC-SHA256 y espera progresiva ante intentos fallidos, bloqueo individual por documento, portapapeles marcado como sensible y protección contra capturas (FLAG_SECURE) en visores y Modo Autoridad."
                ),
                LegalSection(
                    heading = "3. Tratamiento de fotos enviadas a Google Gemini",
                    body = "El envío puntual de fotos al servicio Google Gemini (Firebase AI Logic) es opcional y requiere consentimiento expreso antes del primer uso. La selfie capturada para comparación visual se elimina del almacenamiento temporal al terminar el proceso y NO se almacena en el historial del dispositivo."
                ),
                LegalSection(
                    heading = "4. Derechos de acceso, rectificación y supresión",
                    body = "Como titular de tus datos, tienes derecho a consultar, corregir, actualizar o eliminar toda tu información personal en cualquier momento directamente desde Documentos, Pagos, Envíos y Configuración."
                ),
                LegalSection(
                    heading = "5. Consentimiento y límites del servicio",
                    body = "Registramos la versión y fecha de aceptación de estas políticas y tu consentimiento para el análisis de fotos. Puedes cerrar sesión en cualquier momento (lo que borra también los archivos temporales en caché). Recuerda que iDve es una herramienta personal sin conexión oficial con bancos ni entes públicos."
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
            effectiveDate = "2026-12-29",
            version = CURRENT_VERSION,
            sections = listOf(
                LegalSection(
                    heading = "1. Purpose and institutional independence",
                    body = "iDve is a personal digital wallet for organizing digital copies of identity documents, tax records, licenses, and quick payment details (Pago Móvil and bank transfers). iDve does NOT replace physical documents and is NOT affiliated with, endorsed by, or connected to SAIME, SENIAT, INTT, IVSS, SAREN, SACS, BCV, or any bank or financial institution."
                ),
                LegalSection(
                    heading = "2. Registration and account security",
                    body = "You may access iDve with your Google account or via manual email and password registration through Firebase Authentication. You are responsible for keeping your credentials confidential, enabling biometric or backup PIN lock, and securing your device."
                ),
                LegalSection(
                    heading = "3. Photo scanning & assisted face check (Google Gemini)",
                    body = "Manual entry and live QR scanning run entirely on your device. When you choose photo auto-fill (documents, payment screenshots, or shipping labels) or assisted facial comparison (Cédula + selfie), the selected images are sent over HTTPS to Google Gemini via Firebase AI Logic strictly to read visible text or compare facial traits. Explicit consent is requested before any photo is sent. Facial comparison is an assisted visual check and is NOT an official SAIME verification. Always review extracted numbers, names, and dates before saving."
                ),
                LegalSection(
                    heading = "4. Permitted use & Authority Mode",
                    body = "Authority Mode lets you display a single selected document while keeping the rest of your wallet locked with biometrics or PIN. You agree to use the app lawfully and not to upload falsified or unauthorized documents."
                ),
                LegalSection(
                    heading = "5. Payments & BCV reference rate",
                    body = "iDve does NOT connect to banks, check balances, hold funds, or execute transfers. Pago Móvil actions only copy text or prepare an SMS draft on your phone. The calculator uses public third-party reference feeds (ve.dolarapi.com, rates.dolarvzla.com, or dolarbeta.com) or a manual rate entered by you."
                ),
                LegalSection(
                    heading = "6. Updates",
                    body = "We may update these terms as features, privacy disclosures, or legal obligations evolve. Updated versions are clearly dated and shown in Settings."
                )
            )
        )

        LegalPolicyType.PRIVACY -> LegalPolicyDocument(
            type = type,
            title = "Privacy Policy",
            shortTitle = "Privacy Policy",
            subtitle = "How we collect, transmit, use, and protect your information inside iDve.",
            effectiveDate = "2026-12-29",
            version = CURRENT_VERSION,
            sections = listOf(
                LegalSection(
                    heading = "1. Information we collect",
                    body = "We collect only what is needed to deliver the service: your name, email, public Google profile photo when signing in with Google, app preferences, and the documents, payment methods, or tracking entries you voluntarily save."
                ),
                LegalSection(
                    heading = "2. Passwords and authentication",
                    body = "iDve never stores plaintext passwords on your device. Authentication is handled by Firebase Authentication / Google Identity strictly to identify your account. Your local backup PIN is protected with PBKDF2-HMAC-SHA256 (120,000 iterations with random salt) and escalating lockout after failed attempts."
                ),
                LegalSection(
                    heading = "3. Camera, gallery, and files",
                    body = "We only access photos or PDFs you explicitly select via the camera or system picker. We do not scan your gallery in the background or request broad storage permissions. Temporary scan and selfie files are deleted from cache when finished."
                ),
                LegalSection(
                    heading = "4. Explicit image transmission to Google Gemini",
                    body = "Your saved vault documents are NOT synced or uploaded to an external server. Only when you explicitly tap photo scan (document, payment screenshot, or shipping label) or assisted facial comparison, and after accepting the consent prompt, that image is transmitted over HTTPS to Google Gemini (Firebase AI Logic) strictly for extraction or visual comparison. Images are never used for ads or sold. You may decline and use manual entry or local QR scanning instead."
                ),
                LegalSection(
                    heading = "5. External connections and sharing",
                    body = "iDve does NOT connect to banks, SAIME, SENIAT, INTT, IVSS, or the official BCV portal. Network requests over HTTPS are limited to authentication (Firebase Auth), optional announcements and promotions (Firebase Messaging / FCM, controllable in Settings), public reference exchange rates (ve.dolarapi.com, rates.dolarvzla.com, or dolarbeta.com), and image scans you explicitly consent to send to Google Gemini. Records are shared externally only when you tap Share."
                ),
                LegalSection(
                    heading = "6. Retention and deletion",
                    body = "You can delete any document, payment method, history record, tracking guide, or local attachment inside the app at any time. Because records are not synced off your phone, uninstalling the app permanently removes all local data."
                )
            )
        )

        LegalPolicyType.DATA_PROTECTION -> LegalPolicyDocument(
            type = type,
            title = "Data Protection Policy",
            shortTitle = "Data Protection",
            subtitle = "Encryption safeguards and data subject rights for your personal records.",
            effectiveDate = "2026-12-29",
            version = CURRENT_VERSION,
            sections = listOf(
                LegalSection(
                    heading = "1. Encrypted local storage & per-account isolation",
                    body = "Your records (documents, payment methods, history logs, and tracking guides) live inside the app's private storage, isolated by account ID with no external sync. Attached files (photos and PDFs), local session snapshots, and assisted verification results are encrypted at rest with AES-256-GCM using a key managed by Android Keystore."
                ),
                LegalSection(
                    heading = "2. Transport encryption & local controls",
                    body = "All network traffic enforces HTTPS/TLS (cleartext HTTP is disabled). iDve also provides biometric/device-credential lock, PBKDF2-HMAC-SHA256 backup PIN with brute-force lockout, individual document locks, sensitive-flagged clipboard copies, and FLAG_SECURE screenshot protection across viewers and Authority Mode."
                ),
                LegalSection(
                    heading = "3. Handling of images sent to Google Gemini",
                    body = "Sending photos to Google Gemini (Firebase AI Logic) is optional and gated behind explicit consent prior to first use. Temporary selfie captures are deleted right after comparison and are never persisted in local history."
                ),
                LegalSection(
                    heading = "4. Your rights",
                    body = "You may access, correct, update, or delete your personal information directly from Documents, Payments, Shipments, and Settings at any time."
                ),
                LegalSection(
                    heading = "5. Consent & service boundaries",
                    body = "We record the version and date of your policy acceptance and your photo-analysis consent. Signing out clears temporary cache files. Remember that iDve is a personal organizer with no official connection to banks or public agencies."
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
