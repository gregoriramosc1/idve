package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.ui.theme.IdgitalNavy
import com.example.ui.theme.JetBrainsMono

fun bankLogoResId(bankCode: String): Int? = when (bankCode.trim()) {
    "0102" -> R.drawable.bank_0102
    "0104" -> R.drawable.bank_0104
    "0105" -> R.drawable.bank_0105
    "0108" -> R.drawable.bank_0108
    "0114" -> R.drawable.bank_0114
    "0115" -> R.drawable.bank_0115
    "0128" -> R.drawable.bank_0128
    "0134" -> R.drawable.bank_0134
    "0137" -> R.drawable.bank_0137
    "0138" -> R.drawable.bank_0138
    "0151" -> R.drawable.bank_0151
    "0156" -> R.drawable.bank_0156
    "0157" -> R.drawable.bank_0157
    "0163" -> R.drawable.bank_0163
    "0166" -> R.drawable.bank_0166
    "0168" -> R.drawable.bank_0168
    "0169" -> R.drawable.bank_0169
    "0171" -> R.drawable.bank_0171
    "0172" -> R.drawable.bank_0172
    "0174" -> R.drawable.bank_0174
    "0175" -> R.drawable.bank_0175
    "0177" -> R.drawable.bank_0177
    "0178" -> R.drawable.bank_0178
    "0191" -> R.drawable.bank_0191
    else -> null
}

/**
 * Renders the transparent Venezuelan bank logo inside a crisp light surface badge
 * so dark wordmarks stay legible across both Light and Dark Material 3 themes.
 */
@Composable
fun BankLogoBadge(
    bankCode: String,
    bankName: String,
    modifier: Modifier = Modifier,
    width: Dp = 60.dp,
    height: Dp = 40.dp,
    cornerRadius: Dp = 12.dp,
    horizontalPadding: Dp = 6.dp,
    verticalPadding: Dp = 4.dp
) {
    val logoRes = bankLogoResId(bankCode)
    if (logoRes != null) {
        val previewPainter = if (LocalInspectionMode.current) painterResource(logoRes) else null
        Surface(
            modifier = modifier
                .width(width)
                .height(height),
            shape = RoundedCornerShape(cornerRadius),
            color = Color.White,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = horizontalPadding, vertical = verticalPadding),
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = logoRes,
                    contentDescription = bankName.ifBlank { bankCode },
                    placeholder = previewPainter,
                    error = previewPainter,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    } else {
        Surface(
            modifier = modifier
                .width(width)
                .height(height),
            shape = RoundedCornerShape(cornerRadius),
            color = IdgitalNavy
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(IdgitalNavy),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = bankCode.ifBlank { "BCO" },
                    fontFamily = JetBrainsMono,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }
    }
}
