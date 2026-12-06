package com.gamestation.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val GsBlack = Color(0xFF0B0D12)
val GsRed = Color(0xFFE24B4A)
val GsGrayText = Color(0xFFB8B8B8)

@Composable
fun GameStationTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            background = GsBlack,
            surface = GsBlack,
            primary = GsRed,
            onBackground = Color.White,
            onSurface = Color.White
        ),
        content = content
    )
}
