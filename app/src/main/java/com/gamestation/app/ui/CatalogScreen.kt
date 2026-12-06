package com.gamestation.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Image
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import com.gamestation.app.audio.SoundFx
import com.gamestation.app.data.Game
import com.gamestation.app.data.GameConsole
import com.gamestation.app.data.artworkSources

@Composable
fun CatalogScreen(
    games: List<Game>,
    loading: Boolean,
    status: String,
    favorites: Set<String>,
    recent: List<String>,
    focusReturn: Int,
    isDownloaded: (Game) -> Boolean,
    onAdd: () -> Unit,
    onFavorite: (Game) -> Unit,
    onSettings: () -> Unit,
    onPlay: (Game) -> Unit
) {
    if (loading && games.isEmpty()) {
        Box(Modifier.fillMaxSize().background(GsBlack), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = GsRed)
        }
        return
    }

    var focusedPath by remember { mutableStateOf<String?>(null) }
    var restoredFocus by remember { mutableIntStateOf(focusReturn) }
    var focusedRow by remember { mutableStateOf<String?>(null) }
    var selectedGenre by remember { mutableStateOf<String?>(null) }
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val menuFocus = remember { FocusRequester() }
    val searchFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val filtered = remember(games, query) {
        val term = searchKey(query.trim())
        games.filter { searchKey(it.title).contains(term) }
    }
    val focused = filtered.firstOrNull { it.romPath == focusedPath } ?: filtered.firstOrNull()
    LaunchedEffect(searching) {
        if (searching) {
            searchFocus.requestFocus()
            keyboard?.show()
        } else {
            menuFocus.requestFocus()
        }
    }
    BackHandler(searching || selectedGenre != null) {
        if (searching) {
            keyboard?.hide()
            query = ""
            searching = false
        } else {
            selectedGenre = null
            menuFocus.requestFocus()
        }
    }

    Column(Modifier.fillMaxSize().background(GsBlack).safeDrawingPadding()) {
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
            HeaderAction(
                Modifier.focusRequester(menuFocus).semantics { contentDescription = "Buscar" },
                onClick = { searching = !searching; if (!searching) query = "" }
            ) {
                Canvas(Modifier.size(18.dp)) {
                    val center = Offset(size.width * 0.42f, size.height * 0.42f)
                    val stroke = 1.7.dp.toPx()
                    drawCircle(Color.White, size.minDimension * 0.30f, center, style = Stroke(stroke))
                    drawLine(Color.White, Offset(size.width * 0.64f, size.height * 0.64f),
                        Offset(size.width * 0.91f, size.height * 0.91f), stroke, StrokeCap.Round)
                }
            }
            Spacer(Modifier.width(8.dp))
            HeaderButton("Adicionar jogos", onClick = onAdd)
            Spacer(Modifier.width(8.dp))
            HeaderButton("Configurações", onClick = onSettings)
        }

        if (searching) {
            OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                label = { Text("Nome do jogo") },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp).focusRequester(searchFocus)
            )
        }

        if (games.isEmpty()) return@Column
        if (filtered.isEmpty()) {
            Text("Nenhum jogo encontrado", color = Color.White, modifier = Modifier.padding(32.dp))
            return@Column
        }

        val genres = remember(games) {
            games.filter { it.genre != null }.groupBy { requireNotNull(it.genre) }.toSortedMap()
        }
        val category = selectedGenre
        val sections = when {
            searching -> listOf("Resultados" to filtered)
            category != null -> listOf(category to genres[category].orEmpty())
            else -> listOf(
                "Continuar jogando" to recent.mapNotNull { path -> games.firstOrNull { it.romPath == path } },
                "Favoritos" to games.filter { it.romPath in favorites },
                "Baixados" to games.filter { it.downloadUrl != null && isDownloaded(it) },
                "Meus jogos" to games.filter { it.downloadUrl == null },
                "PSP" to games.filter { it.console == GameConsole.PSP },
                "PlayStation" to games.filter { it.console == GameConsole.PS1 }
            ) + genres.toList() + ("Todos os jogos" to games)
        }.filter { it.second.isNotEmpty() }

        val rowState = key(selectedGenre, searching) { androidx.compose.foundation.lazy.rememberLazyListState() }
        LazyColumn(Modifier.weight(1f), state = rowState, contentPadding = PaddingValues(bottom = 24.dp)) {
            if (!searching && selectedGenre == null) {
                item(key = "destaque") {
                    Hero(focused, Modifier.padding(vertical = 12.dp), onPlay, onFavorite,
                        focused?.romPath in favorites, isDownloaded)
                }
            }
            items(sections, key = { it.first }) { (label, list) ->
                val preview = !searching && selectedGenre == null && label in genres && list.size > 12
                Row(
                    modifier = Modifier.padding(start = 48.dp, top = 8.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(label, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    if (preview) HeaderButton("Ver todos") { selectedGenre = label }
                    if (category != null && !searching) {
                        val categoryFocus = remember { FocusRequester() }
                        HeaderButton("Voltar", Modifier.focusRequester(categoryFocus)) {
                            selectedGenre = null
                            menuFocus.requestFocus()
                        }
                        LaunchedEffect(category) { categoryFocus.requestFocus() }
                    }
                }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 48.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(if (preview) list.take(12) else list, key = { it.romPath }) { game ->
                        val cardFocus = remember { FocusRequester() }
                        LaunchedEffect(focusReturn) {
                            if (focusReturn != restoredFocus && focusedRow == label && focusedPath == game.romPath) {
                                restoredFocus = focusReturn
                                cardFocus.requestFocus()
                            }
                        }
                        GameCard(
                            game, Modifier.focusRequester(cardFocus),
                            onFocus = { focusedRow = label; focusedPath = game.romPath },
                            onClick = { focusedRow = label; focusedPath = game.romPath; onPlay(game) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Hero(
    game: Game?, modifier: Modifier, onPlay: (Game) -> Unit, onFavorite: (Game) -> Unit,
    favorite: Boolean, isDownloaded: (Game) -> Boolean
) {
    Column(modifier.fillMaxWidth().padding(horizontal = 48.dp), verticalArrangement = Arrangement.Center) {
        Text(game?.title.orEmpty(), color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(6.dp))
        Text(game?.console?.label.orEmpty(), color = GsGrayText, fontSize = 14.sp)
        Spacer(Modifier.height(10.dp))
        Text(
            game?.description?.ifBlank { "Sem descrição ainda." }.orEmpty(),
            color = GsGrayText, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 560.dp)
        )
        if (game != null) {
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HeaderButton(if (game.downloadUrl != null && !isDownloaded(game)) "Baixar e jogar" else "Jogar") { onPlay(game) }
                HeaderButton(if (favorite) "Desfavoritar" else "Favoritar") { onFavorite(game) }
            }
        }
    }
}

@Composable
private fun GameCard(game: Game, modifier: Modifier, onFocus: () -> Unit, onClick: () -> Unit) {
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (isFocused) 1.08f else 1f, label = "scale")
    val shape = RoundedCornerShape(6.dp)

    val artwork = remember(game.coverPath, game.cachedCoverPath, game.artworkNames, game.name, game.console) { artworkSources(game) }
    var artworkIndex by remember(artwork) { mutableIntStateOf(0) }
    val source = artwork.getOrNull(artworkIndex)
    val context = LocalContext.current
    val painter = key(source) {
        rememberAsyncImagePainter(
            remember(context, source) {
                ImageRequest.Builder(context).data(source).size(512).crossfade(false).build()
            }
        )
    }
    val imageState = painter.state
    LaunchedEffect(source, imageState) {
        if (source != null && imageState is AsyncImagePainter.State.Error) artworkIndex++
    }
    val dimensions = (imageState as? AsyncImagePainter.State.Success)?.painter?.intrinsicSize
    val ratio = dimensions?.let { size ->
        (size.width / size.height).takeIf { it.isFinite() && it > 0f }
    }
    val placeholderRatio = if (game.console == GameConsole.SNES) 7f / 5f else 3f / 4f

    Box(
        modifier
            .height(124.dp)
            .width(124.dp * (ratio ?: placeholderRatio))
            .scale(scale)
            .clip(shape)
            .border(if (isFocused) 3.dp else 0.dp, Color.White, shape)
            .background(Color(0xFF1F1F1F))
            .onFocusChanged { isFocused = it.isFocused; if (it.isFocused) { SoundFx.tick(); onFocus() } }
            .clickable { SoundFx.select(); onClick() },
        contentAlignment = Alignment.Center
    ) {
        if (imageState is AsyncImagePainter.State.Success) {
            Image(painter, game.title, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        } else {
            Text(game.title, color = GsGrayText, fontSize = 12.sp, modifier = Modifier.padding(10.dp))
        }
    }
}

@Composable
private fun HeaderButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    HeaderAction(modifier, onClick) {
        Text(label, color = Color.White, fontSize = 12.sp)
    }
}

@Composable
private fun HeaderAction(modifier: Modifier, onClick: () -> Unit, content: @Composable () -> Unit) {
    var isFocused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(4.dp)
    Box(
        modifier
            .clip(shape)
            .border(if (isFocused) 2.dp else 1.dp, if (isFocused) Color.White else Color(0xFF444444), shape)
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(role = Role.Button) { SoundFx.select(); onClick() }
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        content()
    }
}

private fun searchKey(text: String): String =
    java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").lowercase()
