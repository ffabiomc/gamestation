package com.gamestation.app.ui

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gamestation.app.data.Game

@Composable
fun StorageScreen(entries: List<Game>, sizes: Map<String, Long>, onSelect: (Game) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val back = remember { FocusRequester() }
    val total = entries.sumOf { sizes[it.romPath] ?: 0 }
    BackHandler(onBack = onBack)
    LaunchedEffect(entries.size) { back.requestFocus() }
    Column(Modifier.fillMaxSize().background(GsBlack).safeDrawingPadding().padding(28.dp)) {
        Text("Jogos baixados", color = Color.White, fontSize = 24.sp)
        Text("${entries.size} jogos · ${Formatter.formatFileSize(context, total)}", color = GsGrayText)
        SettingRow("Voltar", "", Modifier.focusRequester(back), onBack)
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(entries, key = { it.romPath }) { game ->
                val size = sizes[game.romPath]?.let { Formatter.formatFileSize(context, it) }.orEmpty()
                SettingRow(game.title, size) { onSelect(game) }
            }
        }
    }
}
