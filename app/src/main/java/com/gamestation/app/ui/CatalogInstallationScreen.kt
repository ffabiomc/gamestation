package com.gamestation.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gamestation.app.data.OfflineCatalog

@Composable
fun CatalogInstallationScreen(
    progress: OfflineCatalog.Progress?,
    error: String,
    running: Boolean,
    requiredSpace: String,
    onRetry: () -> Unit,
    onImport: () -> Unit,
    onBack: () -> Unit
) {
    val first = remember { FocusRequester() }
    BackHandler(onBack = onBack)
    LaunchedEffect(running) { first.requestFocus() }
    Box(Modifier.fillMaxSize().background(GsBlack).safeDrawingPadding().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 620.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            GameStationWordmark(32.sp)
            Text("Instalando catálogo de SNES", color = Color.White, fontSize = 23.sp)
            if (requiredSpace.isNotBlank()) Text("Espaço livre necessário no início: $requiredSpace", color = GsGrayText)
            if (running) {
                val fraction = progress?.fraction?.coerceIn(0f, 1f) ?: 0f
                LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth(), color = BrandCyan)
                Text("${progress?.phase ?: "Preparando catálogo"} · ${(fraction * 100).toInt()}%", color = Color.White)
                Button(onClick = onBack, modifier = Modifier.focusRequester(first)) { Text("Cancelar") }
            } else {
                if (error.isNotBlank()) Text(error, color = Color.White)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onRetry, modifier = Modifier.focusRequester(first)) { Text("Tentar novamente") }
                    Button(onClick = onImport) { Text("Importar ZIP") }
                }
                Button(onClick = onBack) { Text("Abrir meus jogos") }
            }
        }
    }
}
