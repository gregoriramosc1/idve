package com.example.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.DocumentCategory
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.AlertCrimson
import com.example.ui.theme.IdgitalNavy
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.VerifiedEmerald

val RIF_PREFIXES = listOf("V", "E", "J", "G", "P", "C")
val CEDULA_PREFIXES = listOf("V", "E")

data class EntityLogoSpec(
    val resId: Int,
    val lightResId: Int,
    val contentDescription: String,
    val darkSurface: Boolean = false,
    val logoWidth: Dp,
    val logoHeight: Dp
)

fun resolveEntityLogo(category: DocumentCategory, issuer: String): EntityLogoSpec? {
    val normIssuer = issuer.trim().lowercase()
    return when {
        normIssuer.contains("seniat") || category == DocumentCategory.RIF -> EntityLogoSpec(
            resId = R.drawable.logo_seniat,
            lightResId = R.drawable.logo_seniat_light,
            contentDescription = "SENIAT",
            logoWidth = 76.dp,
            logoHeight = 52.dp
        )
        normIssuer.contains("saime") || category == DocumentCategory.CEDULA -> EntityLogoSpec(
            resId = R.drawable.logo_saime,
            lightResId = R.drawable.logo_saime_light,
            contentDescription = "SAIME",
            logoWidth = 112.dp,
            logoHeight = 36.dp
        )
        normIssuer.contains("intt") ||
            category == DocumentCategory.LICENCIA ||
            category == DocumentCategory.VEHICULO -> EntityLogoSpec(
            resId = R.drawable.logo_intt,
            lightResId = R.drawable.logo_intt_light,
            contentDescription = "INTT",
            logoWidth = 114.dp,
            logoHeight = 37.dp
        )
        normIssuer.contains("saren") || category == DocumentCategory.ACADEMICO -> EntityLogoSpec(
            resId = R.drawable.logo_saren,
            lightResId = R.drawable.logo_saren_light,
            contentDescription = "SAREN",
            logoWidth = 108.dp,
            logoHeight = 32.dp
        )
        normIssuer.contains("sacs") || normIssuer.contains("mpps") || normIssuer.contains("contraloría") || normIssuer.contains("contraloria") || category == DocumentCategory.GREMIAL -> EntityLogoSpec(
            resId = R.drawable.logo_sacs,
            lightResId = R.drawable.logo_sacs_light,
            contentDescription = "SACS",
            logoWidth = 84.dp,
            logoHeight = 46.dp
        )
        normIssuer.contains("ivss") || normIssuer.contains("seguros sociales") || category == DocumentCategory.IVSS -> EntityLogoSpec(
            resId = R.drawable.logo_ivss,
            lightResId = R.drawable.logo_ivss_light,
            contentDescription = "IVSS",
            logoWidth = 42.dp,
            logoHeight = 42.dp
        )
        else -> null
    }
}

@Composable
fun EntityLogoBadge(
    category: DocumentCategory,
    issuer: String,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onDarkBackground: Boolean = true
) {
    val spec = resolveEntityLogo(category, issuer)
    if (spec != null) {
        val w = if (compact) spec.logoWidth * 0.84f else spec.logoWidth
        val h = if (compact) spec.logoHeight * 0.84f else spec.logoHeight
        val useLightLogo = onDarkBackground || MaterialTheme.colorScheme.surface.luminance() < 0.45f
        Image(
            painter = painterResource(id = if (useLightLogo) spec.lightResId else spec.resId),
            contentDescription = spec.contentDescription,
            contentScale = ContentScale.Fit,
            alignment = Alignment.CenterStart,
            modifier = modifier
                .width(w)
                .height(h)
        )
    } else {
        Box(
            modifier = modifier
                .size(if (compact) 32.dp else 36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(if (onDarkBackground) Color.White.copy(alpha = 0.16f) else MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = category.icon(),
                contentDescription = issuer,
                tint = if (onDarkBackground) Color.White else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

fun parsePrefixedId(raw: String, allowedPrefixes: List<String>, defaultPrefix: String = "V"): Pair<String, String> {
    val cleaned = raw.trim().uppercase()
    if (cleaned.isBlank()) return defaultPrefix to ""
    val firstChar = cleaned.first().toString()
    return if (firstChar in allowedPrefixes) {
        val rest = cleaned.drop(1).removePrefix("-").trim()
        firstChar to rest
    } else {
        defaultPrefix to cleaned
    }
}

fun formatPrefixedId(prefix: String, digits: String): String {
    val cleanDigits = digits.trim()
    return if (cleanDigits.isBlank()) "" else "$prefix-$cleanDigits"
}

@Composable
fun PrefixIdInput(
    prefixes: List<String>,
    selectedPrefix: String,
    onPrefixChange: (String) -> Unit,
    numberValue: String,
    onNumberChange: (String) -> Unit,
    label: String,
    placeholder: String,
    modifier: Modifier = Modifier,
    inputTestTag: String = "prefixed_id_input"
) {
    val strings = LocalAppStrings.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = strings.prefixLabel,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            prefixes.forEach { prefix ->
                val selected = selectedPrefix == prefix
                FilterChip(
                    selected = selected,
                    onClick = { onPrefixChange(prefix) },
                    label = {
                        Text(
                            text = "$prefix-",
                            fontFamily = JetBrainsMono,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = IdgitalNavy,
                        selectedLabelColor = Color.White
                    ),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("prefix_chip_$prefix")
                )
            }
        }
        OutlinedTextField(
            value = numberValue,
            onValueChange = onNumberChange,
            label = { Text(label) },
            placeholder = { Text(placeholder) },
            prefix = {
                Text(
                    text = "$selectedPrefix-",
                    fontFamily = JetBrainsMono,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(inputTestTag)
        )
    }
}

@Composable
fun ScanAutoFillCard(
    isScanning: Boolean,
    statusMessage: String?,
    isError: Boolean,
    onTakePhoto: () -> Unit,
    onPickGallery: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.18f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.scanPhotoTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = strings.scanPhotoDesc,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (isScanning) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.5.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = statusMessage ?: strings.scanningPhoto,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            } else {
                val fontScale = LocalDensity.current.fontScale
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val stackVertically = maxWidth < 310.dp || fontScale >= 1.15f
                    if (stackVertically) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onTakePhoto,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("scan_take_photo_button"),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = IdgitalNavy,
                                    contentColor = Color.White
                                )
                            ) {
                                Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(strings.takePhotoScan, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = onPickGallery,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("scan_pick_gallery_button"),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp)
                            ) {
                                Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(strings.pickPhotoScan, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onTakePhoto,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("scan_take_photo_button"),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = IdgitalNavy,
                                    contentColor = Color.White
                                )
                            ) {
                                Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(strings.takePhotoScan, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = onPickGallery,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("scan_pick_gallery_button"),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp)
                            ) {
                                Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(strings.pickPhotoScan, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }

            if (!statusMessage.isNullOrBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (isError) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = if (isError) AlertCrimson else VerifiedEmerald,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = statusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isError) AlertCrimson else VerifiedEmerald
                    )
                }
            }
        }
    }
}
