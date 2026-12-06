package com.gamestation.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gamestation.app.audio.SoundFx
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun SplashScreen(onDone: () -> Unit) {
    val alpha = remember { Animatable(0f) }
    val scale = remember { Animatable(0.85f) }
    val line = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        SoundFx.boot()
        launch { alpha.animateTo(1f, tween(700)) }
        launch { scale.animateTo(1f, tween(900)) }
        delay(500)
        line.animateTo(1f, tween(700))
        delay(1100)
        onDone()
    }

    Box(Modifier.fillMaxSize().background(GsBlack), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "GAMESTATION",
                color = Color.White, fontSize = 44.sp, fontWeight = FontWeight.Medium, letterSpacing = 8.sp,
                modifier = Modifier.graphicsLayer {
                    this.alpha = alpha.value
                    scaleX = scale.value
                    scaleY = scale.value
                }
            )
            Spacer(Modifier.height(14.dp))
            Box(Modifier.height(3.dp).fillMaxWidth(0.02f + 0.28f * line.value).background(GsRed))
        }
    }
}
