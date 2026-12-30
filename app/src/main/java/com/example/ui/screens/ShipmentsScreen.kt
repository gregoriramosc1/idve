package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.example.data.model.sanitizeHttpsUrl
import com.example.ui.components.CarrierLogoImage
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ShipmentQrScannerDialog
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.IdgitalNavy
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.VerifiedEmerald
import com.example.ui.theme.WarningAmber
import com.example.util.ShareHelper
import com.example.util.ShipmentReminderManager
import com.example.viewmodel.DataUiState

private enum class ShipmentFilter {
    ALL, ACTIVE, IN_TRANSIT, AT_AGENCY, DELIVERED, ISSUE
}

@Composable
fun ShipmentsScreen(
    shipmentsState: DataUiState<List<ParcelShipment>>,
    openEditorSignal: Boolean,
    onConsumeEditorSignal: () -> Unit,
    onSaveShipment: (ParcelShipment, () -> Unit) -> Unit,
    onUpdateStatus: (String, ParcelStatus) -> Unit,
    onMarkChecked: (String) -> Unit,
    onDeleteShipment: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onShowMessage: (String) -> Unit,
    isWalletLocked: Boolean = false,
    onRequestUnlock: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val s = strings.shipments

    var hasNotifPermission by remember {
        mutableStateOf(ShipmentReminderManager.hasNotificationPermission(context))
    }
    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(ShipmentFilter.ALL) }
    var editingShipment by remember { mutableStateOf<ParcelShipment?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var showQrScanner by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<ParcelShipment?>(null) }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPermission = granted || ShipmentReminderManager.hasNotificationPermission(context)
        if (!hasNotifPermission) {
            onShowMessage(s.notificationDeniedMsg)
        } else {
            ShipmentReminderManager.ensureChannel(context)
        }
    }

    LaunchedEffect(openEditorSignal) {
        if (openEditorSignal) {
            editingShipment = null
            showEditor = true
            onConsumeEditorSignal()
        }
    }

    val allShipments = (shipmentsState as? DataUiState.Success)?.data.orEmpty()
    val filteredShipments = remember(allShipments, searchQuery, activeFilter) {
        val q = searchQuery.trim().lowercase()
        allShipments.filter { item ->
            val matchesFilter = when (activeFilter) {
                ShipmentFilter.ALL -> true
                ShipmentFilter.ACTIVE -> item.parsedStatus.isActive
                ShipmentFilter.IN_TRANSIT -> item.parsedStatus == ParcelStatus.EN_TRANSITO
                ShipmentFilter.AT_AGENCY -> item.parsedStatus == ParcelStatus.EN_AGENCIA
                ShipmentFilter.DELIVERED -> item.parsedStatus == ParcelStatus.ENTREGADO
                ShipmentFilter.ISSUE -> item.parsedStatus == ParcelStatus.NOVEDAD
            }
            val matchesQuery = q.isEmpty() ||
                item.trackingNumber.lowercase().contains(q) ||
                item.effectiveCarrierName.lowercase().contains(q) ||
                item.description.lowercase().contains(q) ||
                item.destination.lowercase().contains(q)
            matchesFilter && matchesQuery
        }
    }

    val activeCount = remember(allShipments) { allShipments.count { it.parsedStatus.isActive } }
    val transitCount = remember(allShipments) { allShipments.count { it.parsedStatus == ParcelStatus.EN_TRANSITO } }
    val agencyCount = remember(allShipments) { allShipments.count { it.parsedStatus == ParcelStatus.EN_AGENCIA } }
    val deliveredCount = remember(allShipments) { allShipments.count { it.parsedStatus == ParcelStatus.ENTREGADO } }

    Scaffold(
        containerColor = Color.Transparent,
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    editingShipment = null
                    showEditor = true
                },
                containerColor = IdgitalNavy,
                contentColor = Color.White,
                modifier = Modifier.testTag("add_shipment_fab")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = s.addShipment)
            }
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val isWide = maxWidth >= 600.dp

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 920.dp)
                    .align(Alignment.TopCenter),
                contentPadding = PaddingValues(
                    start = if (isWide) 28.dp else 16.dp,
                    end = if (isWide) 28.dp else 16.dp,
                    top = 12.dp,
                    bottom = 96.dp
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = s.title,
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = s.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            FilledTonalIconButton(
                                onClick = { showQrScanner = true },
                                modifier = Modifier.testTag("scan_shipment_qr_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.QrCodeScanner,
                                    contentDescription = s.scanQrButton,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            FilledTonalIconButton(
                                onClick = {
                                    if (!hasNotifPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        val sent = ShipmentReminderManager.showTestNotification(
                                            context = context,
                                            sample = allShipments.firstOrNull { it.parsedStatus.isActive }
                                        )
                                        onShowMessage(if (sent) s.testNotificationSent else s.notificationDeniedMsg)
                                    }
                                },
                                modifier = Modifier.testTag("test_shipment_notification_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.NotificationsActive,
                                    contentDescription = s.testNotificationButton,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            if (isWalletLocked && onRequestUnlock != null) {
                                FilledTonalIconButton(
                                    onClick = onRequestUnlock,
                                    modifier = Modifier.testTag("unlock_vault_from_shipments_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.LockOpen,
                                        contentDescription = s.unlockVaultAction,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            } else {
                                FilledTonalIconButton(onClick = onOpenSettings) {
                                    Icon(
                                        imageVector = Icons.Rounded.Settings,
                                        contentDescription = strings.settingsTitle,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Android 13+ notification permission banner
                if (!hasNotifPermission) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = WarningAmber.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, WarningAmber.copy(alpha = 0.4f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("notification_permission_banner")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.NotificationsOff,
                                    contentDescription = null,
                                    tint = Color(0xFFB45309),
                                    modifier = Modifier.size(24.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = s.notificationPermissionTitle,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = s.notificationPermissionDesc,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        }
                                    },
                                    modifier = Modifier.testTag("grant_notifications_button")
                                ) {
                                    Text(s.notificationPermissionAction, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                // Stats strip
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ShipmentStatTile(s.statActive, activeCount, IdgitalNavy, Modifier.weight(1f))
                        ShipmentStatTile(s.statInTransit, transitCount, Color(0xFF1D4ED8), Modifier.weight(1f))
                        ShipmentStatTile(s.statAtAgency, agencyCount, Color(0xFFB45309), Modifier.weight(1f))
                        ShipmentStatTile(s.statDelivered, deliveredCount, VerifiedEmerald, Modifier.weight(1f))
                    }
                }

                // Search bar
                item {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text(s.searchHint) },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Rounded.Close, contentDescription = strings.cancel)
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("search_shipments_input")
                    )
                }

                // Status filters
                item {
                    val filterOptions = listOf(
                        ShipmentFilter.ALL to s.filterAll,
                        ShipmentFilter.ACTIVE to s.filterActive,
                        ShipmentFilter.IN_TRANSIT to s.statusInTransit,
                        ShipmentFilter.AT_AGENCY to s.statusAtAgency,
                        ShipmentFilter.ISSUE to s.statusIssue,
                        ShipmentFilter.DELIVERED to s.statusDelivered,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        filterOptions.forEach { (filter, label) ->
                            FilterChip(
                                selected = activeFilter == filter,
                                onClick = { activeFilter = filter },
                                label = { Text(label, maxLines = 1) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = IdgitalNavy,
                                    selectedLabelColor = Color.White
                                ),
                                modifier = Modifier.height(48.dp)
                            )
                        }
                    }
                }

                // List states
                when (shipmentsState) {
                    is DataUiState.Loading -> {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(160.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator()
                            }
                        }
                    }

                    is DataUiState.Error -> {
                        item {
                            Text(
                                text = shipmentsState.message,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }

                    is DataUiState.Success -> {
                        if (filteredShipments.isEmpty()) {
                            item {
                                EmptyStateCard(
                                    icon = Icons.Rounded.LocalShipping,
                                    title = s.emptyTitle,
                                    description = s.emptyDesc,
                                    primaryActionLabel = s.addFirstCta,
                                    onPrimaryAction = {
                                        editingShipment = null
                                        showEditor = true
                                    },
                                    testTag = "add_first_shipment_button"
                                )
                            }
                        } else {
                            items(
                                items = filteredShipments,
                                key = { it.id },
                                contentType = { "shipment_card" }
                            ) { shipment ->
                                ShipmentCard(
                                    shipment = shipment,
                                    onCopyTracking = {
                                        ShareHelper.copyToClipboard(
                                            context,
                                            s.trackingNumberLabel,
                                            shipment.trackingNumber,
                                            s.copiedGuideMsg
                                        )
                                    },
                                    onCheckStatus = {
                                        onMarkChecked(shipment.id)
                                        val opened = ShipmentReminderManager.openCarrierTrackingSafely(
                                            context = context,
                                            rawUrl = shipment.effectiveTrackingUrl,
                                            trackingNumber = shipment.trackingNumber,
                                            copiedFeedback = s.copiedGuideMsg
                                        )
                                        if (!opened) {
                                            onShowMessage(s.copiedGuideMsg)
                                        }
                                    },
                                    onUpdateStatus = { newStatus ->
                                        onUpdateStatus(shipment.id, newStatus)
                                    },
                                    onEdit = {
                                        editingShipment = shipment
                                        showEditor = true
                                    },
                                    onDelete = { pendingDelete = shipment }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showQrScanner) {
        ShipmentQrScannerDialog(
            onDismiss = { showQrScanner = false },
            onQrScanned = { parsed ->
                showQrScanner = false
                val detected = parsed.detectedCarrier ?: ParcelCarrier.MRW
                val safeUrl = sanitizeHttpsUrl(parsed.trackingUrl)
                    .ifBlank { detected.defaultTrackingUrl }
                editingShipment = ParcelShipment(
                    carrier = detected.name,
                    carrierName = parsed.carrierNameHint.ifBlank { detected.displayName },
                    trackingNumber = parsed.trackingNumber,
                    description = parsed.descriptionHint,
                    origin = parsed.originHint,
                    destination = parsed.destinationHint,
                    trackingUrl = safeUrl,
                    notes = parsed.notesHint
                )
                showEditor = true
                onShowMessage(if (parsed.usedAiScan) s.labelDecodedSuccess else s.qrDecodedSuccess)
            }
        )
    }

    if (showEditor) {
        ShipmentEditorBottomSheet(
            initial = editingShipment,
            onDismiss = { showEditor = false },
            onSave = { saved ->
                onSaveShipment(saved) {
                    showEditor = false
                    if (saved.isReminderActive && !hasNotifPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            }
        )
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(s.deleteShipment) },
            text = { Text("${s.confirmDeleteShipment}\n\n${target.effectiveCarrierName} · ${target.trackingNumber}") },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDelete = null
                        onDeleteShipment(target.id)
                    },
                    modifier = Modifier.testTag("confirm_delete_shipment_button")
                ) {
                    Text(strings.delete, color = AlertCrimson)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(strings.cancel)
                }
            }
        )
    }
}

@Composable
private fun ShipmentStatTile(
    label: String,
    count: Int,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = accent
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun ShipmentCard(
    shipment: ParcelShipment,
    onCopyTracking: () -> Unit,
    onCheckStatus: () -> Unit,
    onUpdateStatus: (ParcelStatus) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val strings = LocalAppStrings.current
    val s = strings.shipments
    var showStatusMenu by remember { mutableStateOf(false) }

    val statusColor = when (shipment.parsedStatus) {
        ParcelStatus.REGISTRADO -> Color(0xFF475569)
        ParcelStatus.EN_TRANSITO -> Color(0xFF1D4ED8)
        ParcelStatus.EN_AGENCIA -> Color(0xFFB45309)
        ParcelStatus.ENTREGADO -> VerifiedEmerald
        ParcelStatus.NOVEDAD -> AlertCrimson
    }
    val lastCheckedText = remember(shipment.lastCheckedAt, s) {
        formatRelativeCheckTime(shipment.lastCheckedAt, s.lastCheckedLabel, s.neverCheckedLabel)
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("shipment_card_${shipment.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Top row: transparent courier logo + description + status pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CarrierLogoImage(
                    carrier = shipment.parsedCarrier,
                    width = 86.dp,
                    height = 34.dp,
                    contentDescription = shipment.effectiveCarrierName
                )

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = shipment.description,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = shipment.effectiveCarrierName,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = statusColor.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = shipment.parsedStatus.localizedLabel(s),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = statusColor,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        maxLines = 1
                    )
                }
            }

            // Tracking number chip + copy
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onCopyTracking)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = s.trackingNumberLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = shipment.trackingNumber,
                            style = MaterialTheme.typography.titleMedium,
                            fontFamily = JetBrainsMono,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onCopyTracking) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = strings.copyNumber,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Route + Reminder meta
            if (shipment.origin.isNotBlank() || shipment.destination.isNotBlank()) {
                val routeText = listOf(shipment.origin, shipment.destination)
                    .filter { it.isNotBlank() }
                    .joinToString(" → ")
                Text(
                    text = routeText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = if (shipment.isReminderActive) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsOff,
                        contentDescription = null,
                        tint = if (shipment.isReminderActive) IdgitalNavy else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = when {
                            !shipment.parsedStatus.isActive -> s.reminderCompleted
                            shipment.reminderEnabled -> String.format(s.reminderEveryFormat, shipment.reminderIntervalHours)
                            else -> s.reminderPaused
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = lastCheckedText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (shipment.notes.isNotBlank()) {
                Text(
                    text = shipment.notes,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Primary action row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onCheckStatus,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = IdgitalNavy,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("check_status_button_${shipment.id}")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = s.checkStatusButton,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 6.dp)
                    )
                }

                Box {
                    OutlinedButton(
                        onClick = { showStatusMenu = true },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("status_menu_button_${shipment.id}")
                    ) {
                        Text(s.updateStatusButton, maxLines = 1)
                    }
                    DropdownMenu(
                        expanded = showStatusMenu,
                        onDismissRequest = { showStatusMenu = false }
                    ) {
                        ParcelStatus.entries.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option.localizedLabel(s)) },
                                leadingIcon = {
                                    if (option == shipment.parsedStatus) {
                                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = IdgitalNavy)
                                    }
                                },
                                onClick = {
                                    showStatusMenu = false
                                    onUpdateStatus(option)
                                }
                            )
                        }
                    }
                }
            }

            // Secondary actions row (Edit / Delete) kept start-aligned so the bottom-right FAB never intercepts taps while scrolling
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.Start),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onEdit,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("edit_shipment_button_${shipment.id}")
                ) {
                    Icon(
                        Icons.Rounded.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = s.editShipment,
                        modifier = Modifier.padding(start = 4.dp),
                        maxLines = 1
                    )
                }
                TextButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("delete_shipment_button_${shipment.id}")
                ) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        tint = AlertCrimson,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = strings.delete,
                        color = AlertCrimson,
                        modifier = Modifier.padding(start = 4.dp),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

fun formatRelativeCheckTime(
    lastCheckedAt: Long?,
    checkedPrefix: String,
    neverLabel: String,
    nowMillis: Long = System.currentTimeMillis()
): String {
    if (lastCheckedAt == null || lastCheckedAt <= 0L) return neverLabel
    val diffMinutes = ((nowMillis - lastCheckedAt) / 60_000L).coerceAtLeast(0L)
    return when {
        diffMinutes < 1L -> "$checkedPrefix: <1m"
        diffMinutes < 60L -> "$checkedPrefix: ${diffMinutes}m"
        diffMinutes < 1440L -> "$checkedPrefix: ${diffMinutes / 60L}h"
        else -> "$checkedPrefix: ${diffMinutes / 1440L}d"
    }
}
