package com.vibrancy.android

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

@Composable
internal fun VibrancyBrand() {
    val ink = MaterialTheme.colorScheme.onSurface
    val wordmark = remember(ink) {
        buildAnnotatedString {
            append("Vibrancy")
            withStyle(SpanStyle(color = ink.copy(alpha = 0.64f), fontSize = 1.2.em)) {
                append(".")
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(
            painterResource(R.drawable.vibrancy_brand),
            colorFilter = ColorFilter.tint(ink),
            contentDescription = null,
            modifier = Modifier.size(17.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            wordmark,
            color = ink,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp, fontStyle = FontStyle.Italic),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
