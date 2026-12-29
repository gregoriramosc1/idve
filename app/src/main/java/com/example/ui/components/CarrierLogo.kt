package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.ParcelCarrier
import com.example.ui.theme.IdgitalSlate

fun ParcelCarrier.logoResId(): Int? = when (this) {
    ParcelCarrier.MRW -> R.drawable.logo_mrw
    ParcelCarrier.ZOOM -> R.drawable.logo_zoom
    ParcelCarrier.TEALCA -> R.drawable.logo_tealca
    ParcelCarrier.DOMESA -> R.drawable.logo_domesa
    ParcelCarrier.LIBERTY_EXPRESS -> R.drawable.logo_liberty_express
    ParcelCarrier.OTRO -> null
}

/**
 * Renders the transparent courier logo with preserved brand colors.
 * On dark surfaces, adds a subtle crisp light pill so dark navy wordmarks stay legible.
 */
@Composable
fun CarrierLogoImage(
    carrier: ParcelCarrier,
    modifier: Modifier = Modifier,
    width: Dp = 84.dp,
    height: Dp = 32.dp,
    contentDescription: String = carrier.displayName,
    forceLightBackdrop: Boolean = false
) {
    val logoRes = carrier.logoResId()
    val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.45f
    val needsLightBackdrop = logoRes != null && (forceLightBackdrop || isDarkSurface)

    if (logoRes != null) {
        val previewPainter = if (LocalInspectionMode.current) painterResource(logoRes) else null
        Box(
            modifier = modifier
                .then(
                    if (needsLightBackdrop) {
                        Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = 0.95f))
                            .padding(horizontal = 6.dp, vertical = 3.dp)
                    } else {
                        Modifier
                    }
                )
                .width(width)
                .height(height),
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = logoRes,
                contentDescription = contentDescription,
                placeholder = previewPainter,
                error = previewPainter,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }
    } else {
        Box(
            modifier = modifier
                .size(height.coerceAtLeast(32.dp))
                .clip(RoundedCornerShape(10.dp))
                .background(IdgitalSlate.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.LocalShipping,
                contentDescription = contentDescription,
                tint = IdgitalSlate,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
