package com.example

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.AppLanguage
import com.example.data.model.DigitalDocument
import com.example.data.model.DocumentAccent
import com.example.data.model.DocumentCategory
import com.example.data.model.ThemeMode
import com.example.ui.components.CEDULA_PREFIXES
import com.example.ui.components.DocumentCredentialCard
import com.example.ui.components.PrefixIdInput
import com.example.ui.components.RIF_PREFIXES
import com.example.ui.components.formatPrefixedId
import com.example.ui.components.parsePrefixedId
import com.example.ui.components.resolveEntityLogo
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.i18n.strings
import com.example.ui.screens.AuthScreen
import com.example.ui.theme.IdgitalTheme
import org.junit.Assert.assertEquals
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.graphics.Color
import com.example.ui.screens.InAppAttachmentViewerScreen
import com.example.ui.components.UnlockActionSheetDialog
import com.example.util.AttachmentStorageHelper
import com.example.util.DocumentImageProcessor
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import javax.crypto.KeyGenerator

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class IdgitalSmokeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun setUpVaultTestKey() {
        val kg = KeyGenerator.getInstance("AES")
        kg.init(256)
        com.example.util.VaultCrypto.setTestKeyOverride(kg.generateKey())
    }

    @After
    fun tearDownVaultTestKey() {
        com.example.util.VaultCrypto.setTestKeyOverride(null)
    }

    @Test
    fun prefixParsingAndFormatting_handlesAllRifAndCedulaPrefixes() {
        for (prefix in RIF_PREFIXES) {
            val formatted = formatPrefixedId(prefix, "20123456-7")
            assertEquals("$prefix-20123456-7", formatted)
            val parsed = parsePrefixedId(formatted, RIF_PREFIXES)
            assertEquals(prefix, parsed.first)
            assertEquals("20123456-7", parsed.second)
        }
        for (prefix in CEDULA_PREFIXES) {
            val parsed = parsePrefixedId("$prefix-18765432", CEDULA_PREFIXES)
            assertEquals(prefix, parsed.first)
            assertEquals("18765432", parsed.second)
        }
        val fallback = parsePrefixedId("12345678", CEDULA_PREFIXES)
        assertEquals("V", fallback.first)
        assertEquals("12345678", fallback.second)
    }

    @Test
    fun entityLogoResolution_mapsOfficialIssuersCorrectly() {
        val seniat = resolveEntityLogo(DocumentCategory.RIF, "SENIAT")
        assertNotNull(seniat)
        assertEquals(R.drawable.logo_seniat, seniat?.resId)
        assertEquals(R.drawable.logo_seniat_light, seniat?.lightResId)

        val saime = resolveEntityLogo(DocumentCategory.CEDULA, "SAIME")
        assertNotNull(saime)
        assertEquals(R.drawable.logo_saime, saime?.resId)
        assertEquals(R.drawable.logo_saime_light, saime?.lightResId)

        val inttLic = resolveEntityLogo(DocumentCategory.LICENCIA, "INTT")
        assertNotNull(inttLic)
        assertEquals(R.drawable.logo_intt, inttLic?.resId)
        assertEquals(R.drawable.logo_intt_light, inttLic?.lightResId)

        val inttVeh = resolveEntityLogo(DocumentCategory.VEHICULO, "INTT")
        assertNotNull(inttVeh)
        assertEquals(R.drawable.logo_intt, inttVeh?.resId)
        assertEquals(R.drawable.logo_intt_light, inttVeh?.lightResId)

        val saren = resolveEntityLogo(DocumentCategory.ACADEMICO, "SAREN")
        assertNotNull(saren)
        assertEquals(R.drawable.logo_saren, saren?.resId)
        assertEquals(R.drawable.logo_saren_light, saren?.lightResId)

        val universityDegree = resolveEntityLogo(DocumentCategory.ACADEMICO, "Universidad Central de Venezuela")
        assertNotNull(universityDegree)
        assertEquals(R.drawable.logo_saren, universityDegree?.resId)
        assertEquals(R.drawable.logo_saren_light, universityDegree?.lightResId)

        val sacs = resolveEntityLogo(DocumentCategory.GREMIAL, "SACS")
        assertNotNull(sacs)
        assertEquals(R.drawable.logo_sacs, sacs?.resId)
        assertEquals(R.drawable.logo_sacs_light, sacs?.lightResId)

        val ivss = resolveEntityLogo(DocumentCategory.IVSS, "IVSS")
        assertNotNull(ivss)
        assertEquals(R.drawable.logo_ivss, ivss?.resId)
        assertEquals(R.drawable.logo_ivss_light, ivss?.lightResId)

        val segurosSociales = resolveEntityLogo(DocumentCategory.IVSS, "Seguros Sociales")
        assertNotNull(segurosSociales)
        assertEquals(R.drawable.logo_ivss, segurosSociales?.resId)
        assertEquals(R.drawable.logo_ivss_light, segurosSociales?.lightResId)
    }

    @Test
    fun institutionFiltering_mapsOnlyMatchingDocumentCategories() {
        assertEquals(listOf(DocumentCategory.RIF), com.example.ui.screens.institutionAllowedCategories("SENIAT"))
        assertEquals(listOf(DocumentCategory.CEDULA), com.example.ui.screens.institutionAllowedCategories("SAIME"))
        assertEquals(
            listOf(DocumentCategory.VEHICULO, DocumentCategory.LICENCIA, DocumentCategory.OTRO),
            com.example.ui.screens.institutionAllowedCategories("INTT")
        )
        assertEquals(listOf(DocumentCategory.ACADEMICO), com.example.ui.screens.institutionAllowedCategories("SAREN"))
        assertEquals(listOf(DocumentCategory.IVSS), com.example.ui.screens.institutionAllowedCategories("IVSS"))
        assertEquals(listOf(DocumentCategory.GREMIAL), com.example.ui.screens.institutionAllowedCategories("SACS"))
        assertEquals("Registro de Información Fiscal", com.example.ui.screens.fixedDocumentTitle(DocumentCategory.RIF, "SENIAT"))
        assertEquals("Cédula de Identidad", com.example.ui.screens.fixedDocumentTitle(DocumentCategory.CEDULA, "SAIME"))
        assertEquals("Cuenta Individual", com.example.ui.screens.fixedDocumentTitle(DocumentCategory.IVSS, "IVSS"))
        assertEquals("Certificado de Circulación", com.example.ui.screens.fixedDocumentTitle(DocumentCategory.VEHICULO, "INTT", inttType = com.example.ui.screens.InttDocumentType.CIRCULACION))
        assertEquals("Título del Vehículo", com.example.ui.screens.fixedDocumentTitle(DocumentCategory.VEHICULO, "INTT", inttType = com.example.ui.screens.InttDocumentType.TITULO_VEHICULO))
        assertEquals(com.example.ui.screens.InttDocumentType.TITULO_VEHICULO, com.example.ui.screens.resolveInttDocumentType(DocumentCategory.VEHICULO, "Título del Vehículo"))
        assertEquals("Licencia de Conducir (1ra)", com.example.ui.screens.fixedDocumentTitle(DocumentCategory.LICENCIA, "INTT", "1ra"))
        assertEquals("Licencia de Conducir (5ta)", com.example.ui.screens.fixedDocumentTitle(DocumentCategory.LICENCIA, "INTT", "5ta"))
        assertEquals("Certificado Médico Vial", com.example.ui.screens.fixedDocumentTitle(DocumentCategory.OTRO, "INTT"))
        assertEquals("4ta", com.example.ui.screens.parseLicenseGrade("Licencia de Conducir 4to grado"))
        assertEquals("2da", com.example.ui.screens.parseLicenseGrade("Licencia de Conducir (2da)"))
        assertEquals(null, com.example.ui.screens.fixedDocumentTitle(DocumentCategory.ACADEMICO, "SAREN"))
        assertEquals(null, com.example.ui.screens.fixedDocumentTitle(DocumentCategory.FACTURA, "Farmatodo"))
        assertEquals(null, com.example.ui.screens.fixedDocumentTitle(DocumentCategory.OTRO, "Entidad Emisora"))
    }

    @Test
    fun inttEditor_showsThreeFixedDocumentsAndGradeSelector() {
        val initialInttDoc = DigitalDocument(
            title = com.example.ui.screens.INTT_TITLE_CIRCULACION,
            category = DocumentCategory.VEHICULO.name,
            issuer = "INTT",
            holderName = "Ana Pérez",
            accentKey = DocumentAccent.SLATE.name
        )
        composeRule.setContent {
            IdgitalTheme(themeMode = ThemeMode.LIGHT) {
                com.example.ui.screens.DocumentEditorBottomSheet(
                    initial = initialInttDoc,
                    defaultHolderName = "Ana Pérez",
                    defaultLocked = false,
                    onDismiss = {},
                    onSave = {}
                )
            }
        }
        composeRule.onNodeWithTag("editor_cat_chip_vehiculo").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("editor_cat_chip_titulo_vehiculo").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("editor_cat_chip_licencia").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("editor_cat_chip_otro").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("doc_fixed_title_label").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithTag("doc_title_input").assertCountEquals(0)

        composeRule.onNodeWithTag("editor_cat_chip_titulo_vehiculo").performScrollTo().performClick()
        assertTrue(composeRule.onAllNodesWithText("Título del Vehículo").fetchSemanticsNodes().size >= 2)
        composeRule.onAllNodesWithTag("doc_title_input").assertCountEquals(0)

        composeRule.onNodeWithTag("editor_cat_chip_licencia").performScrollTo().performClick()
        composeRule.onNodeWithTag("license_grade_chip_1ra").assertExists()
        composeRule.onNodeWithTag("license_grade_chip_5ta").assertExists()
        composeRule.onNodeWithTag("license_grade_chip_5ta").performScrollTo().performClick()
        assertTrue(composeRule.onAllNodesWithText("Licencia de Conducir (5ta)").fetchSemanticsNodes().size >= 2)
        composeRule.onAllNodesWithTag("doc_title_input").assertCountEquals(0)

        composeRule.onNodeWithTag("editor_cat_chip_otro").performScrollTo().performClick()
        assertTrue(composeRule.onAllNodesWithText("Certificado Médico Vial").fetchSemanticsNodes().size >= 2)
        composeRule.onAllNodesWithTag("doc_title_input").assertCountEquals(0)
    }

    @Test
    fun drawablesAndSplashResources_decodeCleanly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val drawableIds = listOf(
            R.drawable.ic_splash_logo,
            R.drawable.ic_launcher_fg_bitmap,
            R.drawable.logo_seniat,
            R.drawable.logo_seniat_light,
            R.drawable.logo_saime,
            R.drawable.logo_saime_light,
            R.drawable.logo_intt,
            R.drawable.logo_intt_light,
            R.drawable.logo_saren,
            R.drawable.logo_saren_light,
            R.drawable.logo_sacs,
            R.drawable.logo_sacs_light,
            R.drawable.logo_ivss,
            R.drawable.logo_ivss_light,
            R.drawable.img_idgital_wordmark,
        )
        for (resId in drawableIds) {
            val bitmap = BitmapFactory.decodeResource(context.resources, resId)
            assertNotNull("Drawable $resId failed to decode", bitmap)
            assertTrue("Drawable $resId width must be > 0", bitmap.width > 0)
            assertTrue("Drawable $resId height must be > 0", bitmap.height > 0)
        }
        listOf(R.drawable.logo_ivss, R.drawable.logo_ivss_light).forEach { resId ->
            val bitmap = BitmapFactory.decodeResource(context.resources, resId)
            assertEquals("Expected transparent corner pixel for $resId", 0, Color(bitmap.getPixel(0, 0)).alpha.toInt())
        }
    }

    @Test
    fun rifDocument_usesLastUpdatedDateInPayloadAndUi() {
        val doc = DigitalDocument(
            id = "doc_rif",
            title = "RIF Personal",
            category = DocumentCategory.RIF.name,
            documentNumber = "J-12345678-9",
            holderName = "Empresa Demo C.A.",
            issuer = "SENIAT",
            issueDate = "2023-01-10",
            lastUpdatedDate = "2026-03-15",
            expiryDate = "",
            locked = true
        )
        assertEquals("2026-03-15", doc.effectiveUpdateDate)
        assertTrue(doc.effectiveQrPayload.endsWith("|2026-03-15"))

        composeRule.setContent {
            IdgitalTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                CompositionLocalProvider(LocalAppStrings provides AppLanguage.ES.strings()) {
                    DocumentCredentialCard(
                        document = doc,
                        onClick = {}
                    )
                }
            }
        }
        composeRule.onNodeWithContentDescription("SENIAT").assertIsDisplayed()
        composeRule.onNodeWithText("Act. 2026-03-15", substring = true).assertIsDisplayed()
    }

    @Test
    fun authScreen_rendersBrandLogoSubtitleAndSignInButton() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        if (com.google.firebase.FirebaseApp.getApps(context).isEmpty()) {
            com.google.firebase.FirebaseApp.initializeApp(context)
        }
        composeRule.setContent {
            IdgitalTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                CompositionLocalProvider(LocalAppStrings provides AppLanguage.ES.strings()) {
                    AuthScreen(onAuthSuccess = {})
                }
            }
        }
        composeRule.onNodeWithContentDescription("iDve").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Identidad Digital Venezolana").assertIsDisplayed()
        composeRule.onNodeWithText("Billetera de Documentos y Pagos Rápidos").assertIsDisplayed()
        composeRule.onNodeWithTag("welcome_sign_in_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("welcome_register_button").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithTag("google_sign_in_button").assertCountEquals(0)
        composeRule.onAllNodesWithTag("legal_consent_checkbox").assertCountEquals(0)
    }

    @Test
    fun prefixIdInput_rendersAllRifPrefixChips() {
        composeRule.setContent {
            IdgitalTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                CompositionLocalProvider(LocalAppStrings provides AppLanguage.ES.strings()) {
                    PrefixIdInput(
                        prefixes = RIF_PREFIXES,
                        selectedPrefix = "J",
                        onPrefixChange = {},
                        numberValue = "12345678-9",
                        onNumberChange = {},
                        label = "Número de RIF",
                        placeholder = "12345678-9"
                    )
                }
            }
        }
        composeRule.onNodeWithTag("prefix_chip_V").assertIsDisplayed()
        composeRule.onNodeWithTag("prefix_chip_E").assertIsDisplayed()
        composeRule.onNodeWithTag("prefix_chip_J").assertIsDisplayed()
        composeRule.onNodeWithTag("prefix_chip_G").assertIsDisplayed()
        composeRule.onNodeWithTag("prefix_chip_P").assertIsDisplayed()
        composeRule.onNodeWithTag("prefix_chip_C").assertIsDisplayed()
    }

    @Test
    fun attachmentStorage_detectsPdfMagicBytesEvenWithoutExtension() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pdfBytes = "%PDF-1.7\n1 0 obj\n<<>>\nendobj\n".toByteArray()
        assertTrue(AttachmentStorageHelper.hasPdfMagicBytes(ByteArrayInputStream(pdfBytes)))
        assertFalse(AttachmentStorageHelper.hasPdfMagicBytes(ByteArrayInputStream(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D))))
        assertEquals("pdf", AttachmentStorageHelper.resolveExtension("rif_seniat", "application/octet-stream", isPdf = true))

        val tempSource = File(context.cacheDir, "rif_no_ext").apply { writeBytes(pdfBytes) }
        val persisted = AttachmentStorageHelper.persistAttachmentLocally(
            context = context,
            sourceUri = Uri.fromFile(tempSource),
            displayName = "RIF_SENIAT",
            mimeType = "application/octet-stream"
        )
        assertNotNull(persisted)
        assertTrue(persisted!!.isPdf)
        assertEquals("application/pdf", persisted.mimeType)
        assertTrue(persisted.uri.endsWith(".pdf"))
        tempSource.delete()
        AttachmentStorageHelper.resolveLocalFile(Uri.parse(persisted.uri))?.delete()
    }

    @Test
    fun attachmentViewer_missingFileShowsRecoveryButtonsInPrivateMode() {
        val missingPath = File(ApplicationProvider.getApplicationContext<Context>().filesDir, "attachments/no_existe_seniat.pdf")
        composeRule.setContent {
            IdgitalTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                CompositionLocalProvider(LocalAppStrings provides AppLanguage.ES.strings()) {
                    InAppAttachmentViewerScreen(
                        attachmentUri = Uri.fromFile(missingPath).toString(),
                        attachmentName = "RIF SENIAT.pdf",
                        mimeType = "application/pdf",
                        headerColor = Color(0xFF0A162E),
                        onClose = {},
                        onReplaceAttachment = { _, _, _ -> }
                    )
                }
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            runCatching {
                composeRule.onNodeWithTag("attachment_error_container").assertExists()
                true
            }.getOrDefault(false)
        }
        composeRule.onNodeWithTag("attachment_error_message").assertIsDisplayed()
        composeRule.onNodeWithTag("reattach_pdf_button").assertIsDisplayed()
        composeRule.onNodeWithTag("reattach_image_button").assertIsDisplayed()
    }

    @Test
    fun attachmentViewer_rendersValidLocalImage() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val imgFile = File(context.cacheDir, "test_seniat_rif.png")
        val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(android.graphics.Color.BLUE)
        FileOutputStream(imgFile).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }

        composeRule.setContent {
            IdgitalTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                CompositionLocalProvider(LocalAppStrings provides AppLanguage.ES.strings()) {
                    InAppAttachmentViewerScreen(
                        attachmentUri = Uri.fromFile(imgFile).toString(),
                        attachmentName = "rif_imagen.png",
                        mimeType = "image/png",
                        headerColor = Color(0xFF0A162E),
                        onClose = {}
                    )
                }
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            runCatching {
                composeRule.onNodeWithTag("attachment_rendered_image").assertExists()
                true
            }.getOrDefault(false)
        }
        composeRule.onNodeWithTag("attachment_rendered_image").assertIsDisplayed()
        imgFile.delete()
    }

    @Test
    fun documentImageProcessor_autoCropsWhiteCardOnDarkBackground() {
        val w = 400
        val h = 300
        val bg = android.graphics.Color.rgb(20, 24, 34)
        val card = android.graphics.Color.rgb(245, 245, 248)
        val pixels = IntArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            if (x in 80 until 320 && y in 60 until 220) card else bg
        }
        val source = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)

        val quad = DocumentImageProcessor.detectDocumentQuad(source)
        assertNotNull("Expected quadrilateral to be detected on contrasting background", quad)

        val (cropped, wasCropped) = DocumentImageProcessor.cropAndAdaptBitmap(source)
        assertTrue("Expected document card to be automatically cropped", wasCropped)
        assertTrue("Cropped width should shrink tightly around card (was ${cropped.width})", cropped.width in 220..280)
        assertTrue("Cropped height should shrink tightly around card (was ${cropped.height})", cropped.height in 140..200)

        val enhanced = DocumentImageProcessor.enhanceDocumentQuality(cropped)
        assertEquals(cropped.width, enhanced.width)
        assertEquals(cropped.height, enhanced.height)
    }

    @Test
    fun documentImageProcessor_ignoresThinArtifactAndRemainsAxisAligned() {
        val w = 400
        val h = 300
        val bg = android.graphics.Color.rgb(25, 28, 36)
        val card = android.graphics.Color.rgb(240, 244, 250)
        val pixels = IntArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            val inCard = x in 90 until 310 && y in 70 until 210 // 220x140 straight ID card
            val inThinFinger = x in 310 until 365 && y in 130 until 142 // thin 12px artifact protruding right
            if (inCard || inThinFinger) card else bg
        }
        val source = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
        val rect = DocumentImageProcessor.detectDocumentRect(source)
        assertNotNull("Expected straight rect even with thin protruding artifact", rect)
        assertTrue("Right edge should ignore thin artifact (was ${rect!!.right})", rect.right < 335)
        assertTrue("Left edge should align straight near 90 (was ${rect.left})", rect.left in 70..100)
    }

    @Test
    fun documentScanner_normalizesCedulaRifNumbersDatesAndNames() {
        assertEquals(
            "V-20123456",
            com.example.data.ai.DocumentScannerService.normalizeDocumentNumber("V 20.123.456", DocumentCategory.CEDULA)
        )
        assertEquals(
            "E-81234567",
            com.example.data.ai.DocumentScannerService.normalizeDocumentNumber("E.81.234.567", DocumentCategory.CEDULA)
        )
        assertEquals(
            "J-12345678-9",
            com.example.data.ai.DocumentScannerService.normalizeDocumentNumber("j 12.345.678-9", DocumentCategory.RIF)
        )
        assertEquals(
            "2023-05-09",
            com.example.data.ai.DocumentScannerService.normalizeIsoDate("9/5/2023")
        )
        assertEquals(
            "2031-11-24",
            com.example.data.ai.DocumentScannerService.normalizeIsoDate("2031/11/24")
        )
        assertEquals(
            "2034-10",
            com.example.data.ai.DocumentScannerService.normalizeIsoDate("OCT 2034")
        )
        assertEquals(
            "2034-01-15",
            com.example.data.ai.DocumentScannerService.normalizeIsoDate("15 ENE 2034")
        )
        assertEquals(
            "2034-10",
            com.example.data.ai.DocumentScannerService.normalizeIsoDate("10/2034")
        )
        assertEquals(
            "15/08/2034",
            com.example.data.ai.DocumentScannerService.extractExpiryDateFromText("Nacimiento: 1995-04-12 · Vencimiento: 15/08/2034")
        )
        assertEquals(
            "OCT 2034",
            com.example.data.ai.DocumentScannerService.extractExpiryDateFromText("F. Venc: OCT 2034")
        )
        assertEquals(
            "Juan Carlos Pérez de la Cruz",
            com.example.data.ai.DocumentScannerService.normalizeHolderName("JUAN CARLOS  PÉREZ DE LA CRUZ")
        )
    }

    @Test
    fun documentCard_exposesDeleteActionAndTriggersCallback() {
        val doc = DigitalDocument(
            id = "doc_del_test",
            title = "RIF Empresarial",
            category = DocumentCategory.RIF.name,
            documentNumber = "J-99999999-0",
            holderName = "Demo C.A.",
            issuer = "SENIAT",
            locked = true
        )
        var cardDeleteClicked = false

        composeRule.setContent {
            IdgitalTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                CompositionLocalProvider(LocalAppStrings provides AppLanguage.ES.strings()) {
                    DocumentCredentialCard(
                        document = doc,
                        onClick = {},
                        onDeleteClick = { cardDeleteClicked = true }
                    )
                }
            }
        }
        composeRule.onNodeWithTag("delete_document_button_doc_del_test").assertIsDisplayed().performClick()
        assertTrue("Card delete callback should fire", cardDeleteClicked)
    }

    @Test
    fun unlockDialog_exposesDeleteActionAndTriggersCallback() {
        val doc = DigitalDocument(
            id = "doc_del_dialog",
            title = "RIF Empresarial",
            category = DocumentCategory.RIF.name,
            documentNumber = "J-99999999-0",
            holderName = "Demo C.A.",
            issuer = "SENIAT",
            locked = true
        )
        var dialogDeleteClicked = false

        composeRule.setContent {
            IdgitalTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                CompositionLocalProvider(LocalAppStrings provides AppLanguage.ES.strings()) {
                    UnlockActionSheetDialog(
                        document = doc,
                        onDismiss = {},
                        onOpenPrivate = {},
                        onOpenAuthorityMode = {},
                        onDeleteClick = { dialogDeleteClicked = true }
                    )
                }
            }
        }
        composeRule.onNodeWithTag("unlock_dialog_delete_button").assertIsDisplayed().performClick()
        assertTrue("Unlock dialog delete callback should fire", dialogDeleteClicked)
    }

    @Test
    fun authValidation_validatesEmailAndPasswordStrength() {
        assertTrue(com.example.data.firebase.AuthValidation.isValidEmail("usuario@idve.com.ve"))
        assertFalse(com.example.data.firebase.AuthValidation.isValidEmail("correo-invalido"))
        assertFalse(com.example.data.firebase.AuthValidation.isValidEmail("test@"))

        assertFalse(com.example.data.firebase.AuthValidation.isStrongEnough("1234567"))
        assertFalse(com.example.data.firebase.AuthValidation.isStrongEnough("abcdefgh"))
        assertFalse(com.example.data.firebase.AuthValidation.isStrongEnough("12345678"))
        assertTrue(com.example.data.firebase.AuthValidation.isStrongEnough("Clave123"))

        assertEquals(
            com.example.data.firebase.PasswordStrength.WEAK,
            com.example.data.firebase.AuthValidation.evaluatePasswordStrength("abc123")
        )
        assertEquals(
            com.example.data.firebase.PasswordStrength.FAIR,
            com.example.data.firebase.AuthValidation.evaluatePasswordStrength("Clave123")
        )
        assertEquals(
            com.example.data.firebase.PasswordStrength.STRONG,
            com.example.data.firebase.AuthValidation.evaluatePasswordStrength("ClaveSegura#2026")
        )
    }

    @Test
    fun legalPoliciesAndConsentStore_coversAllThreePoliciesAndPersistsAcceptance() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val esPolicies = com.example.data.legal.LegalPolicies.all(AppLanguage.ES)
        val enPolicies = com.example.data.legal.LegalPolicies.all(AppLanguage.EN)
        assertEquals(3, esPolicies.size)
        assertEquals(3, enPolicies.size)
        assertTrue(esPolicies.all { it.sections.isNotEmpty() })

        val testUid = "uid_policy_test_01"
        com.example.data.legal.LegalConsentStore.recordAcceptance(context, testUid)
        assertTrue(com.example.data.legal.LegalConsentStore.hasAcceptedCurrentVersion(context, testUid))
        assertNotNull(com.example.data.legal.LegalConsentStore.formattedAcceptedDate(context, testUid, AppLanguage.ES))
    }

    @Test
    fun appLockGuard_cachesLockPreferenceAndConsumesSuppressionOnce() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val testUid = "uid_lock_test_01"
        assertTrue(com.example.util.AppLockGuard.isAppLockEnabledCached(context, testUid))

        com.example.util.AppLockGuard.setAppLockEnabledCached(context, testUid, false)
        assertFalse(com.example.util.AppLockGuard.isAppLockEnabledCached(context, testUid))

        com.example.util.AppLockGuard.setAppLockEnabledCached(context, testUid, true)
        assertTrue(com.example.util.AppLockGuard.isAppLockEnabledCached(context, testUid))

        com.example.util.AppLockGuard.suppressNextRelock()
        assertTrue(com.example.util.AppLockGuard.consumeRelockSuppression())
        assertFalse(com.example.util.AppLockGuard.consumeRelockSuppression())
    }

    @Test
    fun authScreen_navigatesToRegisterAndShowsLegalConsent() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        if (com.google.firebase.FirebaseApp.getApps(context).isEmpty()) {
            com.google.firebase.FirebaseApp.initializeApp(context)
        }
        composeRule.setContent {
            IdgitalTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                CompositionLocalProvider(LocalAppStrings provides AppLanguage.ES.strings()) {
                    AuthScreen(onAuthSuccess = {})
                }
            }
        }
        composeRule.onNodeWithTag("welcome_register_button")
            .performScrollTo()
            .performClick()
        composeRule.mainClock.advanceTimeBy(400)
        composeRule.onNodeWithTag("open_terms_link").assertExists()
        composeRule.onNodeWithTag("open_privacy_link").assertExists()
        composeRule.onNodeWithTag("open_data_protection_link").assertExists()
        composeRule.onNodeWithTag("register_name_input").assertExists()
        composeRule.onNodeWithTag("register_email_input").assertExists()
        composeRule.onNodeWithTag("register_password_input").assertExists()
        composeRule.onNodeWithTag("register_confirm_password_input").assertExists()
        composeRule.onNodeWithTag("legal_consent_checkbox").assertExists()
        composeRule.onNodeWithTag("google_sign_in_button").assertExists()
    }

    @Test
    fun authScreen_navigatesToLoginAndForgotPassword() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        if (com.google.firebase.FirebaseApp.getApps(context).isEmpty()) {
            com.google.firebase.FirebaseApp.initializeApp(context)
        }
        composeRule.setContent {
            IdgitalTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                CompositionLocalProvider(LocalAppStrings provides AppLanguage.ES.strings()) {
                    AuthScreen(onAuthSuccess = {})
                }
            }
        }
        composeRule.onNodeWithTag("welcome_sign_in_button")
            .performScrollTo()
            .performClick()
        composeRule.mainClock.advanceTimeBy(400)
        composeRule.onNodeWithTag("login_email_input").assertExists()
        composeRule.onNodeWithTag("login_password_input").assertExists()
        composeRule.onNodeWithTag("login_forgot_password_button")
            .performScrollTo()
            .performClick()
        composeRule.mainClock.advanceTimeBy(400)
        composeRule.onNodeWithTag("forgot_email_input").assertExists()
        composeRule.onNodeWithTag("forgot_submit_button").assertExists()
    }

    @Test
    fun settingsScreen_showsAccountDetailsPasswordControlsAndLegalPolicies() {
        composeRule.setContent {
            IdgitalTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                CompositionLocalProvider(LocalAppStrings provides AppLanguage.ES.strings()) {
                    com.example.ui.screens.SettingsScreen(
                        userId = "uid_settings_test",
                        userEmail = "usuario@gmail.com",
                        userDisplayName = "Ana Gómez",
                        userPhotoUrl = "https://example.com/avatar.png",
                        isGoogleUser = true,
                        hasPasswordProvider = false,
                        profile = null,
                        bcvRates = com.example.data.network.BcvRates(64.5, 69.8, "Hoy", false),
                        onUpdateTheme = {},
                        onUpdateLanguage = {},
                        onUpdateBooleanSetting = { _, _ -> },
                        onUpdateManualRates = { _, _ -> },
                        onCreateOrChangePin = {},
                        onRemovePin = {},
                        onSignOut = {}
                    )
                }
            }
        }
        composeRule.onNodeWithTag("settings_account_email").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_change_password_button").assertExists()
        composeRule.onNodeWithTag("settings_recover_password_button").assertExists()
    }

    @Test
    fun parcelShipment_sanitizesHttpsUrlsAndMapsOfficialCarriers() {
        assertEquals("https://mrwve.com", com.example.data.model.ParcelCarrier.MRW.defaultTrackingUrl)
        assertEquals("https://zoom.red", com.example.data.model.ParcelCarrier.ZOOM.defaultTrackingUrl)
        assertEquals("https://www.tealca.com", com.example.data.model.ParcelCarrier.TEALCA.defaultTrackingUrl)
        assertEquals("https://www.portal.domesa.com.ve", com.example.data.model.ParcelCarrier.DOMESA.defaultTrackingUrl)
        assertEquals("https://libertyexpress.com", com.example.data.model.ParcelCarrier.LIBERTY_EXPRESS.defaultTrackingUrl)

        assertEquals("https://zoom.red/rastreo", com.example.data.model.sanitizeHttpsUrl("https://zoom.red/rastreo"))
        assertEquals("", com.example.data.model.sanitizeHttpsUrl("http://insecure.example.com"))
        assertEquals("", com.example.data.model.sanitizeHttpsUrl("javascript:alert(1)"))
        assertEquals("", com.example.data.model.sanitizeHttpsUrl("intent://evil/#Intent;end"))
    }

    @Test
    fun shipmentReminderManager_findsOnlyDueActiveRemindersAndClearsOnSignOut() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val hourMs = 3_600_000L
        val now = 100 * hourMs

        val due = com.example.util.CachedShipmentReminder(
            id = "s_due",
            carrierName = "MRW",
            trackingNumber = "01020304",
            description = "Laptop",
            status = com.example.data.model.ParcelStatus.EN_TRANSITO.name,
            reminderEnabled = true,
            reminderIntervalHours = 12,
            lastCheckedAt = now - 13 * hourMs,
            lastNotifiedAt = 0L,
            createdAtMillis = now - 24 * hourMs
        )
        val notDue = due.copy(id = "s_recent", lastCheckedAt = now - 3 * hourMs)
        val delivered = due.copy(id = "s_done", status = com.example.data.model.ParcelStatus.ENTREGADO.name)
        val paused = due.copy(id = "s_paused", reminderEnabled = false)

        val result = com.example.util.ShipmentReminderManager.findDueReminders(
            listOf(due, notDue, delivered, paused),
            now
        )
        assertEquals(listOf("s_due"), result.map { it.id })

        com.example.util.ShipmentReminderManager.syncReminders(
            context,
            listOf(
                com.example.data.model.ParcelShipment(
                    id = "s_sync",
                    carrier = com.example.data.model.ParcelCarrier.ZOOM.name,
                    carrierName = "Zoom",
                    trackingNumber = "998877",
                    description = "Repuesto",
                    status = com.example.data.model.ParcelStatus.EN_AGENCIA.name,
                    reminderEnabled = true,
                    reminderIntervalHours = 6,
                    lastCheckedAt = now
                )
            ),
            now
        )
        assertEquals(1, com.example.util.ShipmentReminderManager.loadCachedReminders(context).size)
        com.example.util.ShipmentReminderManager.clearAll(context)
        assertTrue(com.example.util.ShipmentReminderManager.loadCachedReminders(context).isEmpty())
    }

    @Test
    fun shipmentsScreen_rendersCardsAndTriggersDeleteConfirmation() {
        var deletedId: String? = null
        val sample = com.example.data.model.ParcelShipment(
            id = "ship_1",
            carrier = com.example.data.model.ParcelCarrier.MRW.name,
            carrierName = "MRW",
            trackingNumber = "1234567890",
            description = "Caja de repuestos",
            origin = "Caracas",
            destination = "Valencia",
            status = com.example.data.model.ParcelStatus.EN_TRANSITO.name,
            reminderEnabled = true,
            reminderIntervalHours = 12
        )
        composeRule.setContent {
            IdgitalTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                CompositionLocalProvider(LocalAppStrings provides AppLanguage.ES.strings()) {
                    com.example.ui.screens.ShipmentsScreen(
                        shipmentsState = com.example.viewmodel.DataUiState.Success(listOf(sample)),
                        openEditorSignal = false,
                        onConsumeEditorSignal = {},
                        onSaveShipment = { _, _ -> },
                        onUpdateStatus = { _, _ -> },
                        onMarkChecked = {},
                        onDeleteShipment = { deletedId = it },
                        onOpenSettings = {},
                        onShowMessage = {}
                    )
                }
            }
        }
        composeRule.onNodeWithTag("shipment_card_ship_1").assertExists()
        composeRule.onNodeWithText("1234567890").assertExists()
        composeRule.onNodeWithTag("delete_shipment_button_ship_1").performScrollTo().performClick()
        composeRule.onNodeWithTag("confirm_delete_shipment_button").performClick()
        assertEquals("ship_1", deletedId)
    }

    @Test
    fun shipmentEditor_rejectsInsecureHttpUrlAndSavesValidGuide() {
        var saved: com.example.data.model.ParcelShipment? = null
        val existing = com.example.data.model.ParcelShipment(
            id = "ship_edit",
            carrier = com.example.data.model.ParcelCarrier.ZOOM.name,
            carrierName = "Zoom",
            trackingNumber = "Z-778899",
            description = "Documentos legales",
            trackingUrl = "http://insecure.example.com",
            status = com.example.data.model.ParcelStatus.REGISTRADO.name,
            reminderEnabled = true,
            reminderIntervalHours = 12
        )
        composeRule.setContent {
            IdgitalTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                CompositionLocalProvider(LocalAppStrings provides AppLanguage.ES.strings()) {
                    com.example.ui.screens.ShipmentEditorBottomSheet(
                        initial = existing,
                        onDismiss = {},
                        onSave = { saved = it }
                    )
                }
            }
        }
        composeRule.onNodeWithTag("save_shipment_button").performScrollTo().performClick()
        assertEquals(null, saved)
        composeRule.onNodeWithText("El enlace debe iniciar con https://").assertExists()
    }

    @Test
    fun biometricLockScreen_opensShipmentsWithoutUnlock() {
        var openedShipments = false
        composeRule.setContent {
            IdgitalTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                CompositionLocalProvider(LocalAppStrings provides AppLanguage.ES.strings()) {
                    com.example.ui.screens.BiometricLockScreen(
                        userEmail = "user@example.com",
                        userDisplayName = "Usuario Prueba",
                        profile = null,
                        onUnlocked = {},
                        onCreatePin = {},
                        onSignOut = {},
                        onOpenShipments = { openedShipments = true }
                    )
                }
            }
        }
        composeRule.onNodeWithTag("open_shipments_without_lock_button").performScrollTo().performClick()
        assertTrue(openedShipments)
    }

    @Test
    fun shipmentsScreen_showsUnlockVaultButtonWhenLocked() {
        var unlockRequested = false
        composeRule.setContent {
            IdgitalTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                CompositionLocalProvider(LocalAppStrings provides AppLanguage.ES.strings()) {
                    com.example.ui.screens.ShipmentsScreen(
                        shipmentsState = com.example.viewmodel.DataUiState.Success(emptyList()),
                        openEditorSignal = false,
                        onConsumeEditorSignal = {},
                        onSaveShipment = { _, _ -> },
                        onUpdateStatus = { _, _ -> },
                        onMarkChecked = {},
                        onDeleteShipment = {},
                        onOpenSettings = {},
                        onShowMessage = {},
                        isWalletLocked = true,
                        onRequestUnlock = { unlockRequested = true }
                    )
                }
            }
        }
        composeRule.onNodeWithTag("unlock_vault_from_shipments_button").performClick()
        assertTrue(unlockRequested)
    }

    @Test
    fun parcelQrParser_parsesHttpsUrlsHttpFallbackJsonAndPlainText() {
        val mrw = com.example.util.ParcelQrParser.parse("https://mrwve.com/seguimiento?guia=0102030405")
        assertEquals(com.example.data.model.ParcelCarrier.MRW, mrw.detectedCarrier)
        assertEquals("0102030405", mrw.trackingNumber)
        assertEquals("https://mrwve.com/seguimiento?guia=0102030405", mrw.trackingUrl)

        // Insecure http:// must be downgraded to the courier's safe https:// portal
        val zoom = com.example.util.ParcelQrParser.parse("http://zoom.red/tracking/?n=99887766")
        assertEquals(com.example.data.model.ParcelCarrier.ZOOM, zoom.detectedCarrier)
        assertEquals("99887766", zoom.trackingNumber)
        assertEquals("https://zoom.red", zoom.trackingUrl)

        val tealca = com.example.util.ParcelQrParser.parse("https://www.tealca.com/rastreo/TEAL-776655")
        assertEquals(com.example.data.model.ParcelCarrier.TEALCA, tealca.detectedCarrier)
        assertEquals("TEAL-776655", tealca.trackingNumber)

        val json = com.example.util.ParcelQrParser.parse(
            """{"empresa":"Domesa","guia":"DOM-12345","descripcion":"Laptop"}"""
        )
        assertEquals(com.example.data.model.ParcelCarrier.DOMESA, json.detectedCarrier)
        assertEquals("DOM-12345", json.trackingNumber)
        assertEquals("Laptop", json.descriptionHint)
        assertEquals("https://www.portal.domesa.com.ve", json.trackingUrl)

        val plain = com.example.util.ParcelQrParser.parse("Liberty Express WR-445566")
        assertEquals(com.example.data.model.ParcelCarrier.LIBERTY_EXPRESS, plain.detectedCarrier)
        assertEquals("WR-445566", plain.trackingNumber)

        val raw = com.example.util.ParcelQrParser.parse("009988776655")
        assertEquals(null, raw.detectedCarrier)
        assertEquals("009988776655", raw.trackingNumber)
    }

    @Test
    fun carrierLogos_allFiveCouriersDecodeWithTransparentCorners() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val logoIds = listOf(
            R.drawable.logo_mrw,
            R.drawable.logo_zoom,
            R.drawable.logo_tealca,
            R.drawable.logo_domesa,
            R.drawable.logo_liberty_express,
        )
        logoIds.forEach { resId ->
            val bitmap = BitmapFactory.decodeResource(context.resources, resId)
            assertNotNull("Expected courier logo drawable to decode: $resId", bitmap)
            assertTrue(bitmap.width > 100 && bitmap.height > 40)
            assertEquals("Expected transparent corner pixel for $resId", 0, Color(bitmap.getPixel(0, 0)).alpha.toInt())
        }
    }

    @Test
    fun shipmentEditor_exposesQrCameraAndGalleryButtonsAndCarrierLogos() {
        composeRule.setContent {
            IdgitalTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                CompositionLocalProvider(LocalAppStrings provides AppLanguage.ES.strings()) {
                    com.example.ui.screens.ShipmentEditorBottomSheet(
                        initial = null,
                        onDismiss = {},
                        onSave = {}
                    )
                }
            }
        }
        composeRule.onNodeWithTag("editor_scan_qr_button").assertExists()
        composeRule.onNodeWithTag("editor_pick_qr_gallery_button").assertExists()
        composeRule.onNodeWithTag("carrier_chip_mrw").assertExists()
        composeRule.onNodeWithTag("carrier_chip_zoom").assertExists()
        composeRule.onNodeWithTag("carrier_chip_tealca").assertExists()
        composeRule.onNodeWithTag("carrier_chip_domesa").assertExists()
        composeRule.onNodeWithTag("carrier_chip_liberty_express").assertExists()
        composeRule.onNodeWithTag("carrier_chip_otro").assertExists()
    }

    @Test
    fun googleAuthHelpers_classifiesCancellationErrorsAndMapsMessages() {
        assertFalse(com.example.data.firebase.isLikelyConfigErrorInCancellation("activity is cancelled by the user."))
        assertFalse(com.example.data.firebase.isLikelyConfigErrorInCancellation(null))
        assertTrue(com.example.data.firebase.isLikelyConfigErrorInCancellation("[28444] Developer console is not set up correctly."))
        assertTrue(com.example.data.firebase.isLikelyConfigErrorInCancellation("SHA-1 fingerprint mismatch"))

        val noCredMsg = com.example.data.firebase.mapGoogleCredentialError(
            androidx.credentials.exceptions.NoCredentialException("no cred"),
            isSpanish = true
        )
        assertTrue(noCredMsg.contains("No hay cuentas de Google"))

        val cancelConfigMsg = com.example.data.firebase.mapGoogleCredentialError(
            androidx.credentials.exceptions.GetCredentialCancellationException("[28444] Developer console"),
            isSpanish = true
        )
        assertTrue(cancelConfigMsg.contains("SHA-1"))

        val unsupportedMsg = com.example.data.firebase.mapGoogleCredentialError(
            androidx.credentials.exceptions.GetCredentialUnsupportedException("unsupported"),
            isSpanish = true
        )
        assertTrue(unsupportedMsg.contains("Google Play Services"))
    }

    @Test
    fun authScreen_tappingGoogleWithoutConsentShowsProminentErrorBanner() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("idve_legal_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        composeRule.setContent {
            IdgitalTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                CompositionLocalProvider(LocalAppStrings provides AppLanguage.ES.strings()) {
                    AuthScreen(onAuthSuccess = {})
                }
            }
        }
        composeRule.onNodeWithTag("welcome_sign_in_button").performScrollTo().performClick()
        composeRule.mainClock.advanceTimeBy(400)
        composeRule.onNodeWithTag("google_sign_in_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("auth_error_banner").assertExists()
    }

    @Test
    fun bankLogos_allTwentyFourBanksDecodeWithTransparentCorners() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals(24, com.example.data.model.VenezuelanBanks.list.size)
        com.example.data.model.VenezuelanBanks.list.forEach { bank ->
            val resId = com.example.ui.components.bankLogoResId(bank.code)
            assertNotNull("Missing bank logo resource for ${bank.code} ${bank.name}", resId)
            val bitmap = BitmapFactory.decodeResource(context.resources, resId!!)
            assertNotNull("Failed to decode bank logo for ${bank.code}", bitmap)
            assertTrue("Expected valid dimensions for ${bank.code}", bitmap.width >= 60 && bitmap.height >= 40)
            assertEquals(
                "Expected transparent corner pixel for ${bank.code}",
                0,
                Color(bitmap.getPixel(0, 0)).alpha.toInt()
            )
        }
    }

    @Test
    fun paymentHistory_allowsDeletingSingleItemAndClearingAll() {
        var deletedId: String? = null
        var cleared = false
        val sampleLogs = listOf(
            com.example.data.model.PaymentLog(
                id = "log_1",
                concept = "Mercado",
                currency = com.example.data.model.PaymentCurrency.USD.name,
                originalAmount = 10.0,
                bcvRate = 52.0,
                amountVes = 520.0,
                bankCode = "0134",
                bankName = "Banesco",
                status = com.example.data.model.PaymentStatus.PREPARADO.name
            ),
            com.example.data.model.PaymentLog(
                id = "log_2",
                concept = "Internet",
                currency = com.example.data.model.PaymentCurrency.USD.name,
                originalAmount = 25.0,
                bcvRate = 52.0,
                amountVes = 1300.0,
                bankCode = "0102",
                bankName = "Banco de Venezuela",
                reference = "998877",
                status = com.example.data.model.PaymentStatus.CONFIRMADO.name
            )
        )
        composeRule.setContent {
            IdgitalTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                CompositionLocalProvider(LocalAppStrings provides AppLanguage.ES.strings()) {
                    com.example.ui.screens.PaymentsScreen(
                        paymentMethodsState = com.example.viewmodel.DataUiState.Success(emptyList()),
                        paymentLogsState = com.example.viewmodel.DataUiState.Success(sampleLogs),
                        bcvRates = com.example.data.network.BcvRates(
                            usdToVes = 52.0,
                            eurToVes = 56.0,
                            lastUpdatedLabel = "BCV",
                            isLive = true
                        ),
                        isSyncingBcv = false,
                        defaultHolderName = "Test",
                        pendingAmount = null,
                        pendingConcept = null,
                        openEditorSignal = false,
                        onConsumePendingPreset = {},
                        onConsumeEditorSignal = {},
                        onSyncBcv = {},
                        onSaveMethod = { _, _ -> },
                        onDeleteMethod = {},
                        onLogPayment = { _, _, _, _, _, _, _ -> },
                        onConfirmPayment = { _, _ -> },
                        onDeletePaymentLog = { deletedId = it },
                        onClearPaymentLogs = { cleared = true },
                        onOpenSettings = {}
                    )
                }
            }
        }
        composeRule.onNode(androidx.compose.ui.test.hasScrollToNodeAction())
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("delete_payment_log_log_1"))
        composeRule.onNodeWithTag("delete_payment_log_log_1").performClick()
        composeRule.onNodeWithTag("confirm_delete_payment_log_button").performClick()
        assertEquals("log_1", deletedId)

        composeRule.onNode(androidx.compose.ui.test.hasScrollToNodeAction())
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("clear_payment_logs_button"))
        composeRule.onNodeWithTag("clear_payment_logs_button").performClick()
        composeRule.onNodeWithTag("confirm_clear_payment_logs_button").performClick()
        assertTrue(cleared)
    }

    @Test
    fun shipmentLabelScan_normalizesZoomLabelCitiesCarrierAndHttpsUrl() {
        val scanned = com.example.data.ai.DocumentScannerService.normalizeShipmentScan(
            rawCarrier = "ZOOM",
            rawCarrierName = "ZOOM",
            rawTrackingNumber = "1737262666",
            rawDescription = "Envío MercadoLibre · 1.20 kg",
            rawOrigin = "Origen: CCS - Zoom La Urbina",
            rawDestination = "Destino: MATURIN, MONAGAS",
            rawTrackingUrl = "http://www.zoom.red",
            rawNotes = "Peso: 1.20 kg · Cod.Seg: 42929AEF3C · Fecha: 23/12/2026"
        )
        assertEquals(com.example.data.model.ParcelCarrier.ZOOM, scanned.carrier)
        assertEquals("Zoom", scanned.carrierName)
        assertEquals("1737262666", scanned.trackingNumber)
        assertEquals("Caracas - Zoom La Urbina", scanned.origin)
        assertEquals("Maturin, Monagas", scanned.destination)
        assertEquals("https://www.zoom.red", scanned.trackingUrl)

        assertEquals("Caracas", com.example.data.ai.DocumentScannerService.normalizeShipmentCity("CCS"))
        assertEquals("Maturín", com.example.data.ai.DocumentScannerService.normalizeShipmentCity("MUN"))
        assertEquals("Valencia", com.example.data.ai.DocumentScannerService.normalizeShipmentCity("VLN"))
        assertEquals("", com.example.data.ai.DocumentScannerService.normalizeShipmentCity("N/D"))

        val jsonWithCities = com.example.util.ParcelQrParser.parse(
            """{"empresa":"Zoom","guia":"1737262666","origen":"Caracas","destino":"Maturín, Monagas"}"""
        )
        assertEquals("Caracas", jsonWithCities.originHint)
        assertEquals("Maturín, Monagas", jsonWithCities.destinationHint)

        val merged = com.example.util.ParcelQrParser.mergeWithAi(
            qr = com.example.util.ParcelQrParser.parse("https://zoom.red/tracking?n=999"),
            ai = scanned
        )
        assertNotNull(merged)
        assertEquals(com.example.data.model.ParcelCarrier.ZOOM, merged!!.detectedCarrier)
        assertEquals("1737262666", merged.trackingNumber)
        assertEquals("Caracas - Zoom La Urbina", merged.originHint)
        assertEquals("Maturin, Monagas", merged.destinationHint)
        assertTrue(merged.usedAiScan)
    }

    @Test
    fun shipmentEditor_showsTakePhotoGalleryQrButtonsAndAutoFilledZoomFields() {
        val prefilled = com.example.data.model.ParcelShipment(
            carrier = com.example.data.model.ParcelCarrier.ZOOM.name,
            carrierName = "Zoom",
            trackingNumber = "1737262666",
            description = "Envío MercadoLibre · 1.20 kg",
            origin = "Caracas - Zoom La Urbina",
            destination = "Maturín, Monagas",
            trackingUrl = "https://zoom.red"
        )
        composeRule.setContent {
            IdgitalTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                CompositionLocalProvider(LocalAppStrings provides AppLanguage.ES.strings()) {
                    com.example.ui.screens.ShipmentEditorBottomSheet(
                        initial = prefilled,
                        onDismiss = {},
                        onSave = {}
                    )
                }
            }
        }
        composeRule.onNodeWithTag("editor_take_shipment_photo_button").assertExists()
        composeRule.onNodeWithTag("editor_pick_qr_gallery_button").assertExists()
        composeRule.onNodeWithTag("editor_scan_qr_button").assertExists()
        composeRule.onNodeWithText("1737262666").assertExists()
        composeRule.onNodeWithText("Caracas - Zoom La Urbina").assertExists()
        composeRule.onNodeWithText("Maturín, Monagas").assertExists()
    }

    @Test
    fun roomDatabase_persistsLocallyAndIsolatesAccounts() = kotlinx.coroutines.runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = androidx.room.Room.inMemoryDatabaseBuilder(
            context,
            com.example.data.local.IdgitalDatabase::class.java
        ).allowMainThreadQueries().build()
        try {
            val now = System.currentTimeMillis()
            db.userProfileDao().upsert(
                com.example.data.model.UserProfile(
                    id = "userA",
                    userId = "userA",
                    displayName = "Ana",
                    email = "ana@example.com",
                    createdAt = now,
                    updatedAt = now
                )
            )
            db.digitalDocumentDao().upsert(
                com.example.data.model.DigitalDocument(
                    id = "doc_a",
                    userId = "userA",
                    title = "RIF Ana",
                    documentNumber = "V-11111111-1",
                    holderName = "Ana",
                    issuer = "SENIAT",
                    createdAt = now,
                    updatedAt = now
                )
            )
            db.digitalDocumentDao().upsert(
                com.example.data.model.DigitalDocument(
                    id = "doc_b",
                    userId = "userB",
                    title = "RIF Beto",
                    documentNumber = "V-22222222-2",
                    holderName = "Beto",
                    issuer = "SENIAT",
                    createdAt = now,
                    updatedAt = now
                )
            )
            db.paymentLogDao().upsert(
                com.example.data.model.PaymentLog(
                    id = "log_a",
                    userId = "userA",
                    concept = "Multa",
                    amountVes = 100.0,
                    createdAt = now,
                    updatedAt = now
                )
            )
            db.parcelShipmentDao().upsert(
                com.example.data.model.ParcelShipment(
                    id = "ship_a",
                    userId = "userA",
                    trackingNumber = "ZOOM-123",
                    description = "Paquete",
                    createdAt = now,
                    updatedAt = now
                )
            )

            assertEquals("Ana", db.userProfileDao().getProfile("userA")?.displayName)
            assertEquals(null, db.userProfileDao().getProfile("userB"))

            val docsA = db.digitalDocumentDao().getByIdAndUser("doc_a", "userA")
            val crossRead = db.digitalDocumentDao().getByIdAndUser("doc_a", "userB")
            assertNotNull(docsA)
            assertEquals(null, crossRead)

            assertEquals(0, db.digitalDocumentDao().deleteByIdAndUser("doc_a", "userB"))
            assertNotNull(db.digitalDocumentDao().getByIdAndUser("doc_a", "userA"))
            assertEquals(1, db.digitalDocumentDao().deleteByIdAndUser("doc_a", "userA"))
            assertEquals(null, db.digitalDocumentDao().getByIdAndUser("doc_a", "userA"))

            assertEquals(0, db.paymentLogDao().clearAllByUser("userB"))
            assertEquals(1, db.paymentLogDao().clearAllByUser("userA"))

            assertNotNull(db.parcelShipmentDao().getByIdAndUser("ship_a", "userA"))
            assertEquals(null, db.parcelShipmentDao().getByIdAndUser("ship_a", "userB"))
        } finally {
            db.close()
        }
    }

    @Test
    fun legalPoliciesAndStrings_containNoCloudClaims() {
        val esAll = com.example.data.legal.LegalPolicies.all(AppLanguage.ES)
        val enAll = com.example.data.legal.LegalPolicies.all(AppLanguage.EN)
        (esAll + enAll).forEach { doc ->
            doc.sections.forEach { section ->
                val text = (section.heading + " " + section.body).lowercase()
                assertFalse("Unexpected cloud term in ${doc.title}: ${section.heading}", text.contains("nube") || text.contains("cloud"))
            }
        }
        val esStrings = AppLanguage.ES.strings()
        val enStrings = AppLanguage.EN.strings()
        listOf(
            esStrings.authSlide3Title,
            esStrings.authSlide3Desc,
            esStrings.googleSecurityNote,
            esStrings.privacySummary,
            enStrings.authSlide3Title,
            enStrings.authSlide3Desc,
            enStrings.googleSecurityNote,
            enStrings.privacySummary
        ).forEach { copy ->
            val lower = copy.lowercase()
            assertFalse("Unexpected cloud term in UI string: $copy", lower.contains("nube") || lower.contains("cloud"))
        }
    }

    @Test
    fun ivssDocument_normalizesNumberUsesUpdateDateAndLocksFixedTitle() {
        assertEquals(
            "V-18765432",
            com.example.data.ai.DocumentScannerService.normalizeDocumentNumber("V 18.765.432", DocumentCategory.IVSS)
        )
        val ivssDoc = DigitalDocument(
            id = "doc_ivss",
            title = "Cuenta Individual",
            category = DocumentCategory.IVSS.name,
            documentNumber = "V-18765432",
            holderName = "María López",
            issuer = "IVSS",
            issueDate = "2018-04-01",
            lastUpdatedDate = "2026-12-20",
            expiryDate = "",
            locked = false,
            accentKey = DocumentAccent.CRIMSON.name
        )
        assertEquals("2026-12-20", ivssDoc.effectiveUpdateDate)
        assertTrue(ivssDoc.effectiveQrPayload.endsWith("|2026-12-20"))

        composeRule.setContent {
            IdgitalTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                CompositionLocalProvider(LocalAppStrings provides AppLanguage.ES.strings()) {
                    com.example.ui.screens.DocumentEditorBottomSheet(
                        initial = ivssDoc,
                        defaultHolderName = "María López",
                        defaultLocked = false,
                        onDismiss = {},
                        onSave = {}
                    )
                }
            }
        }
        composeRule.onNodeWithTag("doc_fixed_title_label").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithTag("doc_title_input").assertCountEquals(0)
        composeRule.onNodeWithTag("rif_last_updated_input").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun facturaCategory_showsLocalizedLabelsAndReceiptEditorHint() {
        val es = AppLanguage.ES.strings()
        val en = AppLanguage.EN.strings()
        assertEquals("Facturas", es.catInvoice)
        assertEquals("Receipts", en.catInvoice)

        val invoiceDoc = DigitalDocument(
            title = "",
            category = DocumentCategory.FACTURA.name,
            issuer = DocumentCategory.FACTURA.defaultIssuer,
            holderName = "",
            accentKey = DocumentAccent.SLATE.name
        )
        composeRule.setContent {
            IdgitalTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                CompositionLocalProvider(LocalAppStrings provides es) {
                    com.example.ui.screens.DocumentEditorBottomSheet(
                        initial = invoiceDoc,
                        defaultHolderName = "Ana Pérez",
                        defaultLocked = false,
                        onDismiss = {},
                        onSave = {}
                    )
                }
            }
        }
        composeRule.onNodeWithTag("invoice_scan_hint").assertIsDisplayed()
        composeRule.onNodeWithText(es.invoiceNumberLabel).assertExists()
        composeRule.onNodeWithText(es.invoiceMerchantLabel).assertExists()
        composeRule.onNodeWithText(es.invoiceBuyerLabel).assertExists()
        composeRule.onNodeWithText(es.invoiceDateLabel).assertExists()
        composeRule.onNodeWithText(es.invoiceWarrantyLabel).assertExists()
        composeRule.onNodeWithText(es.invoiceNotesLabel).assertExists()
    }

    @Test
    fun appMetadataAndSupport_showsVersion101ComIdveSupportButtonAndCreatorLink() {
        assertEquals("com.idve", BuildConfig.APPLICATION_ID)
        assertEquals("1.0.2", BuildConfig.VERSION_NAME)
        assertEquals(3, BuildConfig.VERSION_CODE)

        composeRule.setContent {
            IdgitalTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                CompositionLocalProvider(LocalAppStrings provides AppLanguage.ES.strings()) {
                    com.example.ui.screens.SettingsScreen(
                        userId = "uid_about_test",
                        userEmail = "usuario@gmail.com",
                        userDisplayName = "Ana Gómez",
                        profile = null,
                        bcvRates = com.example.data.network.BcvRates(64.5, 69.8, "Hoy", false),
                        onUpdateTheme = {},
                        onUpdateLanguage = {},
                        onUpdateBooleanSetting = { _, _ -> },
                        onUpdateManualRates = { _, _ -> },
                        onCreateOrChangePin = {},
                        onRemovePin = {},
                        onSignOut = {}
                    )
                }
            }
        }
        composeRule.onNode(androidx.compose.ui.test.hasScrollToNodeAction())
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("settings_version_label"))
        composeRule.onNodeWithText("Versión 1.0.2").assertIsDisplayed()
        composeRule.onNode(androidx.compose.ui.test.hasScrollToNodeAction())
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("settings_support_button"))
        composeRule.onNodeWithTag("settings_support_button").assertIsDisplayed()
        composeRule.onNodeWithText("Soporte").assertIsDisplayed()
        composeRule.onNode(androidx.compose.ui.test.hasScrollToNodeAction())
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("settings_creator_x_link"))
        composeRule.onNodeWithTag("settings_creator_x_link").assertIsDisplayed()
        composeRule.onNodeWithText("Creado por @gramoscaraballo").assertIsDisplayed()
    }

    @Test
    fun appUpdateManager_detectsUpgradePersistsSessionAndShowsLockScreenBanner() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("idve_app_state", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        // Fresh install with no prior data records version without triggering update notice
        assertFalse(
            com.example.util.AppUpdateManager.checkAndNotifyAppUpdate(
                context = context,
                currentVersionCode = 1,
                currentVersionName = "1.0.0"
            )
        )
        assertEquals(null, com.example.util.AppUpdateManager.getPendingUpdateVersion(context))

        // Save an active session as a logged-in user would have before updating
        val session = com.example.util.PersistedSession(
            uid = "uid_persist_test",
            email = "ana@example.com",
            displayName = "Ana Pérez",
            photoUrl = null,
            isGoogleUser = true,
            hasPasswordProvider = false
        )
        com.example.util.AppUpdateManager.saveActiveSession(context, session)
        assertEquals(session, com.example.util.AppUpdateManager.loadActiveSession(context))

        // Upgrade from versionCode 1 -> 2 detects upgrade once and persists pending banner
        assertTrue(
            com.example.util.AppUpdateManager.checkAndNotifyAppUpdate(
                context = context,
                currentVersionCode = 2,
                currentVersionName = "1.0.1"
            )
        )
        assertEquals("1.0.1", com.example.util.AppUpdateManager.getPendingUpdateVersion(context))

        // Re-running on the same version does NOT duplicate the notification
        assertFalse(
            com.example.util.AppUpdateManager.checkAndNotifyAppUpdate(
                context = context,
                currentVersionCode = 2,
                currentVersionName = "1.0.1"
            )
        )

        // Session stays intact across the simulated upgrade
        assertEquals("uid_persist_test", com.example.util.AppUpdateManager.loadActiveSession(context)?.uid)

        // BroadcastReceiver handles MY_PACKAGE_REPLACED for a newer version without crashing
        prefs.edit().putInt("last_seen_version_code", 1).remove("pending_update_banner_version").commit()
        com.example.util.AppUpdatedReceiver().onReceive(
            context,
            android.content.Intent(android.content.Intent.ACTION_MY_PACKAGE_REPLACED)
        )
        assertEquals(BuildConfig.VERSION_NAME, com.example.util.AppUpdateManager.getPendingUpdateVersion(context))

        // BiometricLockScreen renders the update notice message while keeping fingerprint unlock ready
        composeRule.setContent {
            IdgitalTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                CompositionLocalProvider(LocalAppStrings provides AppLanguage.ES.strings()) {
                    com.example.ui.screens.BiometricLockScreen(
                        userEmail = session.email,
                        userDisplayName = session.displayName,
                        profile = null,
                        updateNoticeMessage = com.example.util.AppUpdateManager.DEFAULT_UPDATE_BODY_ES,
                        onUnlocked = {},
                        onCreatePin = {},
                        onSignOut = {}
                    )
                }
            }
        }
        composeRule.onNodeWithTag("lock_screen_update_banner").assertIsDisplayed()
        composeRule.onNodeWithText("La app ha sido actualizada a la versión más reciente.").assertIsDisplayed()
        composeRule.onNodeWithTag("fingerprint_orb_button").assertIsDisplayed()

        // Explicit sign-out clears cached session cleanly
        com.example.util.AppUpdateManager.clearActiveSession(context)
        assertEquals(null, com.example.util.AppUpdateManager.loadActiveSession(context))
        com.example.util.AppUpdateManager.clearPendingUpdateNotice(context)
        assertEquals(null, com.example.util.AppUpdateManager.getPendingUpdateVersion(context))
    }

    @Test
    fun kycEligibility_requiresCedulaWithReadablePhotoAndRif() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tempCedulaImg = File(context.cacheDir, "kyc_test_cedula.png")
        val bmp = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(android.graphics.Color.LTGRAY)
        FileOutputStream(tempCedulaImg).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }

        val cedulaNoPhoto = DigitalDocument(
            id = "doc_c1",
            title = "Cédula de Identidad",
            category = DocumentCategory.CEDULA.name,
            documentNumber = "V-18765432",
            holderName = "Ana Pérez",
            issuer = "SAIME",
            updatedAt = 200L
        )
        val cedulaWithPhoto = cedulaNoPhoto.copy(
            id = "doc_c2",
            attachmentUri = Uri.fromFile(tempCedulaImg).toString(),
            attachmentMimeType = "image/png",
            updatedAt = 100L
        )
        val rifDoc = DigitalDocument(
            id = "doc_r1",
            title = "Registro de Información Fiscal",
            category = DocumentCategory.RIF.name,
            documentNumber = "V-18765432-0",
            holderName = "Ana Pérez",
            issuer = "SENIAT",
            updatedAt = 150L
        )

        // Missing both
        val empty = com.example.data.kyc.evaluateKycEligibility(emptyList())
        assertFalse(empty.hasCedula)
        assertFalse(empty.hasRif)
        assertFalse(empty.canStartFaceCheck)
        assertEquals(0, empty.completedPrerequisites)

        // Cedula without attachment + RIF -> blocked
        val noPhoto = com.example.data.kyc.evaluateKycEligibility(listOf(cedulaNoPhoto, rifDoc))
        assertTrue(noPhoto.hasCedula)
        assertFalse(noPhoto.cedulaHasReadablePhoto)
        assertTrue(noPhoto.hasRif)
        assertFalse(noPhoto.canStartFaceCheck)
        assertEquals(1, noPhoto.completedPrerequisites)

        // Prefers Cedula with readable photo even if another Cedula record is newer
        val ready = com.example.data.kyc.evaluateKycEligibility(listOf(cedulaNoPhoto, cedulaWithPhoto, rifDoc))
        assertTrue(ready.hasCedula)
        assertTrue(ready.cedulaHasReadablePhoto)
        assertTrue(ready.hasRif)
        assertTrue(ready.canStartFaceCheck)
        assertEquals("doc_c2", ready.cedulaDoc?.id)
        assertEquals(2, ready.completedPrerequisites)

        // Missing RIF even with valid Cedula photo -> blocked
        val missingRif = com.example.data.kyc.evaluateKycEligibility(listOf(cedulaWithPhoto))
        assertTrue(missingRif.cedulaHasReadablePhoto)
        assertFalse(missingRif.hasRif)
        assertFalse(missingRif.canStartFaceCheck)

        tempCedulaImg.delete()
    }

    @Test
    fun kycFaceDecision_enforcesAllVerificationChecks() {
        val passed = com.example.data.ai.KycFaceVerifierService.evaluateFaceMatchDecision(
            facesMatch = true,
            confidenceScore = 91,
            cedulaFaceVisible = true,
            selfieFaceVisible = true,
            livenessOk = true,
            summary = "Coincidencia clara.",
            failureReason = "unused"
        )
        assertTrue(passed.matched)
        assertEquals(91, passed.confidenceScore)
        assertEquals("", passed.failureReason)

        val lowConfidence = com.example.data.ai.KycFaceVerifierService.evaluateFaceMatchDecision(
            facesMatch = true,
            confidenceScore = 58,
            cedulaFaceVisible = true,
            selfieFaceVisible = true,
            livenessOk = true,
            summary = "Baja confianza.",
            failureReason = "Foto borrosa"
        )
        assertFalse(lowConfidence.matched)
        assertEquals("Foto borrosa", lowConfidence.failureReason)

        val failedLiveness = com.example.data.ai.KycFaceVerifierService.evaluateFaceMatchDecision(
            facesMatch = true,
            confidenceScore = 95,
            cedulaFaceVisible = true,
            selfieFaceVisible = true,
            livenessOk = false,
            summary = "Parece foto de pantalla.",
            failureReason = "Usa una selfie real"
        )
        assertFalse(failedLiveness.matched)

        val missingCedulaFace = com.example.data.ai.KycFaceVerifierService.evaluateFaceMatchDecision(
            facesMatch = true,
            confidenceScore = 88,
            cedulaFaceVisible = false,
            selfieFaceVisible = true,
            livenessOk = true,
            summary = "Sin retrato en cédula.",
            failureReason = "Adjunta una cédula más clara"
        )
        assertFalse(missingCedulaFace.matched)
    }

    @Test
    fun kycStore_isolatesPerUserAndPersistsRecord() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        com.example.data.kyc.KycStore.clear(context, "uid_kyc_a")
        com.example.data.kyc.KycStore.clear(context, "uid_kyc_b")

        val record = com.example.data.kyc.KycRecord(
            status = com.example.data.kyc.KycStatus.VERIFIED,
            verifiedAt = 1_700_000_000_000L,
            confidenceScore = 93,
            cedulaDocId = "c_1",
            rifDocId = "r_1",
            cedulaNumber = "V-20111222",
            rifNumber = "V-20111222-3",
            holderName = "Carlos Gómez",
            summary = "Identidad confirmada"
        )
        com.example.data.kyc.KycStore.save(context, "uid_kyc_a", record)

        val loadedA = com.example.data.kyc.KycStore.load(context, "uid_kyc_a")
        val loadedB = com.example.data.kyc.KycStore.load(context, "uid_kyc_b")

        assertTrue(loadedA.isVerified)
        assertEquals(93, loadedA.confidenceScore)
        assertEquals("V-20111222", loadedA.cedulaNumber)
        assertEquals("Carlos Gómez", loadedA.holderName)
        assertFalse(loadedB.isVerified)

        com.example.data.kyc.KycStore.clear(context, "uid_kyc_a")
        assertFalse(com.example.data.kyc.KycStore.load(context, "uid_kyc_a").isVerified)
    }

    @Test
    fun kycScreen_blocksFaceStepWhenMissingDocsAndAdvancesWhenReady() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tempCedulaImg = File(context.cacheDir, "kyc_ui_cedula.png")
        val bmp = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(android.graphics.Color.DKGRAY)
        FileOutputStream(tempCedulaImg).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }

        val docsState = androidx.compose.runtime.mutableStateOf<List<DigitalDocument>>(emptyList())
        composeRule.setContent {
            IdgitalTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                CompositionLocalProvider(LocalAppStrings provides AppLanguage.ES.strings()) {
                    com.example.ui.screens.KycVerificationScreen(
                        documents = docsState.value,
                        currentRecord = com.example.data.kyc.KycRecord(),
                        isSpanish = true,
                        onKycUpdated = {},
                        onNavigateToDocuments = {},
                        onBack = {}
                    )
                }
            }
        }

        // With no documents, proceed button is disabled and both CTAs are shown
        composeRule.onNodeWithTag("kyc_add_cedula_button").assertExists()
        composeRule.onNodeWithTag("kyc_add_rif_button").assertExists()
        composeRule.onNode(
            androidx.compose.ui.test.hasTestTag("kyc_proceed_to_face_button") and
                androidx.compose.ui.test.isNotEnabled()
        ).assertExists()

        // Once both Cédula (with readable photo) and RIF are loaded, proceed advances to facial check
        composeRule.runOnIdle {
            docsState.value = listOf(
                DigitalDocument(
                    id = "c_ready",
                    title = "Cédula de Identidad",
                    category = DocumentCategory.CEDULA.name,
                    documentNumber = "V-19123456",
                    holderName = "María Silva",
                    issuer = "SAIME",
                    attachmentUri = Uri.fromFile(tempCedulaImg).toString(),
                    attachmentMimeType = "image/png"
                ),
                DigitalDocument(
                    id = "r_ready",
                    title = "Registro de Información Fiscal",
                    category = DocumentCategory.RIF.name,
                    documentNumber = "V-19123456-8",
                    holderName = "María Silva",
                    issuer = "SENIAT"
                )
            )
        }
        composeRule.waitUntil(timeoutMillis = 3_000) {
            composeRule.onAllNodes(
                androidx.compose.ui.test.hasTestTag("kyc_proceed_to_face_button") and
                    androidx.compose.ui.test.isEnabled()
            ).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNode(
            androidx.compose.ui.test.hasTestTag("kyc_proceed_to_face_button") and
                androidx.compose.ui.test.isEnabled()
        ).performScrollTo().performClick()
        composeRule.mainClock.advanceTimeBy(400)

        composeRule.onNodeWithTag("kyc_take_selfie_button").assertExists()
        composeRule.onNodeWithTag("kyc_verify_face_button").assertExists()

        tempCedulaImg.delete()
    }

    @Test
    fun kycScreen_verifiedStateDisplaysBadgeAndHolderInfo() {
        val verified = com.example.data.kyc.KycRecord(
            status = com.example.data.kyc.KycStatus.VERIFIED,
            verifiedAt = 1_700_000_000_000L,
            confidenceScore = 96,
            cedulaDocId = "c_1",
            rifDocId = "r_1",
            cedulaNumber = "V-18000111",
            rifNumber = "V-18000111-2",
            holderName = "Luis Herrera",
            summary = "Tu rostro coincide con tu Cédula."
        )
        composeRule.setContent {
            IdgitalTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                CompositionLocalProvider(LocalAppStrings provides AppLanguage.ES.strings()) {
                    com.example.ui.screens.KycVerificationScreen(
                        documents = emptyList(),
                        currentRecord = verified,
                        isSpanish = true,
                        onKycUpdated = {},
                        onNavigateToDocuments = {},
                        onBack = {}
                    )
                }
            }
        }
        composeRule.onNodeWithTag("kyc_verified_card").assertIsDisplayed()
        composeRule.onNodeWithText("Coincidencia visual confirmada").assertIsDisplayed()
        composeRule.onNodeWithText("El usuario completó el KYC de iDve.").assertIsDisplayed()
        composeRule.onNodeWithText("Coincidencia: 96%").assertDoesNotExist()
        composeRule.onNodeWithText("Luis Herrera").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("V-18000111").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("V-18000111-2").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun kycStrings_containNoCloudWording() {
        val es = AppLanguage.ES.strings().kyc
        val en = AppLanguage.EN.strings().kyc
        val allTexts = listOf(
            es.title, es.subtitle, es.privacyNote, es.homeCardSubtitleVerified,
            es.homeCardSubtitleReady, es.homeCardSubtitlePending, es.reqCedulaMissingPhoto,
            en.title, en.subtitle, en.privacyNote, en.homeCardSubtitleVerified,
            en.homeCardSubtitleReady, en.homeCardSubtitlePending, en.reqCedulaMissingPhoto
        )
        for (text in allTexts) {
            assertFalse("Unexpected cloud wording in '$text'", text.contains("nube", ignoreCase = true))
            assertFalse("Unexpected cloud wording in '$text'", text.contains("cloud", ignoreCase = true))
        }
    }

    @Test
    fun vaultCrypto_encryptsRoundTripsRejectsTamperAndMigratesLegacyFiles() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val attachmentsDir = File(context.filesDir, "attachments").apply { mkdirs() }

        // 1. Byte-level AES-256-GCM round trip + tamper detection
        val secret = "V-18765432-CEDULA-SECRET".toByteArray(Charsets.UTF_8)
        val encrypted = com.example.util.VaultCrypto.encryptBytes(secret)
        assertTrue(com.example.util.VaultCrypto.hasEncryptedHeader(encrypted))
        assertFalse(String(encrypted, Charsets.ISO_8859_1).contains("18765432"))
        assertEquals(
            "V-18765432-CEDULA-SECRET",
            String(com.example.util.VaultCrypto.decryptBytes(encrypted), Charsets.UTF_8)
        )
        val tampered = encrypted.copyOf()
        tampered[tampered.size - 1] = (tampered[tampered.size - 1].toInt() xor 0xFF).toByte()
        var threwOnTamper = false
        try {
            com.example.util.VaultCrypto.decryptBytes(tampered)
        } catch (_: Exception) {
            threwOnTamper = true
        }
        assertTrue("Tampered AES-GCM payload must fail authentication", threwOnTamper)

        // 2. Legacy plaintext file auto-migrates in place on read
        val legacyFile = File(attachmentsDir, "legacy_test.bin")
        val legacyBytes = "%PDF-1.4\nTEST_LEGACY_DATA".toByteArray(Charsets.UTF_8)
        legacyFile.writeBytes(legacyBytes)
        assertFalse(com.example.util.VaultCrypto.isEncryptedFile(legacyFile))

        val readBack = AttachmentStorageHelper.openSourceStream(context, Uri.fromFile(legacyFile))?.use { it.readBytes() }
        assertEquals(String(legacyBytes, Charsets.UTF_8), readBack?.let { String(it, Charsets.UTF_8) })
        assertTrue("Legacy attachment should be transparently encrypted in place", com.example.util.VaultCrypto.isEncryptedFile(legacyFile))
        legacyFile.delete()
    }

    @Test
    fun kycStoreAndPersistedSession_encryptAtRestAndFailClosedOnTamper() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val uid = "uid_crypto_test"
        val record = com.example.data.kyc.KycRecord(
            status = com.example.data.kyc.KycStatus.VERIFIED,
            verifiedAt = 1_700_000_000_000L,
            confidenceScore = 92,
            cedulaNumber = "V-12345678"
        )
        com.example.data.kyc.KycStore.save(context, uid, record)
        val rawKyc = context.getSharedPreferences("idve_kyc_prefs", Context.MODE_PRIVATE)
            .getString("kyc_${uid}_payload", null)
        assertNotNull(rawKyc)
        assertTrue(com.example.util.VaultCrypto.isEncryptedString(rawKyc))
        assertFalse(rawKyc!!.contains("12345678"))
        assertEquals(com.example.data.kyc.KycStatus.VERIFIED, com.example.data.kyc.KycStore.load(context, uid).status)

        // Tampering with encrypted payload must fail closed to NOT_STARTED
        context.getSharedPreferences("idve_kyc_prefs", Context.MODE_PRIVATE)
            .edit().putString("kyc_${uid}_payload", "enc1:AAAA_TAMPERED_PAYLOAD").apply()
        assertEquals(
            com.example.data.kyc.KycStatus.NOT_STARTED,
            com.example.data.kyc.KycStore.load(context, uid).status
        )
        com.example.data.kyc.KycStore.clear(context, uid)

        // PersistedSession encryption
        val session = com.example.util.PersistedSession(
            uid = "u_99",
            email = "privado@ejemplo.com",
            displayName = "Titular Prueba",
            photoUrl = null,
            isGoogleUser = true,
            hasPasswordProvider = false
        )
        com.example.util.AppUpdateManager.saveActiveSession(context, session)
        val rawEmail = context.getSharedPreferences("idve_app_state", Context.MODE_PRIVATE)
            .getString("session_email", null)
        assertTrue(com.example.util.VaultCrypto.isEncryptedString(rawEmail))
        assertEquals("privado@ejemplo.com", com.example.util.AppUpdateManager.loadActiveSession(context)?.email)
        com.example.util.AppUpdateManager.clearActiveSession(context)
    }

    @Test
    fun pinSecurity_usesPbkdf2RehashesLegacyAndLocksOutBruteForce() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val salt = com.example.util.BiometricHelper.generateSalt()
        val strongHash = com.example.util.BiometricHelper.hashPin("4829", salt)
        assertTrue(strongHash.startsWith("pbkdf2$"))
        assertFalse(com.example.util.BiometricHelper.needsPinRehash(strongHash))
        assertTrue(com.example.util.BiometricHelper.verifyPin("4829", salt, strongHash))
        assertFalse(com.example.util.BiometricHelper.verifyPin("0000", salt, strongHash))

        // Legacy SHA-256 hash remains verifiable and flags rehash
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        val legacyHash = digest.digest("$salt:1234:idgital".toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        assertTrue(com.example.util.BiometricHelper.needsPinRehash(legacyHash))
        assertTrue(com.example.util.BiometricHelper.verifyPin("1234", salt, legacyHash))

        // Brute-force lockout after 5 failures
        com.example.util.PinAttemptGuard.reset(context)
        val base = 10_000_000L
        repeat(4) { assertEquals(0, com.example.util.PinAttemptGuard.recordFailure(context, base)) }
        val lockSec = com.example.util.PinAttemptGuard.recordFailure(context, base)
        assertTrue("Expected lockout after 5th failure, got $lockSec", lockSec >= 30)
        assertTrue(com.example.util.PinAttemptGuard.remainingLockoutSeconds(context, base + 5_000L) > 0)
        com.example.util.PinAttemptGuard.reset(context)
        assertEquals(0, com.example.util.PinAttemptGuard.remainingLockoutSeconds(context, base + 5_000L))
    }

    @Test
    fun legalPoliciesV2026_2AndConsentStore_discloseGeminiAndNoOfficialConnections() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("2026.2", com.example.data.legal.LegalPolicies.CURRENT_VERSION)

        val esText = com.example.data.legal.LegalPolicies.all(AppLanguage.ES)
            .flatMap { it.sections }.joinToString(" ") { it.heading + " " + it.body }
        assertTrue(esText.contains("Google Gemini"))
        assertTrue(esText.contains("SAIME"))
        assertTrue(esText.contains("AES-256-GCM"))
        assertTrue(esText.contains("PBKDF2-HMAC-SHA256"))
        assertTrue(esText.contains("ve.dolarapi.com"))
        assertTrue(esText.contains("rates.dolarvzla.com"))
        assertTrue(esText.contains("dolarbeta.com"))

        com.example.data.legal.AiPrivacyConsentStore.revokeAll(context)
        assertFalse(com.example.data.legal.AiPrivacyConsentStore.hasConsented(context, com.example.data.legal.AiConsentPurpose.DOCUMENT_SCAN))
        com.example.data.legal.AiPrivacyConsentStore.recordConsent(context, com.example.data.legal.AiConsentPurpose.DOCUMENT_SCAN)
        assertTrue(com.example.data.legal.AiPrivacyConsentStore.hasConsented(context, com.example.data.legal.AiConsentPurpose.DOCUMENT_SCAN))
        com.example.data.legal.AiPrivacyConsentStore.revokeAll(context)
        assertFalse(com.example.data.legal.AiPrivacyConsentStore.hasConsented(context, com.example.data.legal.AiConsentPurpose.DOCUMENT_SCAN))
    }

    @Test
    fun bcvRateServiceParsers_parseAllSourcesAndRejectInvalidValues() {
        val dolarApiUsd = """{"moneda":"USD","fuente":"oficial","compra":null,"venta":null,"promedio":950.6469,"fechaActualizacion":"2026-12-30T00:00:00-04:00"}"""
        val dolarApiEur = """{"moneda":"EUR","fuente":"oficial","compra":null,"venta":null,"promedio":1014.4258,"fechaActualizacion":"2026-12-30T00:00:00-04:00"}"""
        val fromDolarApi = com.example.data.network.BcvRateService.parseDolarApi(dolarApiUsd, dolarApiEur)
        assertNotNull(fromDolarApi)
        assertEquals(950.6469, fromDolarApi!!.usdToVes, 0.0001)
        assertEquals(1014.4258, fromDolarApi.eurToVes, 0.0001)
        assertEquals("2026-12-30", fromDolarApi.lastUpdatedLabel)
        assertTrue(fromDolarApi.isLive)

        val fromDolarApiFallbackEur = com.example.data.network.BcvRateService.parseDolarApi(dolarApiUsd, null)
        assertNotNull(fromDolarApiFallbackEur)
        assertEquals(950.6469 * 1.07, fromDolarApiFallbackEur!!.eurToVes, 0.01)

        assertNull(com.example.data.network.BcvRateService.parseDolarApi("""{"promedio":0}""", null))
        assertNull(com.example.data.network.BcvRateService.parseDolarApi("""{"promedio":null}""", null))

        val dolarVzla = """{"current":{"date":"2026-12-30","usd":950.6469,"eur":1014.4258}}"""
        val fromDolarVzla = com.example.data.network.BcvRateService.parseDolarVzla(dolarVzla)
        assertNotNull(fromDolarVzla)
        assertEquals(950.6469, fromDolarVzla!!.usdToVes, 0.0001)
        assertEquals(1014.4258, fromDolarVzla.eurToVes, 0.0001)
        assertEquals("2026-12-30", fromDolarVzla.lastUpdatedLabel)
        assertNull(com.example.data.network.BcvRateService.parseDolarVzla("""{}"""))

        val dolarBeta = """{"updated_at":"2026-12-30T11:30:42-04:00","usd":{"bcv":{"price":950.6469,"fecha_valor":"2026-12-30"}},"eur":{"bcv":{"price":1014.4258}}}"""
        val fromDolarBeta = com.example.data.network.BcvRateService.parseDolarBeta(dolarBeta)
        assertNotNull(fromDolarBeta)
        assertEquals(950.6469, fromDolarBeta!!.usdToVes, 0.0001)
        assertEquals(1014.4258, fromDolarBeta.eurToVes, 0.0001)
        assertEquals("2026-12-30", fromDolarBeta.lastUpdatedLabel)
        assertNull(com.example.data.network.BcvRateService.parseDolarBeta("""{"usd":{"bcv":{"price":-5}}}"""))
    }

    @Test
    fun bcvRateCache_persistsLastKnownRateAndIgnoresInvalidValues() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cache = com.example.data.network.BcvRateCache(context)
        val live = com.example.data.network.BcvRates(
            usdToVes = 950.65,
            eurToVes = 1014.43,
            lastUpdatedLabel = "2026-12-30",
            isLive = true,
        )
        cache.save(live, savedAtMillis = 12345L)
        val restored = cache.load()
        assertNotNull(restored)
        assertEquals(950.65, restored!!.rates.usdToVes, 0.001)
        assertEquals(1014.43, restored.rates.eurToVes, 0.001)
        assertEquals("2026-12-30", restored.rates.lastUpdatedLabel)
        assertFalse(restored.rates.isLive)
        assertEquals(12345L, restored.savedAtMillis)

        // Invalid values must not overwrite a valid cached rate
        cache.save(live.copy(usdToVes = 0.0))
        cache.save(live.copy(usdToVes = Double.NaN))
        assertEquals(950.65, cache.load()!!.rates.usdToVes, 0.001)
    }

    @Test
    fun pushNotificationManager_sanitizesPayloadsAndRespectsTopicPreferences() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        val esText = com.example.data.legal.LegalPolicies.all(AppLanguage.ES)
            .flatMap { it.sections }.joinToString(" ") { it.heading + " " + it.body }
        assertTrue(esText.contains("Firebase Messaging"))

        assertEquals("Hola iDve", com.example.util.PushNotificationManager.sanitizeText("  Hola\u0000 iDve  ", 80))
        assertEquals(80, com.example.util.PushNotificationManager.sanitizeText("a".repeat(120), 80).length)
        assertEquals("PAYMENTS", com.example.util.PushNotificationManager.sanitizeDestination(" payments "))
        assertNull(com.example.util.PushNotificationManager.sanitizeDestination("UNKNOWN_SCREEN"))
        assertNull(com.example.util.PushNotificationManager.sanitizeDestination("javascript:alert(1)"))

        assertTrue(com.example.util.PushNotificationManager.isPromoType("promo"))
        assertTrue(com.example.util.PushNotificationManager.isPromoType("Promocion"))
        assertFalse(com.example.util.PushNotificationManager.isPromoType("aviso"))

        com.example.util.PushNotificationManager.setAnnouncementsEnabled(context, true)
        com.example.util.PushNotificationManager.setPromotionsEnabled(context, false)
        assertTrue(com.example.util.PushNotificationManager.shouldDisplayMessage(context, "aviso"))
        assertFalse(com.example.util.PushNotificationManager.shouldDisplayMessage(context, "promo"))

        com.example.util.PushNotificationManager.setAnnouncementsEnabled(context, false)
        com.example.util.PushNotificationManager.setPromotionsEnabled(context, true)
        assertFalse(com.example.util.PushNotificationManager.shouldDisplayMessage(context, null))
        assertTrue(com.example.util.PushNotificationManager.shouldDisplayMessage(context, "promo"))

        // Restore defaults
        com.example.util.PushNotificationManager.setAnnouncementsEnabled(context, true)
        com.example.util.PushNotificationManager.setPromotionsEnabled(context, true)
    }

    @Test
    fun kycLoadDocumentBitmap_decodesEncryptedVaultedAttachment() = kotlinx.coroutines.runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sourceBitmap = android.graphics.Bitmap.createBitmap(120, 80, android.graphics.Bitmap.Config.ARGB_8888)
        sourceBitmap.eraseColor(android.graphics.Color.BLUE)
        val tempFile = File(context.cacheDir, "kyc_cedula_source.png")
        tempFile.outputStream().use { out ->
            sourceBitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
        }
        try {
            val persisted = com.example.util.AttachmentStorageHelper.persistAttachmentLocally(
                context = context,
                sourceUri = android.net.Uri.fromFile(tempFile),
                displayName = "cedula_test.png",
                mimeType = "image/png"
            )
            assertNotNull(persisted)
            val savedFile = com.example.util.AttachmentStorageHelper.resolveLocalFile(android.net.Uri.parse(persisted!!.uri))
            assertNotNull(savedFile)
            assertTrue(com.example.util.VaultCrypto.isEncryptedFile(savedFile!!))

            val decoded = com.example.data.ai.KycFaceVerifierService.loadDocumentBitmap(
                context = context,
                attachmentUri = persisted.uri,
                mimeType = persisted.mimeType
            )
            assertNotNull("Expected KYC to decrypt and decode vaulted Cédula image", decoded)
            assertEquals(120, decoded!!.width)
            assertEquals(80, decoded.height)

            savedFile.delete()
            decoded.recycle()
        } finally {
            tempFile.delete()
            sourceBitmap.recycle()
        }
    }

    @Test
    fun urlSanitization_rejectsInsecureSchemes() {
        assertEquals("", com.example.data.model.sanitizeHttpsUrl("javascript:alert(1)"))
        assertEquals("", com.example.data.model.sanitizeHttpsUrl("http://example.com"))
        assertEquals("https://example.com/verify", com.example.data.model.sanitizeHttpsUrl("https://example.com/verify"))
    }

    @Test
    fun sanitizeDisplayName_trimsCollapsesWhitespaceStripsControlCharsAndCapsLength() {
        assertEquals("Ana María Pérez", com.example.data.firebase.sanitizeDisplayName("  Ana\u0000  María\nPérez  "))
        assertEquals("", com.example.data.firebase.sanitizeDisplayName("   \u0007\t  "))
        assertEquals(60, com.example.data.firebase.sanitizeDisplayName("A".repeat(80)).length)
    }

    @Test
    fun settingsScreen_editNameButtonOpensDialogValidatesAndSubmits() {
        var submittedName: String? = null
        composeRule.setContent {
            IdgitalTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                CompositionLocalProvider(LocalAppStrings provides AppLanguage.ES.strings()) {
                    com.example.ui.screens.SettingsScreen(
                        userId = "u_edit_name",
                        userEmail = "usuario@ejemplo.com",
                        userDisplayName = "usuario",
                        userPhotoUrl = null,
                        isGoogleUser = false,
                        hasPasswordProvider = true,
                        profile = null,
                        bcvRates = com.example.data.network.BcvRates(64.5, 69.0, "Ref.", false),
                        onUpdateTheme = {},
                        onUpdateLanguage = {},
                        onUpdateBooleanSetting = { _, _ -> },
                        onUpdateManualRates = { _, _ -> },
                        onCreateOrChangePin = {},
                        onRemovePin = {},
                        onSignOut = {},
                        onShowMessage = {},
                        onUpdateDisplayName = { submittedName = it }
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_edit_name_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_name_input").performTextClearance()
        composeRule.onNodeWithTag("settings_name_input").performTextInput("A")
        composeRule.onNodeWithTag("settings_save_name_button").performClick()
        composeRule.waitForIdle()
        assertNull(submittedName)
        composeRule.onNodeWithText(AppLanguage.ES.strings().editNameInvalidError).assertIsDisplayed()

        composeRule.onNodeWithTag("settings_name_input").performTextClearance()
        composeRule.onNodeWithTag("settings_name_input").performTextInput("  Carlos   Mendoza ")
        composeRule.onNodeWithTag("settings_save_name_button").performClick()
        composeRule.waitForIdle()
        assertEquals("Carlos Mendoza", submittedName)
    }

    @Test
    fun appCheckFailureMapper_detectsAndLocalizesPreservingDiagnostic() {
        val appCheckErr = IllegalStateException("Firebase App Check token is invalid.")
        assertTrue(com.example.util.isAppCheckFailure(appCheckErr))
        val mappedEs = com.example.util.mapAiFailure(appCheckErr, isSpanish = true)
        assertTrue(mappedEs.message!!.contains("Firebase App Check token is invalid"))
        assertTrue(mappedEs.message!!.contains("manualmente"))
        assertEquals(appCheckErr, mappedEs.cause)

        val mappedEn = com.example.util.mapAiFailure(appCheckErr, isSpanish = false)
        assertTrue(mappedEn.message!!.contains("Security verification failed"))

        val otherErr = IllegalArgumentException("Network timeout")
        assertFalse(com.example.util.isAppCheckFailure(otherErr))
        assertTrue(com.example.util.mapAiFailure(otherErr, isSpanish = true) === otherErr)
    }

    @Test
    fun shareHelper_formatsPagoMovilAsDigitsOnlyForBankPaste() {
        val pagoMovil = com.example.data.model.PaymentMethod(
            id = "pm_1",
            alias = "Mercantil Personal",
            methodType = com.example.data.model.PaymentMethodType.PAGO_MOVIL.name,
            bankCode = "0105",
            bankName = "Mercantil",
            phoneNumber = "0414-123-4567",
            taxId = "V-18.765.432",
            holderName = "Ana Pérez"
        )
        assertEquals(
            "0105\n18765432\n04141234567\n125.50",
            com.example.util.ShareHelper.formatPaymentMethodText(pagoMovil, amountVes = 125.5)
        )
        assertEquals(
            "0105\n18765432\n04141234567",
            com.example.util.ShareHelper.formatPaymentMethodText(pagoMovil, amountVes = null)
        )
        assertEquals("18765432", com.example.util.ShareHelper.digitsOnly("V-18.765.432"))
        assertEquals("401234567", com.example.util.ShareHelper.digitsOnly("J-40123456-7"))
        assertEquals(
            "PAGAR 0105 04141234567 V18765432 125,50",
            com.example.util.ShareHelper.formatBankSmsCommand(pagoMovil.copy(taxId = "V-18765432"), 125.5)
        )

        val transfer = pagoMovil.copy(
            methodType = com.example.data.model.PaymentMethodType.TRANSFERENCIA.name,
            accountNumber = "0105-0011-22-0012345678"
        )
        val transferText = com.example.util.ShareHelper.formatPaymentMethodText(transfer, amountVes = 200.0)
        assertTrue(transferText.contains("Transferencia"))
        assertTrue(transferText.contains("01050011220012345678"))
        assertTrue(transferText.contains("Ana Pérez"))
        assertTrue(transferText.contains("200.00"))
    }

    @Test
    fun foreignCedula_extractsNormalizesAndDisplaysCountryOfOrigin() {
        val rawNotes = "Nacimiento: 1969-10-23 · Estado civil: SOLTERO · Condición: TRANSEÚNTE · Nacionalidad: ESPAÑA"
        val doc = DigitalDocument(
            id = "ced_ext_1",
            title = "Cédula de Identidad",
            category = DocumentCategory.CEDULA.name,
            documentNumber = "E-84613298",
            holderName = "Asier Guridi Zaloña",
            issuer = "SAIME",
            issueDate = "2023-04-10",
            expiryDate = "2024-04",
            notes = rawNotes,
            locked = false
        )
        assertTrue(doc.isForeignCedula)
        assertEquals("España", doc.countryOfOrigin)
        assertEquals("España", com.example.data.model.resolveUserCountryOfOrigin(listOf(doc)))
        assertEquals("", com.example.data.model.normalizeCountryOfOrigin("VENEZOLANA"))
        assertEquals(
            "Condición: TRANSEÚNTE · Nacionalidad: Colombia",
            com.example.data.model.upsertCountryOfOriginInNotes("Condición: TRANSEÚNTE · Nacionalidad: ESPAÑA", "COLOMBIA")
        )
        val venezuelanDoc = doc.copy(id = "ced_v_1", documentNumber = "V-18765432")
        assertFalse(venezuelanDoc.isForeignCedula)
        assertEquals("", venezuelanDoc.countryOfOrigin)

        val shared = com.example.util.ShareHelper.formatDocumentVerificationText(doc)
        assertTrue(shared.contains("País de procedencia: España"))

        composeRule.setContent {
            IdgitalTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                CompositionLocalProvider(LocalAppStrings provides AppLanguage.ES.strings()) {
                    DocumentCredentialCard(document = doc, onClick = {})
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("document_origin_country_badge_ced_ext_1", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Extranjero · España", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun documentCrop_centeredAspectAndClampMatchCedulaId1Proportions() {
        val id1 = com.example.util.DocumentImageProcessor.CEDULA_ASPECT_RATIO

        // Landscape photo (4:3)
        val landscapeRect = com.example.util.DocumentImageProcessor.centeredAspectCrop(
            sourceWidth = 1600,
            sourceHeight = 1200,
            targetAspect = id1,
            fillFraction = 0.90f
        )
        val lPx = com.example.util.DocumentImageProcessor.cropRectToPixelBounds(landscapeRect, 1600, 1200)
        val lRatio = lPx.width().toFloat() / lPx.height().toFloat()
        assertTrue("Landscape crop ratio was $lRatio", kotlin.math.abs(lRatio - id1) < 0.03f)

        // Portrait photo (9:16) still crops upright to horizontal ID-1 card dimensions
        val portraitRect = com.example.util.DocumentImageProcessor.centeredAspectCrop(
            sourceWidth = 1080,
            sourceHeight = 1920,
            targetAspect = id1,
            fillFraction = 0.90f
        )
        val pPx = com.example.util.DocumentImageProcessor.cropRectToPixelBounds(portraitRect, 1080, 1920)
        val pRatio = pPx.width().toFloat() / pPx.height().toFloat()
        assertTrue("Portrait crop ratio was $pRatio", kotlin.math.abs(pRatio - id1) < 0.03f)

        // Clamping out-of-range / inverted coordinates
        val clamped = com.example.util.DocumentImageProcessor.clampNormalizedCrop(
            com.example.util.NormalizedCropRect(0.95f, -0.2f, 0.96f, 1.4f),
            minSize = 0.15f
        )
        assertTrue(clamped.left >= 0f && clamped.top >= 0f && clamped.right <= 1f && clamped.bottom <= 1f)
        assertTrue(clamped.width >= 0.149f && clamped.height >= 0.149f)

        // Moving preserves size and stays within [0, 1]
        val moved = com.example.util.DocumentImageProcessor.moveCropRect(landscapeRect, 5f, -5f)
        assertEquals(1f, moved.right, 0.001f)
        assertEquals(0f, moved.top, 0.001f)
        assertEquals(landscapeRect.width, moved.width, 0.001f)
        assertEquals(landscapeRect.height, moved.height, 0.001f)

        // Resizing locked to ID-1 ratio preserves card proportions
        val resizedLocked = com.example.util.DocumentImageProcessor.resizeCropRect(
            current = landscapeRect,
            corner = com.example.util.CropCorner.BOTTOM_RIGHT,
            newXNorm = 0.80f,
            newYNorm = 0.95f,
            sourceWidth = 1600,
            sourceHeight = 1200,
            lockedAspect = id1
        )
        val rPx = com.example.util.DocumentImageProcessor.cropRectToPixelBounds(resizedLocked, 1600, 1200)
        val rRatio = rPx.width().toFloat() / rPx.height().toFloat()
        assertTrue("Locked resize ratio was $rRatio", kotlin.math.abs(rRatio - id1) < 0.03f)

        // Free-form resize moves corners independently
        val resizedFree = com.example.util.DocumentImageProcessor.resizeCropRect(
            current = com.example.util.NormalizedCropRect(0.2f, 0.2f, 0.8f, 0.8f),
            corner = com.example.util.CropCorner.TOP_LEFT,
            newXNorm = 0.1f,
            newYNorm = 0.3f,
            sourceWidth = 1600,
            sourceHeight = 1200,
            lockedAspect = null
        )
        assertEquals(0.1f, resizedFree.left, 0.001f)
        assertEquals(0.3f, resizedFree.top, 0.001f)
        assertEquals(0.8f, resizedFree.right, 0.001f)
        assertEquals(0.8f, resizedFree.bottom, 0.001f)

        // Fit existing arbitrary box to ID-1 ratio
        val fitted = com.example.util.DocumentImageProcessor.fitCropRectToAspect(
            current = com.example.util.NormalizedCropRect(0.25f, 0.1f, 0.75f, 0.9f),
            sourceWidth = 1200,
            sourceHeight = 1200,
            targetAspect = id1
        )
        val fPx = com.example.util.DocumentImageProcessor.cropRectToPixelBounds(fitted, 1200, 1200)
        val fRatio = fPx.width().toFloat() / fPx.height().toFloat()
        assertTrue("Fitted ratio was $fRatio", kotlin.math.abs(fRatio - id1) < 0.03f)
    }

    @Test
    fun documentCrop_cropsAndEncryptsVaultedAttachment() = kotlinx.coroutines.runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val attachmentsDir = java.io.File(context.filesDir, "attachments").apply { mkdirs() }
        val sourceFile = java.io.File(attachmentsDir, "test_cedula_src.jpg")
        val bmp = android.graphics.Bitmap.createBitmap(1000, 1000, android.graphics.Bitmap.Config.ARGB_8888)
        bmp.eraseColor(android.graphics.Color.YELLOW)
        val baos = java.io.ByteArrayOutputStream()
        assertTrue(bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, baos))
        bmp.recycle()
        com.example.util.VaultCrypto.writeEncryptedFile(sourceFile, baos.toByteArray())

        val sourceUri = android.net.Uri.fromFile(sourceFile).toString()
        val id1 = com.example.util.DocumentImageProcessor.CEDULA_ASPECT_RATIO
        val rect = com.example.util.DocumentImageProcessor.centeredAspectCrop(
            sourceWidth = 1000,
            sourceHeight = 1000,
            targetAspect = id1,
            fillFraction = 0.80f
        )

        val result = com.example.util.DocumentImageProcessor.cropSavedAttachment(
            context = context,
            attachmentUri = sourceUri,
            displayName = "mi_cedula.jpg",
            cropRect = rect,
            enhance = false
        )
        assertNotNull(result)
        val (saved, preview) = result!!
        val outFile = com.example.util.AttachmentStorageHelper.resolveLocalFile(android.net.Uri.parse(saved.uri))
        assertNotNull(outFile)
        assertTrue(outFile!!.exists())
        assertTrue(com.example.util.VaultCrypto.isEncryptedFile(outFile))
        assertTrue(saved.displayName.contains("recorte"))
        val ratio = preview.width.toFloat() / preview.height.toFloat()
        assertTrue("Cropped preview ratio was $ratio", kotlin.math.abs(ratio - id1) < 0.04f)
        assertTrue(preview.width < 1000 && preview.height < 1000)

        outFile.delete()
        sourceFile.delete()
        Unit
    }
}
