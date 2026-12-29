package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.ParcelCarrier
import com.example.data.model.ParcelShipment
import com.example.data.model.ParcelStatus
import com.example.data.model.SHIPMENT_REMINDER_INTERVALS_HOURS
import com.example.data.model.sanitizeHttpsUrl
import com.example.ui.components.CarrierLogoImage
import com.example.ui.components.ShipmentQrScannerDialog
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.i18n.ShipmentStrings
import com.example.ui.theme.IdgitalNavy
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.VerifiedEmerald
import com.example.data.ai.DocumentScannerService
import com.example.util.AppLockGuard
import com.example.util.ParsedParcelQr
import com.example.util.ShipmentLabelAnalyzer
import kotlinx.coroutines.launch

fun ParcelStatus.localizedLabel(s: ShipmentStrings): String = when (this) {
    ParcelStatus.REGISTRADO -> s.statusRegistered
    ParcelStatus.EN_TRANSITO -> s.statusInTransit
    ParcelStatus.EN_AGENCIA -> s.statusAtAgency
    ParcelStatus.ENTREGADO -> s.statusDelivered
    ParcelStatus.NOVEDAD -> s.statusIssue
}

fun ParcelCarrier.badgeColor(): Color = when (this) {
    ParcelCarrier.MRW -> Color(0xFFB91C1C)
    ParcelCarrier.ZOOM -> Color(0xFF1D4ED8)
    ParcelCarrier.TEALCA -> Color(0xFF047857)
    ParcelCarrier.DOMESA -> Color(0xFF0E7490)
    ParcelCarrier.LIBERTY_EXPRESS -> Color(0xFF4338CA)
    ParcelCarrier.OTRO -> Color(0xFF334155)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShipmentEditorBottomSheet(
    initial: ParcelShipment?,
    onDismiss: () -> Unit,
    onSave: (ParcelShipment) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val strings = LocalAppStrings.current
    val s = strings.shipments
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var carrier by remember { mutableStateOf(initial?.parsedCarrier ?: ParcelCarrier.MRW) }
    var customCarrierName by remember {
        mutableStateOf(
            if (initial?.parsedCarrier == ParcelCarrier.OTRO) initial.carrierName else ""
        )
    }
    var trackingNumber by remember { mutableStateOf(initial?.trackingNumber.orEmpty()) }
    var description by remember { mutableStateOf(initial?.description.orEmpty()) }
    var origin by remember { mutableStateOf(initial?.origin.orEmpty()) }
    var destination by remember { mutableStateOf(initial?.destination.orEmpty()) }
    var status by remember { mutableStateOf(initial?.parsedStatus ?: ParcelStatus.REGISTRADO) }
    var trackingUrl by remember {
        mutableStateOf(initial?.trackingUrl ?: ParcelCarrier.MRW.defaultTrackingUrl)
    }
    var reminderEnabled by remember { mutableStateOf(initial?.reminderEnabled ?: true) }
    var reminderIntervalHours by remember {
        mutableIntStateOf(
            initial?.reminderIntervalHours?.takeIf { it in SHIPMENT_REMINDER_INTERVALS_HOURS } ?: 12
        )
    }
    var notes by remember { mutableStateOf(initial?.notes.orEmpty()) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var qrNotice by remember { mutableStateOf<String?>(null) }
    var showQrScanner by remember { mutableStateOf(false) }
    var isAnalyzingPhoto by remember { mutableStateOf(false) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    fun applyParsedQr(parsed: ParsedParcelQr) {
        parsed.detectedCarrier?.let { detected ->
            carrier = detected
            if (detected == ParcelCarrier.OTRO && parsed.carrierNameHint.isNotBlank()) {
                customCarrierName = parsed.carrierNameHint
            }
        }
        if (parsed.trackingNumber.isNotBlank()) {
            trackingNumber = parsed.trackingNumber
        }
        val safeUrl = sanitizeHttpsUrl(parsed.trackingUrl)
        if (safeUrl.isNotBlank()) {
            trackingUrl = safeUrl
        } else if (parsed.detectedCarrier != null) {
            trackingUrl = parsed.detectedCarrier.defaultTrackingUrl
        }
        if (parsed.originHint.isNotBlank()) {
            origin = parsed.originHint
        }
        if (parsed.destinationHint.isNotBlank()) {
            destination = parsed.destinationHint
        }
        if (description.isBlank() && parsed.descriptionHint.isNotBlank()) {
            description = parsed.descriptionHint
        }
        if (notes.isBlank() && parsed.notesHint.isNotBlank()) {
            notes = parsed.notesHint
        }
        errorMessage = null
        qrNotice = if (parsed.usedAiScan) s.labelDecodedSuccess else s.qrDecodedSuccess
    }

    fun analyzeLabelUri(uri: Uri) {
        errorMessage = null
        qrNotice = null
        isAnalyzingPhoto = true
        scope.launch {
            val result = ShipmentLabelAnalyzer.analyzeFromUri(context, uri)
            isAnalyzingPhoto = false
            result.onSuccess { parsed ->
                applyParsedQr(parsed)
            }.onFailure { err ->
                errorMessage = when (err) {
                    is NoSuchElementException -> s.labelScanNotFound
                    else -> err.localizedMessage?.takeIf { it.isNotBlank() && it != "IMAGE_DECODE_FAILED" }
                        ?: s.labelScanNotFound
                }
            }
        }
    }

    val cameraPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        if (success && uri != null) {
            analyzeLabelUri(uri)
        }
    }

    fun launchSystemCamera() {
        val uri = DocumentScannerService.createCameraCaptureUri(context)
        pendingCameraUri = uri
        AppLockGuard.suppressNextRelock()
        cameraPhotoLauncher.launch(uri)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchSystemCamera()
        } else {
            errorMessage = s.qrPermissionDesc
        }
    }

    val galleryQrLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        analyzeLabelUri(uri)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = if (initial == null || initial.id.isBlank()) s.addShipment else s.editShipment,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )

            // Auto-fill from full guide photo (camera or gallery) OR live QR scanner
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = strings.scanPhotoTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (isAnalyzingPhoto) s.labelDecodingImage else strings.scanPhotoDesc,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.CAMERA
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    launchSystemCamera()
                                } else {
                                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                }
                            },
                            enabled = !isAnalyzingPhoto,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = IdgitalNavy,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("editor_take_shipment_photo_button")
                        ) {
                            if (isAnalyzingPhoto) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    color = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            } else {
                                Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(strings.takePhotoScan, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }

                        OutlinedButton(
                            onClick = {
                                AppLockGuard.suppressNextRelock()
                                galleryQrLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            enabled = !isAnalyzingPhoto,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("editor_pick_qr_gallery_button")
                        ) {
                            Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.pickPhotoScan, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    OutlinedButton(
                        onClick = { showQrScanner = true },
                        enabled = !isAnalyzingPhoto,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("editor_scan_qr_button")
                    ) {
                        Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("${s.scanQrButton} / ${s.captureLabelPhotoButton}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            qrNotice?.let { notice ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = VerifiedEmerald.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, VerifiedEmerald.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = VerifiedEmerald,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = notice,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            Text(
                text = s.carrierLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            // Transparent courier logo selector cards
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ParcelCarrier.entries.forEach { option ->
                    val selected = carrier == option
                    val accent = option.badgeColor()
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) accent.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            width = if (selected) 2.dp else 1.dp,
                            color = if (selected) accent else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .height(68.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                val previousDefault = carrier.defaultTrackingUrl
                                carrier = option
                                if (trackingUrl.isBlank() || trackingUrl == previousDefault) {
                                    trackingUrl = option.defaultTrackingUrl
                                }
                                errorMessage = null
                            }
                            .testTag("carrier_chip_${option.name.lowercase()}")
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                CarrierLogoImage(
                                    carrier = option,
                                    width = 76.dp,
                                    height = 30.dp,
                                    contentDescription = option.displayName
                                )
                                Text(
                                    text = option.displayName,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .align(Alignment.TopEnd)
                                )
                            }
                        }
                    }
                }
            }

            if (carrier == ParcelCarrier.OTRO) {
                OutlinedTextField(
                    value = customCarrierName,
                    onValueChange = { customCarrierName = it; errorMessage = null },
                    label = { Text(s.carrierNameCustomLabel) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("shipment_custom_carrier_input")
                )
            }

            OutlinedTextField(
                value = trackingNumber,
                onValueChange = { trackingNumber = it.uppercase(); errorMessage = null },
                label = { Text(s.trackingNumberLabel) },
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = JetBrainsMono),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("shipment_tracking_input")
            )

            OutlinedTextField(
                value = description,
                onValueChange = { description = it; errorMessage = null },
                label = { Text(s.descriptionLabel) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("shipment_description_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = origin,
                    onValueChange = { origin = it },
                    label = { Text(s.originLabel) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = destination,
                    onValueChange = { destination = it },
                    label = { Text(s.destinationLabel) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                )
            }

            Text(
                text = s.statusLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ParcelStatus.entries.forEach { option ->
                    FilterChip(
                        selected = status == option,
                        onClick = {
                            status = option
                            if (option == ParcelStatus.ENTREGADO) {
                                reminderEnabled = false
                            }
                        },
                        label = { Text(option.localizedLabel(s), maxLines = 1) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = IdgitalNavy,
                            selectedLabelColor = Color.White
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("status_chip_${option.name.lowercase()}")
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsActive,
                            contentDescription = null,
                            tint = if (reminderEnabled && status.isActive) IdgitalNavy else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = s.reminderToggleLabel,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (status.isActive) s.reminderToggleDesc else s.reminderCompleted,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = reminderEnabled && status.isActive,
                            enabled = status.isActive,
                            onCheckedChange = { reminderEnabled = it },
                            modifier = Modifier.testTag("shipment_reminder_switch")
                        )
                    }

                    if (reminderEnabled && status.isActive) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = s.reminderIntervalLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SHIPMENT_REMINDER_INTERVALS_HOURS.forEach { hours ->
                                    FilterChip(
                                        selected = reminderIntervalHours == hours,
                                        onClick = { reminderIntervalHours = hours },
                                        label = {
                                            Text(String.format(s.reminderEveryFormat, hours), maxLines = 1)
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = IdgitalNavy,
                                            selectedLabelColor = Color.White
                                        ),
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("interval_chip_${hours}h")
                                    )
                                }
                            }
                        }
                    }
                }
            }

            OutlinedTextField(
                value = trackingUrl,
                onValueChange = { trackingUrl = it; errorMessage = null },
                label = { Text(s.trackingUrlLabel) },
                supportingText = { Text(s.trackingUrlHint) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("shipment_url_input")
            )

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text(strings.notesLabel) },
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            errorMessage?.let { msg ->
                Text(
                    text = msg,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Button(
                onClick = {
                    val resolvedCarrierName = if (carrier == ParcelCarrier.OTRO) {
                        customCarrierName.trim()
                    } else {
                        carrier.displayName
                    }
                    val trimmedUrl = trackingUrl.trim()
                    val safeUrl = sanitizeHttpsUrl(trimmedUrl)
                    when {
                        resolvedCarrierName.isBlank() || trackingNumber.isBlank() || description.isBlank() -> {
                            errorMessage = strings.requiredFieldError
                        }
                        trimmedUrl.isNotEmpty() && safeUrl.isEmpty() -> {
                            errorMessage = s.invalidHttpsUrlError
                        }
                        else -> {
                            onSave(
                                ParcelShipment(
                                    id = initial?.id.orEmpty(),
                                    carrier = carrier.name,
                                    carrierName = resolvedCarrierName,
                                    trackingNumber = trackingNumber.trim(),
                                    description = description.trim(),
                                    origin = origin.trim(),
                                    destination = destination.trim(),
                                    status = status.name,
                                    trackingUrl = safeUrl.ifBlank { carrier.defaultTrackingUrl },
                                    reminderEnabled = if (status.isActive) reminderEnabled else false,
                                    reminderIntervalHours = reminderIntervalHours,
                                    notes = notes.trim(),
                                    lastCheckedAt = initial?.lastCheckedAt
                                )
                            )
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = IdgitalNavy,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("save_shipment_button")
            ) {
                Text(strings.save, fontWeight = FontWeight.SemiBold)
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }

    if (showQrScanner) {
        ShipmentQrScannerDialog(
            onDismiss = { showQrScanner = false },
            onQrScanned = { parsed ->
                showQrScanner = false
                applyParsedQr(parsed)
            }
        )
    }
}
