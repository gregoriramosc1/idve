package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.legal.LegalPolicies
import com.example.data.legal.LegalPolicyType
import com.example.data.model.AppLanguage
import com.example.ui.i18n.*
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.IdgitalNavy
import com.example.ui.theme.IdgitalSlate
import com.example.ui.theme.VerifiedEmerald

@Composable
fun LegalPolicyViewerScreen(
    initialPolicy: LegalPolicyType,
    language: AppLanguage = AppLanguage.ES,
    onClose: () -> Unit
) {
    BackHandler { onClose() }
    val strings = LocalAppStrings.current
    var activeType by remember(initialPolicy) { mutableStateOf(initialPolicy) }
    val policy = remember(activeType, language) { LegalPolicies.getDocument(activeType, language) }
    val allPolicies = remember(language) { LegalPolicies.all(language) }

    val policyIcon = when (activeType) {
        LegalPolicyType.TERMS -> Icons.Rounded.Description
        LegalPolicyType.PRIVACY -> Icons.Rounded.PrivacyTip
        LegalPolicyType.DATA_PROTECTION -> Icons.Rounded.Shield
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
                .align(Alignment.TopCenter)
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("legal_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = strings.cancel
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = policy.shortTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "${strings.versionLabel} ${policy.version} · ${policy.effectiveDate}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Policy switcher tabs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                allPolicies.forEach { item ->
                    val selected = item.type == activeType
                    FilterChip(
                        selected = selected,
                        onClick = { activeType = item.type },
                        label = { Text(item.shortTitle, maxLines = 1) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = IdgitalNavy,
                            selectedLabelColor = Color.White
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("legal_tab_${item.type.name.lowercase()}")
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = IdgitalNavy
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color.White.copy(alpha = 0.14f),
                                modifier = Modifier.size(46.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = policyIcon,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = policy.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Text(
                                    text = policy.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.8f),
                                    lineHeight = 18.sp
                                )
                            }
                        }
                    }
                }

                items(policy.sections, key = { it.heading }) { section ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = section.heading,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = section.body,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                lineHeight = 20.sp
                            )
                        }
                    }
                }

                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = VerifiedEmerald.copy(alpha = 0.1f),
                        border = BorderStroke(1.dp, VerifiedEmerald.copy(alpha = 0.25f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.VerifiedUser,
                                contentDescription = null,
                                tint = VerifiedEmerald,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = if (language == AppLanguage.ES) {
                                    "iDve · Identidad Digital Venezolana · Documento legal versión ${policy.version}"
                                } else {
                                    "iDve · Identidad Digital Venezolana · Legal document version ${policy.version}"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LegalConsentCheckboxRow(
    accepted: Boolean,
    showError: Boolean,
    onAcceptedChange: (Boolean) -> Unit,
    onOpenPolicy: (LegalPolicyType) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val borderColor = when {
        showError && !accepted -> AlertCrimson.copy(alpha = 0.7f)
        accepted -> VerifiedEmerald.copy(alpha = 0.45f)
        else -> Color(0xFFE2E8F0)
    }
    val containerColor = when {
        showError && !accepted -> AlertCrimson.copy(alpha = 0.06f)
        accepted -> VerifiedEmerald.copy(alpha = 0.06f)
        else -> Color(0xFFF8FAFC)
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 6.dp, end = 12.dp, top = 6.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                Checkbox(
                    checked = accepted,
                    onCheckedChange = onAcceptedChange,
                    colors = CheckboxDefaults.colors(
                        checkedColor = IdgitalNavy,
                        uncheckedColor = if (showError && !accepted) AlertCrimson else IdgitalSlate
                    ),
                    modifier = Modifier.testTag("legal_consent_checkbox")
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = strings.legalConsentIntro,
                        style = MaterialTheme.typography.bodySmall,
                        color = IdgitalNavy,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 16.sp,
                        modifier = Modifier.clickable { onAcceptedChange(!accepted) }
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        PolicyInlineLink(
                            text = strings.legalTermsShort,
                            tag = "open_terms_link",
                            onClick = { onOpenPolicy(LegalPolicyType.TERMS) }
                        )
                        PolicyInlineLink(
                            text = strings.legalPrivacyShort,
                            tag = "open_privacy_link",
                            onClick = { onOpenPolicy(LegalPolicyType.PRIVACY) }
                        )
                        PolicyInlineLink(
                            text = strings.legalDataProtectionShort,
                            tag = "open_data_protection_link",
                            onClick = { onOpenPolicy(LegalPolicyType.DATA_PROTECTION) }
                        )
                    }
                }
            }
            if (showError && !accepted) {
                Text(
                    text = strings.legalConsentRequiredError,
                    style = MaterialTheme.typography.labelSmall,
                    color = AlertCrimson,
                    modifier = Modifier.padding(start = 12.dp, top = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun PolicyInlineLink(
    text: String,
    tag: String,
    onClick: () -> Unit
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(
            fontWeight = FontWeight.Bold,
            textDecoration = TextDecoration.Underline
        ),
        color = IdgitalNavy,
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 2.dp)
            .testTag(tag)
    )
}
