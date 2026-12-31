package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CurrencyExchange
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.data.ai.DocumentScannerService
import com.example.data.model.BankInfo
import com.example.data.model.PaymentCurrency
import com.example.data.model.PaymentLog
import com.example.data.model.PaymentMethod
import com.example.data.model.PaymentMethodType
import com.example.data.model.PaymentStatus
import com.example.data.model.VenezuelanBanks
import com.example.data.network.BcvRates
import com.example.ui.components.BankLogoBadge
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.PrefixIdInput
import com.example.ui.components.RIF_PREFIXES
import com.example.ui.components.ScanAutoFillCard
import com.example.ui.components.SharePaymentBottomSheet
import com.example.ui.components.formatPrefixedId
import com.example.ui.components.parsePrefixedId
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.IdgitalNavy
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.VerifiedEmerald
import com.example.ui.theme.WarningAmber
import com.example.util.Formatters
import com.example.util.ShareHelper
import com.example.viewmodel.DataUiState
import kotlinx.coroutines.launch

@Composable
fun PaymentsScreen(
    paymentMethodsState: DataUiState<List<PaymentMethod>>,
    paymentLogsState: DataUiState<List<PaymentLog>>,
    bcvRates: BcvRates,
    isSyncingBcv: Boolean,
    defaultHolderName: String,
    pendingAmount: String?,
    pendingConcept: String?,
    openEditorSignal: Boolean,
    onConsumePendingPreset: () -> Unit,
    onConsumeEditorSignal: () -> Unit,
    onSyncBcv: () -> Unit,
    onSaveMethod: (PaymentMethod, () -> Unit) -> Unit,
    onDeleteMethod: (String) -> Unit,
    onLogPayment: (
        concept: String,
        currency: PaymentCurrency,
        originalAmount: Double,
        bcvRate: Double,
        amountVes: Double,
        bankCode: String,
        bankName: String
    ) -> Unit,
    onConfirmPayment: (logId: String, reference: String) -> Unit,
    onDeletePaymentLog: (logId: String) -> Unit = {},
    onClearPaymentLogs: () -> Unit = {},
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current

    val methods = (paymentMethodsState as? DataUiState.Success)?.data.orEmpty()
    val logs = (paymentLogsState as? DataUiState.Success)?.data.orEmpty()

    var amountInput by remember { mutableStateOf("10") }
    var conceptInput by remember { mutableStateOf("") }
    var selectedCurrency by remember { mutableStateOf(PaymentCurrency.USD) }
    var selectedMethodId by remember { mutableStateOf<String?>(null) }

    var editingMethod by remember { mutableStateOf<PaymentMethod?>(null) }
    var showMethodEditor by remember { mutableStateOf(false) }
    var deleteConfirmMethod by remember { mutableStateOf<PaymentMethod?>(null) }
    var shareTargetMethod by remember { mutableStateOf<Pair<PaymentMethod, Double?>?>(null) }
    var confirmLogItem by remember { mutableStateOf<PaymentLog?>(null) }
    var deleteConfirmLog by remember { mutableStateOf<PaymentLog?>(null) }
    var showClearLogsConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(pendingAmount, pendingConcept) {
        if (pendingAmount != null || pendingConcept != null) {
            if (pendingAmount != null) amountInput = pendingAmount
            if (pendingConcept != null) conceptInput = pendingConcept
            selectedCurrency = PaymentCurrency.USD
            onConsumePendingPreset()
        }
    }

    LaunchedEffect(openEditorSignal) {
        if (openEditorSignal) {
            editingMethod = null
            showMethodEditor = true
            onConsumeEditorSignal()
        }
    }

    val activeMethod = remember(methods, selectedMethodId) {
        methods.firstOrNull { it.id == selectedMethodId } ?: methods.firstOrNull()
    }

    val parsedAmount = remember(amountInput) {
        amountInput.replace(",", ".").toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    }
    val appliedRate = remember(selectedCurrency, bcvRates) {
        when (selectedCurrency) {
            PaymentCurrency.USD -> bcvRates.usdToVes
            PaymentCurrency.EUR -> bcvRates.eurToVes
            PaymentCurrency.VES -> 1.0
        }
    }
    val equivalentVes = remember(parsedAmount, selectedCurrency, bcvRates) {
        when (selectedCurrency) {
            PaymentCurrency.USD -> parsedAmount * bcvRates.usdToVes
            PaymentCurrency.EUR -> parsedAmount * bcvRates.eurToVes
            PaymentCurrency.VES -> parsedAmount
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    editingMethod = null
                    showMethodEditor = true
                },
                containerColor = IdgitalNavy,
                contentColor = Color.White,
                modifier = Modifier.testTag("add_payment_method_fab")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = strings.addPaymentMethod)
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
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                // Header
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = strings.paymentsTitle,
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        IconButton(onClick = onOpenSettings) {
                            Icon(Icons.Rounded.Settings, contentDescription = strings.settingsTitle)
                        }
                    }
                }

                // Automatic BCV Calculator Card
                item {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateContentSize()
                            .testTag("bcv_calculator_card"),
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shadowElevation = 3.dp
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CurrencyExchange,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = strings.bcvCalculatorTitle,
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                }
                                IconButton(
                                    onClick = onSyncBcv,
                                    enabled = !isSyncingBcv
                                ) {
                                    if (isSyncingBcv) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    } else {
                                        Icon(Icons.Rounded.Refresh, contentDescription = strings.syncBcv)
                                    }
                                }
                            }

                            // Currency toggle chips
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                PaymentCurrency.entries.forEach { cur ->
                                    FilterChip(
                                        selected = selectedCurrency == cur,
                                        onClick = { selectedCurrency = cur },
                                        label = {
                                            Text(
                                                text = "${cur.name} (${cur.symbol})",
                                                textAlign = TextAlign.Center,
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = IdgitalNavy,
                                            selectedLabelColor = Color.White
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                    )
                                }
                            }

                            // Quick arancel preset chips
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(
                                    strings.presetFine to "15",
                                    strings.presetLicense to "10",
                                    strings.presetSeniat to "5",
                                    strings.presetStamp to "2",
                                    strings.presetGuild to "20",
                                ).forEach { (label, value) ->
                                    OutlinedButton(
                                        onClick = {
                                            selectedCurrency = PaymentCurrency.USD
                                            amountInput = value
                                            conceptInput = label
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.heightIn(min = 48.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                                    ) {
                                        Text("$label ($$value)", maxLines = 1)
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = amountInput,
                                onValueChange = { amountInput = it },
                                label = { Text("${strings.amountLabel} (${selectedCurrency.symbol})") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("bcv_amount_input")
                            )

                            OutlinedTextField(
                                value = conceptInput,
                                onValueChange = { conceptInput = it },
                                label = { Text(strings.conceptLabel) },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            )

                            // Calculated Result Banner
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                color = IdgitalNavy
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = strings.equivalentVes,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.72f)
                                    )
                                    Text(
                                        text = Formatters.formatVes(equivalentVes),
                                        fontFamily = JetBrainsMono,
                                        style = MaterialTheme.typography.headlineMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        val rateBadge = when {
                                            bcvRates.isManualOverride -> strings.manualRateBadge
                                            bcvRates.isLive -> "${strings.liveRateBadge} · ${bcvRates.lastUpdatedLabel}"
                                            else -> "${strings.bcvReferenceBadge} (${bcvRates.lastUpdatedLabel})"
                                        }
                                        Text(
                                            text = "${strings.ratePerUnit}: ${Formatters.formatRate(appliedRate)} · $rateBadge",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White.copy(alpha = 0.82f),
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (!bcvRates.isLive && !bcvRates.isManualOverride) {
                                            TextButton(
                                                onClick = onSyncBcv,
                                                enabled = !isSyncingBcv,
                                                modifier = Modifier.testTag("retry_bcv_button"),
                                            ) {
                                                Text(
                                                    text = if (isSyncingBcv) strings.syncing else strings.bcvRetryLabel,
                                                    color = VerifiedEmerald,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Action buttons (strictly horizontal!)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = {
                                        if (activeMethod != null) {
                                            val msg = ShareHelper.formatPaymentMethodText(activeMethod, equivalentVes)
                                            ShareHelper.copyToClipboard(context, "Pago Móvil", msg, strings.copied)
                                            shareTargetMethod = activeMethod to equivalentVes
                                        } else {
                                            ShareHelper.copyToClipboard(
                                                context,
                                                "Monto BCV",
                                                Formatters.formatVes(equivalentVes),
                                                strings.copied
                                            )
                                        }
                                        if (parsedAmount > 0.0) {
                                            onLogPayment(
                                                conceptInput.ifBlank { strings.bcvCalculatorTitle },
                                                selectedCurrency,
                                                parsedAmount,
                                                appliedRate,
                                                equivalentVes,
                                                activeMethod?.bankCode.orEmpty(),
                                                activeMethod?.bankName.orEmpty()
                                            )
                                        }
                                    },
                                    enabled = parsedAmount > 0.0,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("pay_one_tap_button"),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = VerifiedEmerald,
                                        contentColor = Color.White
                                    )
                                ) {
                                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(strings.payOneTap, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }

                                if (activeMethod != null && activeMethod.parsedType == PaymentMethodType.PAGO_MOVIL) {
                                    OutlinedButton(
                                        onClick = {
                                            val sms = ShareHelper.formatBankSmsCommand(activeMethod, equivalentVes)
                                            ShareHelper.copyToClipboard(context, "SMS Pago Móvil", sms, strings.copied)
                                        },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("copy_sms_button"),
                                        shape = RoundedCornerShape(14.dp)
                                    ) {
                                        Icon(Icons.Rounded.Sms, contentDescription = strings.copySmsFormat, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("SMS", maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }

                // Saved Payment Methods Header
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = strings.savedPaymentMethods,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        TextButton(
                            onClick = {
                                editingMethod = null
                                showMethodEditor = true
                            },
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(strings.addPaymentMethod, maxLines = 1)
                        }
                    }
                }

                when (paymentMethodsState) {
                    is DataUiState.Loading -> {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(120.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator()
                            }
                        }
                    }
                    is DataUiState.Error -> {
                        item {
                            Text(paymentMethodsState.message, color = MaterialTheme.colorScheme.error)
                        }
                    }
                    is DataUiState.Success -> {
                        if (methods.isEmpty()) {
                            item {
                                EmptyStateCard(
                                    icon = Icons.Rounded.AccountBalance,
                                    title = strings.emptyPaymentsTitle,
                                    description = strings.emptyPaymentsDesc,
                                    primaryActionLabel = strings.addFirstMethod,
                                    onPrimaryAction = {
                                        editingMethod = null
                                        showMethodEditor = true
                                    },
                                    testTag = "payments_add_first_method_button"
                                )
                            }
                        } else {
                            items(
                                items = methods,
                                key = { it.id },
                                contentType = { "payment_method" }
                            ) { method ->
                                PaymentMethodFullCard(
                                    method = method,
                                    selected = activeMethod?.id == method.id,
                                    onSelect = { selectedMethodId = method.id },
                                    onShare = { shareTargetMethod = method to null },
                                    onCopyAll = {
                                        ShareHelper.copyToClipboard(
                                            context,
                                            method.alias,
                                            ShareHelper.formatPaymentMethodText(method),
                                            strings.copied
                                        )
                                    },
                                    onEdit = {
                                        editingMethod = method
                                        showMethodEditor = true
                                    },
                                    onDelete = { deleteConfirmMethod = method }
                                )
                            }
                        }
                    }
                }

                // Recent Payment History
                if (logs.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = strings.recentPayments,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = { showClearLogsConfirm = true },
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("clear_payment_logs_button")
                            ) {
                                Text(
                                    text = strings.clearPaymentHistory,
                                    color = AlertCrimson,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    items(
                        items = logs,
                        key = { it.id },
                        contentType = { "payment_log" }
                    ) { log ->
                        PaymentLogRow(
                            log = log,
                            onConfirm = { confirmLogItem = log },
                            onDelete = { deleteConfirmLog = log }
                        )
                    }
                }
            }
        }
    }

    if (showMethodEditor) {
        PaymentMethodEditorBottomSheet(
            initial = editingMethod,
            defaultHolderName = defaultHolderName,
            onDismiss = { showMethodEditor = false },
            onSave = { method ->
                onSaveMethod(method) { showMethodEditor = false }
            }
        )
    }

    shareTargetMethod?.let { (method, amount) ->
        SharePaymentBottomSheet(
            method = method,
            amountVes = amount,
            onDismiss = { shareTargetMethod = null }
        )
    }

    deleteConfirmMethod?.let { method ->
        AlertDialog(
            onDismissRequest = { deleteConfirmMethod = null },
            title = { Text(strings.deletePaymentMethod) },
            text = { Text("${strings.confirmDeleteMethod}\n\n${method.alias}") },
            confirmButton = {
                TextButton(
                    onClick = {
                        val id = method.id
                        deleteConfirmMethod = null
                        onDeleteMethod(id)
                    }
                ) { Text(strings.delete, color = AlertCrimson) }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmMethod = null }) { Text(strings.cancel) }
            }
        )
    }

    confirmLogItem?.let { log ->
        var refInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { confirmLogItem = null },
            title = { Text(strings.markConfirmed) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${log.concept} · ${Formatters.formatVes(log.amountVes)}")
                    OutlinedTextField(
                        value = refInput,
                        onValueChange = { refInput = it },
                        label = { Text(strings.referenceOptional) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onConfirmPayment(log.id, refInput.trim().ifBlank { "VERIFICADO" })
                        confirmLogItem = null
                    }
                ) { Text(strings.save) }
            },
            dismissButton = {
                TextButton(onClick = { confirmLogItem = null }) { Text(strings.cancel) }
            }
        )
    }

    deleteConfirmLog?.let { log ->
        AlertDialog(
            onDismissRequest = { deleteConfirmLog = null },
            title = { Text(strings.deletePaymentLog) },
            text = {
                Text(
                    "${strings.confirmDeletePaymentLog}\n\n${log.concept} · ${Formatters.formatVes(log.amountVes)}"
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val id = log.id
                        deleteConfirmLog = null
                        onDeletePaymentLog(id)
                    },
                    modifier = Modifier.testTag("confirm_delete_payment_log_button")
                ) { Text(strings.delete, color = AlertCrimson) }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmLog = null }) { Text(strings.cancel) }
            }
        )
    }

    if (showClearLogsConfirm) {
        AlertDialog(
            onDismissRequest = { showClearLogsConfirm = false },
            title = { Text(strings.clearPaymentHistory) },
            text = { Text(strings.confirmClearPaymentHistory) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearLogsConfirm = false
                        onClearPaymentLogs()
                    },
                    modifier = Modifier.testTag("confirm_clear_payment_logs_button")
                ) { Text(strings.clearPaymentHistory, color = AlertCrimson) }
            },
            dismissButton = {
                TextButton(onClick = { showClearLogsConfirm = false }) { Text(strings.cancel) }
            }
        )
    }
}

