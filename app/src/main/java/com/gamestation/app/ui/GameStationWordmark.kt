package com.gamestation.app.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

val BrandIce = Color(0xFFF4F6FA)
val BrandCyan = Color(0xFF38D9FF)

private val wordmark = buildAnnotatedString {
    withStyle(SpanStyle(color = BrandIce)) { append("Game") }
    withStyle(SpanStyle(color = BrandCyan)) { append("Station") }
}

@Composable
fun GameStationWordmark(fontSize: TextUnit, modifier: Modifier = Modifier) {
    Text(
        wordmark, modifier = modifier, fontSize = fontSize, fontWeight = FontWeight.Bold,
        letterSpacing = 0.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
    )
}
