package com.gamestation.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.gamestation.app.audio.SoundFx
import com.gamestation.app.data.Game
import java.io.File

@Composable
fun CatalogScreen(
    games: List<Game>,
    gamesFolder: String,
    status: String,
    onRefresh: () -> Unit,
    onSettings: () -> Unit,
    onPlay: (Game) -> Unit
) {
    var focusedPath by remember { mutableStateOf<String?>(null) }
    val focused = games.firstOrNull { it.romPath == focusedPath } ?: games.firstOrNull()

    Column(Modifier.fillMaxSize().background(GsBlack)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 48.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "GAMESTATION",
                color = GsRed, fontSize = 20.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            if (status.isNotBlank()) {
                Text(status, color = GsGrayText, fontSize = 12.sp, modifier = Modifier.padding(end = 16.dp))
            }
            HeaderButton("Configurações", onSettings)
            Spacer(Modifier.width(8.dp))
            HeaderButton("Atualizar capas", onRefresh)
        }

        if (games.isEmpty()) {
            EmptyState(gamesFolder)
            return@Column
        }

        Hero(focused, Modifier.weight(0.42f))

        LazyColumn(Modifier.weight(0.58f), contentPadding = PaddingValues(bottom = 24.dp)) {
            items(games.groupBy { it.console.label }.toList(), key = { it.first }) { (label, list) ->
                Text(
                    label, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(start = 48.dp, top = 8.dp, bottom = 8.dp)
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 48.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(list, key = { it.romPath }) { game ->
                        GameCard(game, onFocus = { focusedPath = game.romPath }, onClick = { onPlay(game) })
                    }
                }
            }
        }
    }
}

@Composable
private fun Hero(game: Game?, modifier: Modifier) {
    Column(modifier.fillMaxWidth().padding(horizontal = 48.dp), verticalArrangement = Arrangement.Center) {
        Text(game?.title.orEmpty(), color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(6.dp))
        Text(game?.console?.label.orEmpty(), color = GsGrayText, fontSize = 14.sp)
        Spacer(Modifier.height(10.dp))
        Text(
            game?.description?.ifBlank { "Sem descrição ainda." }.orEmpty(),
            color = GsGrayText, fontSize = 15.sp, maxLines = 3, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 560.dp)
        )
    }
}

@Composable
private fun GameCard(game: Game, onFocus: () -> Unit, onClick: () -> Unit) {
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (isFocused) 1.08f else 1f, label = "scale")
    val shape = RoundedCornerShape(6.dp)

    Box(
        Modifier
            .width(130.dp).aspectRatio(3f / 4f)
            .scale(scale)
            .clip(shape)
            .border(if (isFocused) 3.dp else 0.dp, Color.White, shape)
            .background(Color(0xFF1F1F1F))
            .onFocusChanged { isFocused = it.isFocused; if (it.isFocused) { SoundFx.tick(); onFocus() } }
            .clickable { SoundFx.select(); onClick() },
        contentAlignment = Alignment.Center
    ) {
        if (game.coverPath != null) {
            AsyncImage(File(game.coverPath), game.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Text(
                game.title + "\nSem capa", color = GsGrayText, fontSize = 12.sp,
                modifier = Modifier.padding(10.dp)
            )
        }
    }
}

@Composable
private fun HeaderButton(label: String, onClick: () -> Unit) {
    var isFocused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(4.dp)
    Box(
        Modifier
            .clip(shape)
            .border(if (isFocused) 2.dp else 1.dp, if (isFocused) Color.White else Color(0xFF444444), shape)
            .onFocusChanged { isFocused = it.isFocused }
            .clickable { SoundFx.select(); onClick() }
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(label, color = Color.White, fontSize = 12.sp)
    }
}

@Composable
private fun EmptyState(folder: String) {
    Column(Modifier.fillMaxSize().padding(48.dp), verticalArrangement = Arrangement.Center) {
        Text("Adicione seus primeiros jogos", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        Text("Copie os arquivos para esta pasta da TV:", color = GsGrayText, fontSize = 15.sp)
        Text(folder, color = Color.White, fontSize = 15.sp)
    }
}
