package com.gamestation.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gamestation.app.audio.SoundFx
import com.gamestation.app.data.Settings

@Composable
fun SettingsScreen(
    folderSet: Boolean,
    onPickFolder: () -> Unit,
    onClearFolder: () -> Unit,
    onBack: () -> Unit
) {
    var filter by remember { mutableStateOf(Settings.filter) }
    var sharp by remember { mutableStateOf(Settings.sharpness) }
    var aspect by remember { mutableStateOf(Settings.aspect) }
    var lines by remember { mutableStateOf(Settings.scanlines) }
    var sound by remember { mutableStateOf(Settings.soundOn) }
    var nintendo by remember { mutableStateOf(Settings.nintendoLayout) }
    var touch by remember { mutableStateOf(Settings.touchControls) }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocus() }
    BackHandler(onBack = onBack)

    Column(
        Modifier
            .fillMaxSize()
            .background(GsBlack)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 48.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Configurações", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(4.dp))

        SettingRow(
            "Filtro de imagem", listOf("Nenhum", "CRT", "LCD")[filter],
            Modifier.focusRequester(first)
        ) { filter = (filter + 1) % 3; Settings.filter = filter }

        SettingRow("Nitidez dos pixels", listOf("Suave", "Nítido", "Escala inteira")[sharp]) {
            sharp = (sharp + 1) % 3; Settings.sharpness = sharp
        }

        SettingRow("Proporção da imagem", listOf("Tela cheia", "Original do jogo", "4:3", "16:9")[aspect]) {
            aspect = (aspect + 1) % 4; Settings.aspect = aspect
        }

        SettingRow("Linhas de varredura (scanlines)", listOf("Desligadas", "Leves", "Médias", "Fortes")[lines]) {
            lines = (lines + 1) % 4; Settings.scanlines = lines
        }

        SettingRow("Sons do console", if (sound) "Ligados" else "Desligados") {
            sound = !sound; Settings.soundOn = sound
        }

        SettingRow("Layout dos botões", if (nintendo) "Estilo Nintendo (A↔B, X↔Y)" else "Padrão do controle") {
            nintendo = !nintendo; Settings.nintendoLayout = nintendo
        }

        SettingRow("Controles na tela (celular)", if (touch) "Ligados" else "Desligados") {
            touch = !touch; Settings.touchControls = touch
        }

        SettingRow("Pasta dos jogos", if (folderSet) "Pasta escolhida (tocar para trocar)" else "Pasta do app (tocar para escolher)") {
            onPickFolder()
        }

        if (folderSet) {
            SettingRow("Voltar para a pasta do app", "", onClick = onClearFolder)
        }

        SettingRow("Voltar ao catálogo", "", onClick = onBack)

        Spacer(Modifier.height(8.dp))
        Text("GameStation 0.9", color = Color(0xFF777777), fontSize = 12.sp)
        Text("Descrições: Wikipédia (CC BY-SA)", color = Color(0xFF777777), fontSize = 12.sp)
    }
}

@Composable
private fun SettingRow(label: String, value: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(6.dp)
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (focused) Color(0xFF2A2A2A) else Color(0xFF161616))
            .border(if (focused) 2.dp else 0.dp, Color.White, shape)
            .onFocusChanged { if (it.isFocused && !focused) SoundFx.tick(); focused = it.isFocused }
            .clickable { SoundFx.select(); onClick() }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = Color.White, fontSize = 16.sp, modifier = Modifier.weight(1f))
        Text(value, color = Color(0xFFB8B8B8), fontSize = 14.sp)
    }
}
