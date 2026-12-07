package com.gamestation.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImagePainter
import com.gamestation.app.data.Game

@Composable
fun GameDetailsScreen(
    game: Game,
    downloaded: Boolean,
    hasSave: Boolean,
    favorite: Boolean,
    busy: Boolean,
    status: String,
    onDownload: () -> Unit,
    onPlay: () -> Unit,
    onRestart: () -> Unit,
    onFavorite: () -> Unit,
    onRemove: (() -> Unit)?,
    onBack: () -> Unit
) {
    val playable = game.downloadUrl == null || downloaded
    val primary = when {
        !playable -> "Baixar"
        hasSave -> "Continuar"
        else -> "Jogar"
    }
    val primaryFocus = remember { FocusRequester() }
    BackHandler { if (!busy) onBack() }
    LaunchedEffect(game.romPath, busy) { if (!busy) primaryFocus.requestFocus() }

    BoxWithConstraints(Modifier.fillMaxSize().background(GsBlack).safeDrawingPadding()) {
        if (maxWidth >= 640.dp) {
            Row(
                Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(36.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DetailCover(game, Modifier.weight(0.42f).fillMaxHeight(0.88f))
                Column(
                    Modifier.weight(0.58f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DetailInformation(game, downloaded)
                    DetailActions(primary, primaryFocus, favorite, busy, status, playable && hasSave,
                        downloaded, if (playable) onPlay else onDownload, onRestart, onFavorite, onRemove, onBack)
                }
            }
        } else {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                DetailCover(game, Modifier.fillMaxWidth().height(240.dp))
                DetailInformation(game, downloaded)
                DetailActions(primary, primaryFocus, favorite, busy, status, playable && hasSave,
                    downloaded, if (playable) onPlay else onDownload, onRestart, onFavorite, onRemove, onBack)
            }
        }
    }
}

@Composable
private fun DetailCover(game: Game, modifier: Modifier) {
    val painter = rememberGameArtwork(game, 420)
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xFF171717)), contentAlignment = Alignment.Center) {
        when (painter.state) {
            is AsyncImagePainter.State.Success -> Image(
                painter, "Capa de ${game.title}", Modifier.fillMaxSize(), contentScale = ContentScale.Fit
            )
            is AsyncImagePainter.State.Loading -> CircularProgressIndicator(color = GsRed)
            else -> Text(game.title, color = GsGrayText, modifier = Modifier.padding(20.dp))
        }
    }
}

@Composable
private fun DetailInformation(game: Game, downloaded: Boolean) {
    Text(game.title, color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
    Text(listOfNotNull(game.console.label, game.genre).joinToString(" · "), color = GsGrayText, fontSize = 15.sp)
    val availability = when {
        game.downloadUrl == null -> "No dispositivo"
        downloaded -> "Disponível offline"
        else -> "Disponível para baixar"
    }
    Text(availability, color = GsGrayText, fontSize = 14.sp)
    if (game.description.isNotBlank()) {
        Text(game.description, color = Color.White, fontSize = 16.sp)
    }
}

@Composable
private fun DetailActions(
    primary: String, primaryFocus: FocusRequester, favorite: Boolean, busy: Boolean, status: String,
    canRestart: Boolean, downloaded: Boolean, onPrimary: () -> Unit, onRestart: () -> Unit,
    onFavorite: () -> Unit, onRemove: (() -> Unit)?, onBack: () -> Unit
) {
    if (status.isNotBlank()) Text(status, color = Color.White)
    DetailButton(primary, Modifier.focusRequester(primaryFocus), !busy, true, onPrimary)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (canRestart) DetailButton("Reiniciar jogo", enabled = !busy, onClick = onRestart)
        DetailButton("Voltar", enabled = !busy, onClick = onBack)
    }
    DetailButton(if (favorite) "Desfavoritar" else "Favoritar", enabled = !busy, onClick = onFavorite)
    if (downloaded && onRemove != null) DetailButton("Remover download", enabled = !busy, onClick = onRemove)
}

@Composable
private fun DetailButton(
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean,
    primary: Boolean = false,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(8.dp)
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.onFocusChanged { focused = it.isFocused }
            .border(if (focused) 3.dp else 0.dp, if (focused) Color(0xFFFFE081) else Color.Transparent, shape),
        shape = shape,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (primary) GsRed else Color(0xFF272727),
            contentColor = Color.White
        )
    ) { Text(label) }
}