@Composable
private fun PaymentMethodFullCard(
    method: PaymentMethod,
    selected: Boolean,
    onSelect: () -> Unit,
    onShare: () -> Unit,
    onCopyAll: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onSelect)
            .testTag("payment_method_card_${method.id}"),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) IdgitalNavy else MaterialTheme.colorScheme.outlineVariant
        ),
        tonalElevation = if (selected) 3.dp else 1.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    BankLogoBadge(
                        bankCode = method.bankCode,
                        bankName = method.bankName,
                        width = 62.dp,
                        height = 44.dp,
                        cornerRadius = 12.dp
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = method.alias,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (method.primaryMethod) {
                                Icon(
                                    imageVector = Icons.Rounded.Star,
                                    contentDescription = strings.primaryBadge,
                                    tint = WarningAmber,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Text(
                            text = "${method.bankCode} · ${method.bankName} · ${
                                if (method.parsedType == PaymentMethodType.PAGO_MOVIL) strings.methodTypePagoMovil
                                else strings.methodTypeTransfer
                            }",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row {
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Rounded.Edit, contentDescription = strings.editPaymentMethod, modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Rounded.Delete, contentDescription = strings.deletePaymentMethod, tint = AlertCrimson, modifier = Modifier.size(20.dp))
                    }
                }
            }

            // One-tap copy chips for bank data
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (method.phoneNumber.isNotBlank()) {
                    CopyDataChip(label = method.phoneNumber) {
                        val cleanPhone = ShareHelper.digitsOnly(method.phoneNumber).ifBlank { method.phoneNumber }
                        ShareHelper.copyToClipboard(context, strings.phoneLabel, cleanPhone, strings.copied)
                    }
                }
                CopyDataChip(label = method.taxId) {
                    val cleanTaxId = ShareHelper.digitsOnly(method.taxId).ifBlank { method.taxId }
                    ShareHelper.copyToClipboard(context, strings.taxIdLabel, cleanTaxId, strings.copied)
                }
                CopyDataChip(label = method.bankCode) {
                    val cleanBank = ShareHelper.digitsOnly(method.bankCode).ifBlank { method.bankCode }
                    ShareHelper.copyToClipboard(context, strings.bankLabel, cleanBank, strings.copied)
                }
                if (method.accountNumber.isNotBlank()) {
                    CopyDataChip(label = method.accountNumber.takeLast(8).let { "••••$it" }) {
                        val cleanAccount = ShareHelper.digitsOnly(method.accountNumber).ifBlank { method.accountNumber }
                        ShareHelper.copyToClipboard(context, strings.accountNumberLabel, cleanAccount, strings.copied)
                    }
                }
            }

            // Prominent horizontal share & copy buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onShare,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("share_method_button_${method.id}"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = IdgitalNavy,
                        contentColor = Color.White
                    )
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(strings.shareData, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                FilledTonalButton(
                    onClick = onCopyAll,
                    modifier = Modifier.height(48.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = strings.copyAllFormatted, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copiar", maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun CopyDataChip(
    label: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = label,
                fontFamily = JetBrainsMono,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            Icon(
                imageVector = Icons.Rounded.ContentCopy,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PaymentLogRow(
    log: PaymentLog,
    onConfirm: () -> Unit,
    onDelete: () -> Unit
) {
    val strings = LocalAppStrings.current
    val confirmed = log.parsedStatus == PaymentStatus.CONFIRMADO
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (log.bankCode.isNotBlank()) {
                BankLogoBadge(
                    bankCode = log.bankCode,
                    bankName = log.bankName,
                    width = 48.dp,
                    height = 34.dp,
                    cornerRadius = 10.dp,
                    horizontalPadding = 4.dp,
                    verticalPadding = 3.dp
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = log.concept,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${Formatters.formatVes(log.amountVes)} (${Formatters.formatAmount(log.originalAmount, log.parsedCurrency.symbol)})",
                    fontFamily = JetBrainsMono,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (log.reference.isNotBlank()) {
                    Text(
                        text = "Ref: ${log.reference}",
                        fontFamily = JetBrainsMono,
                        style = MaterialTheme.typography.labelSmall,
                        color = VerifiedEmerald
                    )
                }
                if (confirmed) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(top = 2.dp)
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = VerifiedEmerald, modifier = Modifier.size(15.dp))
                        Text(strings.statusConfirmed, style = MaterialTheme.typography.labelSmall, color = VerifiedEmerald, maxLines = 1)
                    }
                } else {
                    TextButton(
                        onClick = onConfirm,
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 0.dp, vertical = 0.dp),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text(strings.markConfirmed, maxLines = 1)
                    }
                }
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.testTag("delete_payment_log_${log.id}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Delete,
                    contentDescription = strings.deletePaymentLog,
                    tint = AlertCrimson,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaymentMethodEditorBottomSheet(
    initial: PaymentMethod?,
    defaultHolderName: String,
    onDismiss: () -> Unit,
    onSave: (PaymentMethod) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val strings = LocalAppStrings.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scanner = remember { DocumentScannerService() }

    val (initPrefix, initTaxDigits) = remember(initial?.id, initial?.taxId) {
        parsePrefixedId(initial?.taxId.orEmpty(), RIF_PREFIXES, "V")
    }

    var alias by remember { mutableStateOf(initial?.alias.orEmpty()) }
    var methodType by remember { mutableStateOf(initial?.parsedType ?: PaymentMethodType.PAGO_MOVIL) }
    var selectedBank by remember {
        mutableStateOf(
            VenezuelanBanks.byCode(initial?.bankCode ?: "0134")
        )
    }
    var showBankPickerDialog by remember { mutableStateOf(false) }
    var phone by remember { mutableStateOf(initial?.phoneNumber.orEmpty()) }
    var taxIdPrefix by remember { mutableStateOf(initPrefix) }
    var taxIdDigits by remember { mutableStateOf(initTaxDigits) }
    var accountNumber by remember { mutableStateOf(initial?.accountNumber.orEmpty()) }
    var holderName by remember { mutableStateOf(initial?.holderName?.ifBlank { defaultHolderName } ?: defaultHolderName) }
    var primary by remember { mutableStateOf(initial?.primaryMethod ?: false) }
    var showError by remember { mutableStateOf(false) }

    var isScanning by remember { mutableStateOf(false) }
    var scanStatus by remember { mutableStateOf<String?>(null) }
    var scanIsError by remember { mutableStateOf(false) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var pendingConsentUri by remember { mutableStateOf<Uri?>(null) }
    var showAiConsentDialog by remember { mutableStateOf(false) }

    fun executeAiPaymentScan(uri: Uri) {
        scope.launch {
            try {
                isScanning = true
                scanStatus = strings.scanCroppingStatus
                scanIsError = false
                val bitmap = com.example.util.DocumentImageProcessor.processBitmapForAi(context, uri)
                    ?: DocumentScannerService.decodeScaledBitmap(context, uri)
                if (bitmap == null) {
                    isScanning = false
                    scanIsError = true
                    scanStatus = "No se pudo leer la imagen seleccionada."
                    return@launch
                }
                scanStatus = strings.scanningPhoto
                val result = scanner.scanPaymentMethod(bitmap)
                isScanning = false
                result.onSuccess { scanned ->
                    methodType = scanned.methodType
                    selectedBank = VenezuelanBanks.byCode(scanned.bankCode)
                    if (scanned.alias.isNotBlank()) alias = scanned.alias
                    if (scanned.phoneNumber.isNotBlank()) phone = scanned.phoneNumber
                    if (scanned.accountNumber.isNotBlank()) accountNumber = scanned.accountNumber
                    if (scanned.taxId.isNotBlank()) {
                        val (p, d) = parsePrefixedId(scanned.taxId, RIF_PREFIXES, "V")
                        taxIdPrefix = p
                        taxIdDigits = d
                    }
                    if (scanned.holderName.isNotBlank()) holderName = scanned.holderName
                    scanIsError = false
                    scanStatus = strings.scanSuccess
                    showError = false
                }.onFailure { err ->
                    scanIsError = true
                    scanStatus = err.localizedMessage ?: "No se pudieron extraer los datos bancarios."
                }
            } finally {
                com.example.util.VaultCrypto.deleteTempScanUri(context, uri)
            }
        }
    }

    fun runAiPaymentScan(uri: Uri) {
        if (com.example.data.legal.AiPrivacyConsentStore.hasConsented(
                context,
                com.example.data.legal.AiConsentPurpose.PAYMENT_SCAN
            )
        ) {
            executeAiPaymentScan(uri)
        } else {
            pendingConsentUri = uri
            showAiConsentDialog = true
        }
    }

    if (showAiConsentDialog) {
        val targetUri = pendingConsentUri
        com.example.data.legal.AiPhotoConsentDialog(
            purpose = com.example.data.legal.AiConsentPurpose.PAYMENT_SCAN,
            isSpanish = strings.cancel == "Cancelar",
            onAccept = {
                com.example.data.legal.AiPrivacyConsentStore.recordConsent(
                    context,
                    com.example.data.legal.AiConsentPurpose.PAYMENT_SCAN
                )
                showAiConsentDialog = false
                pendingConsentUri = null
                if (targetUri != null) executeAiPaymentScan(targetUri)
            },
            onDecline = {
                showAiConsentDialog = false
                pendingConsentUri = null
                com.example.util.VaultCrypto.deleteTempScanUri(context, targetUri)
            }
        )
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        pendingCameraUri = null
        if (success && uri != null) {
            runAiPaymentScan(uri)
        } else {
            com.example.util.VaultCrypto.deleteTempScanUri(context, uri)
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            runAiPaymentScan(uri)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (initial?.id.isNullOrBlank()) strings.addPaymentMethod else strings.editPaymentMethod,
                    style = MaterialTheme.typography.titleLarge
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = strings.cancel)
                }
            }

            // Snap photo / screenshot of bank info to auto-fill automatically!
            ScanAutoFillCard(
                isScanning = isScanning,
                statusMessage = scanStatus,
                isError = scanIsError,
                onTakePhoto = {
                    val uri = DocumentScannerService.createCameraCaptureUri(context)
                    pendingCameraUri = uri
                    com.example.util.AppLockGuard.suppressNextRelock()
                    cameraLauncher.launch(uri)
                },
                onPickGallery = {
                    com.example.util.AppLockGuard.suppressNextRelock()
                    galleryLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                }
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HorizontalDivider(modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
                Text(
                    text = strings.manualEntryDivider,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                HorizontalDivider(modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PaymentMethodType.entries.forEach { type ->
                    FilterChip(
                        selected = methodType == type,
                        onClick = { methodType = type },
                        label = {
                            Text(
                                if (type == PaymentMethodType.PAGO_MOVIL) strings.methodTypePagoMovil
                                else strings.methodTypeTransfer,
                                maxLines = 1
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = IdgitalNavy,
                            selectedLabelColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    )
                }
            }

            OutlinedTextField(
                value = alias,
                onValueChange = { alias = it; showError = false },
                label = { Text(strings.aliasLabel) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pm_alias_input")
            )

            // Safe clickable bank selector (avoids nested scroll freeze inside ModalBottomSheet!)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { showBankPickerDialog = true }
                    .testTag("pm_bank_selector"),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    BankLogoBadge(
                        bankCode = selectedBank.code,
                        bankName = selectedBank.name,
                        width = 52.dp,
                        height = 36.dp,
                        cornerRadius = 10.dp,
                        horizontalPadding = 4.dp,
                        verticalPadding = 3.dp
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.bankLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "${selectedBank.code} - ${selectedBank.name}",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ArrowDropDown,
                        contentDescription = strings.selectBankTitle,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (methodType == PaymentMethodType.PAGO_MOVIL) {
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text(strings.phoneLabel) },
                    placeholder = { Text("04141234567") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pm_phone_input")
                )
            } else {
                OutlinedTextField(
                    value = accountNumber,
                    onValueChange = { accountNumber = it },
                    label = { Text(strings.accountNumberLabel) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // V/E/J/G/P/C prefix chips for Tax ID / Cédula
            PrefixIdInput(
                prefixes = RIF_PREFIXES,
                selectedPrefix = taxIdPrefix,
                onPrefixChange = { taxIdPrefix = it },
                numberValue = taxIdDigits,
                onNumberChange = { taxIdDigits = it; showError = false },
                label = strings.taxIdLabel,
                placeholder = "20123456",
                inputTestTag = "pm_tax_id_input"
            )

            OutlinedTextField(
                value = holderName,
                onValueChange = { holderName = it; showError = false },
                label = { Text(strings.holderNameLabel) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(strings.setAsPrimary, style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = primary, onCheckedChange = { primary = it })
                }
            }

            if (showError) {
                Text(strings.requiredFieldError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            Button(
                onClick = {
                    val formattedTaxId = formatPrefixedId(taxIdPrefix, taxIdDigits)
                    if (alias.isBlank() || formattedTaxId.isBlank() || holderName.isBlank()) {
                        showError = true
                    } else {
                        onSave(
                            PaymentMethod(
                                id = initial?.id.orEmpty(),
                                alias = alias.trim(),
                                methodType = methodType.name,
                                bankCode = selectedBank.code,
                                bankName = selectedBank.name,
                                phoneNumber = phone.trim(),
                                taxId = formattedTaxId,
                                accountNumber = accountNumber.trim(),
                                holderName = holderName.trim(),
                                primaryMethod = primary
                            )
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("save_payment_method_button"),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(strings.save, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
        }
    }

    if (showBankPickerDialog) {
        BankPickerDialog(
            selectedBank = selectedBank,
            onSelect = { bank ->
                selectedBank = bank
                showBankPickerDialog = false
            },
            onDismiss = { showBankPickerDialog = false }
        )
    }
}

@Composable
private fun BankPickerDialog(
    selectedBank: BankInfo,
    onSelect: (BankInfo) -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalAppStrings.current
    var query by remember { mutableStateOf("") }
    val filtered = remember(query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) VenezuelanBanks.list
        else VenezuelanBanks.list.filter {
            it.code.contains(q) || it.name.lowercase().contains(q)
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = strings.selectBankTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = strings.cancel)
                    }
                }

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(strings.searchBankHint) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(filtered, key = { it.code }) { bank ->
                        val isSelected = bank.code == selectedBank.code
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelect(bank) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                BankLogoBadge(
                                    bankCode = bank.code,
                                    bankName = bank.name,
                                    width = 54.dp,
                                    height = 34.dp,
                                    cornerRadius = 9.dp,
                                    horizontalPadding = 4.dp,
                                    verticalPadding = 3.dp
                                )
                                Text(
                                    text = bank.code,
                                    fontFamily = JetBrainsMono,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = bank.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

