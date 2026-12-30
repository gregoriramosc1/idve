package com.example.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CurrencyExchange
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.kyc.KycEligibility
import com.example.data.kyc.KycRecord
import com.example.data.kyc.KycStatus
import com.example.data.kyc.evaluateKycEligibility
import com.example.data.model.DigitalDocument
import com.example.data.model.ParcelShipment
import com.example.data.model.PaymentMethod
import com.example.data.network.BcvRates
import com.example.ui.components.BankLogoBadge
import com.example.ui.components.CarrierLogoImage
import com.example.ui.components.DocumentCredentialCard
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.IdgitalIsotipo
import com.example.ui.components.SharePaymentBottomSheet
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.IdgitalNavy
import com.example.ui.theme.IdgitalNavySoft
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.VerifiedEmerald
import com.example.ui.theme.WarningAmber
import com.example.util.Formatters
import com.example.util.ShareHelper
import com.example.viewmodel.DataUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun HomeScreen(
    displayName: String,
    documentsState: DataUiState<List<DigitalDocument>>,
    paymentMethodsState: DataUiState<List<PaymentMethod>>,
    shipmentsState: DataUiState<List<ParcelShipment>> = DataUiState.Success(emptyList()),
    bcvRates: BcvRates,
    isSyncingBcv: Boolean,
    onSyncBcv: () -> Unit,
    onLockWallet: () -> Unit,
    onOpenSettings: () -> Unit,
    onSeeAllDocuments: () -> Unit,
    onAddDocument: () -> Unit,
    onSelectDocument: (DigitalDocument) -> Unit,
    onSeeAllPayments: () -> Unit,
    onAddPaymentMethod: () -> Unit,
    onSeeAllShipments: () -> Unit = {},
    onAddShipment: () -> Unit = {},
    onQuickPresetClick: (amount: String, concept: String) -> Unit,
    kycRecord: KycRecord = KycRecord(),
    onOpenKyc: () -> Unit = {},
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    var shareMethod by remember { mutableStateOf<PaymentMethod?>(null) }

    val documents = (documentsState as? DataUiState.Success)?.data.orEmpty()
    val methods = (paymentMethodsState as? DataUiState.Success)?.data.orEmpty()
    val activeShipments = remember(shipmentsState) {
        ((shipmentsState as? DataUiState.Success)?.data.orEmpty())
            .filter { it.parsedStatus.isActive }
    }

    val firstName = remember(displayName) {
        displayName.trim().substringBefore(" ").ifBlank { "Usuario" }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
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
                bottom = 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Top Bar Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        IdgitalIsotipo(size = 50.dp)
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "${strings.greetingHello}, $firstName",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = strings.tagline,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilledTonalIconButton(
                            onClick = onLockWallet,
                            modifier = Modifier.testTag("home_lock_wallet_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = strings.lockWallet,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        FilledTonalIconButton(
                            onClick = onOpenSettings,
                            modifier = Modifier.testTag("home_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = strings.settingsTitle,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // Live BCV Official Rate Hero Card
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize()
                        .testTag("bcv_rate_hero_card"),
                    shape = RoundedCornerShape(24.dp),
                    color = IdgitalNavy,
                    shadowElevation = 6.dp
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .drawWithCache {
                                val heroBrush = Brush.linearGradient(
                                    colors = listOf(IdgitalNavy, IdgitalNavySoft, Color(0xFF13264A))
                                )
                                onDrawBehind { drawRect(brush = heroBrush) }
                            }
                            .padding(20.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Color.White.copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.CurrencyExchange,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Column {
                                        Text(
                                            text = strings.bcvOfficialRate,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = Color.White
                                        )
                                        Text(
                                            text = bcvRates.lastUpdatedLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White.copy(alpha = 0.72f)
                                        )
                                    }
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = when {
                                            bcvRates.isManualOverride -> WarningAmber.copy(alpha = 0.25f)
                                            bcvRates.isLive -> VerifiedEmerald.copy(alpha = 0.25f)
                                            else -> Color.White.copy(alpha = 0.15f)
                                        }
                                    ) {
                                        Text(
                                            text = when {
                                                bcvRates.isManualOverride -> strings.manualRateBadge
                                                bcvRates.isLive -> strings.liveRateBadge
                                                else -> strings.bcvReferenceBadge
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = onSyncBcv,
                                        enabled = !isSyncingBcv,
                                        modifier = Modifier.testTag("sync_bcv_button")
                                    ) {
                                        if (isSyncingBcv) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(18.dp),
                                                color = Color.White,
                                                strokeWidth = 2.dp
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Rounded.Refresh,
                                                contentDescription = strings.syncBcv,
                                                tint = Color.White
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Surface(
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(16.dp),
                                    color = Color.White.copy(alpha = 0.1f)
                                ) {
                                    Column(modifier = Modifier.padding(14.dp)) {
                                        Text(
                                            text = "USD / VES",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White.copy(alpha = 0.72f)
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = Formatters.formatRate(bcvRates.usdToVes),
                                            fontFamily = JetBrainsMono,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                            maxLines = 1
                                        )
                                    }
                                }
                                Surface(
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(16.dp),
                                    color = Color.White.copy(alpha = 0.1f)
                                ) {
                                    Column(modifier = Modifier.padding(14.dp)) {
                                        Text(
                                            text = "EUR / VES",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White.copy(alpha = 0.72f)
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = Formatters.formatRate(bcvRates.eurToVes),
                                            fontFamily = JetBrainsMono,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // KYC Identity Verification Status Card (hidden on Home once verified; still accessible in Settings)
            if (!kycRecord.isVerified) {
                item {
                    val eligibility by produceState(
                        initialValue = KycEligibility(),
                        key1 = documents
                    ) {
                        value = withContext(Dispatchers.IO) { evaluateKycEligibility(documents) }
                    }
                    val kycStrings = strings.kyc
                    val isReady = eligibility.canStartFaceCheck
                    val accent = when {
                        isReady -> IdgitalNavy
                        kycRecord.status == KycStatus.REJECTED -> WarningAmber
                        else -> IdgitalNavy
                    }
                    val badgeText = when {
                        isReady -> kycStrings.badgeReady
                        kycRecord.status == KycStatus.REJECTED -> kycStrings.badgeRejected
                        else -> "${eligibility.completedPrerequisites}/2"
                    }
                    val subtitleText = when {
                        isReady -> kycStrings.homeCardSubtitleReady
                        else -> kycStrings.homeCardSubtitlePending.format(eligibility.completedPrerequisites)
                    }

                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant
                        ),
                        tonalElevation = 1.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable(onClick = onOpenKyc)
                            .testTag("home_kyc_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(accent.copy(alpha = 0.12f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Shield,
                                    contentDescription = kycStrings.title,
                                    tint = accent,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = kycStrings.homeCardTitle,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = accent.copy(alpha = 0.14f)
                                    ) {
                                        Text(
                                            text = badgeText,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = accent,
                                            maxLines = 1,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = subtitleText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = kycStrings.homeCardCtaStart,
                                tint = accent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // Digital IDs Section
            item {
                SectionHeaderRow(
                    title = strings.myDigitalIds,
                    actionLabel = strings.seeAll,
                    onAction = onSeeAllDocuments
                )
            }

            item {
                when (documentsState) {
                    is DataUiState.Loading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(140.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                    is DataUiState.Error -> {
                        Text(
                            text = documentsState.message,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    is DataUiState.Success -> {
                        if (documents.isEmpty()) {
                            EmptyStateCard(
                                icon = Icons.Rounded.Badge,
                                title = strings.emptyDocsTitle,
                                description = strings.emptyDocsDesc,
                                primaryActionLabel = strings.addFirstDoc,
                                onPrimaryAction = onAddDocument,
                                testTag = "home_add_first_doc_button"
                            )
                        } else {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                items(
                                    items = documents.take(6),
                                    key = { it.id },
                                    contentType = { "doc_card" }
                                ) { doc ->
                                    DocumentCredentialCard(
                                        document = doc,
                                        onClick = { onSelectDocument(doc) },
                                        compact = true,
                                        modifier = Modifier.width(if (isWide) 310.dp else 284.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Quick Fees & Payments Chips
            item {
                Text(
                    text = strings.quickPaymentsTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(Modifier.height(10.dp))
                val presets = remember(strings) {
                    listOf(
                        Triple(strings.presetFine, "15", "$15"),
                        Triple(strings.presetLicense, "10", "$10"),
                        Triple(strings.presetSeniat, "5", "$5"),
                        Triple(strings.presetStamp, "2", "$2"),
                        Triple(strings.presetGuild, "20", "$20"),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    presets.forEach { (label, amountStr, displayUsd) ->
                        val amountVes = (amountStr.toDoubleOrNull() ?: 0.0) * bcvRates.usdToVes
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onQuickPresetClick(amountStr, label) }
                                .testTag("quick_preset_$amountStr"),
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1
                                )
                                Text(
                                    text = "$displayUsd · ${Formatters.formatVes(amountVes)}",
                                    fontFamily = JetBrainsMono,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // Saved Payment Methods Section
            item {
                SectionHeaderRow(
                    title = strings.savedPaymentMethods,
                    actionLabel = strings.seeAll,
                    onAction = onSeeAllPayments
                )
            }

            item {
                if (methods.isEmpty()) {
                    EmptyStateCard(
                        icon = Icons.Rounded.AccountBalance,
                        title = strings.emptyPaymentsTitle,
                        description = strings.emptyPaymentsDesc,
                        primaryActionLabel = strings.addFirstMethod,
                        onPrimaryAction = onAddPaymentMethod,
                        testTag = "home_add_first_method_button"
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        methods.take(3).forEach { method ->
                            HomePaymentMethodRow(
                                method = method,
                                onCopy = {
                                    ShareHelper.copyToClipboard(
                                        context,
                                        method.alias,
                                        ShareHelper.formatPaymentMethodText(method),
                                        strings.copied
                                    )
                                },
                                onShare = { shareMethod = method }
                            )
                        }
                    }
                }
            }

            // Active parcel shipments shortcut
            item {
                val s = strings.shipments
                SectionHeaderRow(
                    title = s.homeSectionTitle,
                    actionLabel = strings.seeAll,
                    onAction = onSeeAllShipments
                )
            }

            item {
                val s = strings.shipments
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    tonalElevation = 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable {
                            if (activeShipments.isEmpty()) onAddShipment() else onSeeAllShipments()
                        }
                        .testTag("home_shipments_summary_card")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (activeShipments.isNotEmpty()) {
                            CarrierLogoImage(
                                carrier = activeShipments.first().parsedCarrier,
                                width = 62.dp,
                                height = 30.dp,
                                contentDescription = activeShipments.first().effectiveCarrierName
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(IdgitalNavy.copy(alpha = 0.1f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.LocalShipping,
                                    contentDescription = s.title,
                                    tint = IdgitalNavy,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (activeShipments.isEmpty()) {
                                    s.emptyTitle
                                } else {
                                    "${activeShipments.size} ${s.homeActiveBadge}"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (activeShipments.isEmpty()) {
                                    s.addFirstCta
                                } else {
                                    val first = activeShipments.first()
                                    "${first.effectiveCarrierName} · ${first.trackingNumber}"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = if (activeShipments.isEmpty()) Icons.Rounded.Add else Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = null,
                            tint = IdgitalNavy,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }

    shareMethod?.let { method ->
        SharePaymentBottomSheet(
            method = method,
            onDismiss = { shareMethod = null }
        )
    }
}

@Composable
private fun SectionHeaderRow(
    title: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f)
        )
        TextButton(
            onClick = onAction,
            modifier = Modifier.height(48.dp)
        ) {
            Text(text = actionLabel, maxLines = 1)
            Spacer(Modifier.width(4.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun HomePaymentMethodRow(
    method: PaymentMethod,
    onCopy: () -> Unit,
    onShare: () -> Unit
) {
    val strings = LocalAppStrings.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("home_payment_card_${method.id}"),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            BankLogoBadge(
                bankCode = method.bankCode,
                bankName = method.bankName,
                width = 58.dp,
                height = 40.dp,
                cornerRadius = 11.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = method.alias,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${method.bankCode} · ${method.bankName} · ${method.phoneNumber.ifBlank { method.taxId }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onCopy) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = strings.copyAllFormatted,
                    modifier = Modifier.size(20.dp)
                )
            }
            FilledTonalIconButton(onClick = onShare) {
                Icon(
                    imageVector = Icons.Rounded.Share,
                    contentDescription = strings.shareData,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
