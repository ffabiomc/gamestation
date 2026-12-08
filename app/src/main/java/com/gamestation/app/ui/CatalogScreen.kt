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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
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
import androidx.compose.ui.platform.LocalDensity
import android.content.Context
import coil.imageLoader
import kotlinx.coroutines.flow.collectLatest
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

    var focusedPath by rememberSaveable { mutableStateOf<String?>(null) }
    var restoredFocus by remember { mutableIntStateOf(-1) }
    var focusedRow by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedGenre by rememberSaveable { mutableStateOf<String?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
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
            if (focusedRow != "Resultados") {
                searchFocus.requestFocus()
                keyboard?.show()
            }
        } else {
            if (focusedPath == null) menuFocus.requestFocus()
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
            GameStationWordmark(20.sp, Modifier.weight(1f))
            if (status.isNotBlank()) {
                Text(status, color = GsGrayText, fontSize = 12.sp, modifier = Modifier.padding(end = 16.dp))
            }
            HeaderIcon("Buscar", Modifier.focusRequester(menuFocus), onClick = {
                if (!searching) focusedRow = null
                searching = !searching
                if (!searching) query = ""
            }) {
                val center = Offset(size.width * 0.42f, size.height * 0.42f)
                val stroke = 1.7.dp.toPx()
                drawCircle(Color.White, size.minDimension * 0.30f, center, style = Stroke(stroke))
                drawLine(Color.White, Offset(size.width * 0.64f, size.height * 0.64f),
                    Offset(size.width * 0.91f, size.height * 0.91f), stroke, StrokeCap.Round)
            }
            Spacer(Modifier.width(8.dp))
            HeaderIcon("Adicionar jogos", onClick = onAdd) {
                val stroke = 1.8.dp.toPx()
                drawLine(Color.White, Offset(size.width * 0.16f, center.y), Offset(size.width * 0.84f, center.y),
                    stroke, StrokeCap.Round)
                drawLine(Color.White, Offset(center.x, size.height * 0.16f), Offset(center.x, size.height * 0.84f),
                    stroke, StrokeCap.Round)
            }
            Spacer(Modifier.width(8.dp))
            HeaderIcon("Configurações", onClick = onSettings) {
                drawSettingsGear()
            }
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
                "SNES offline" to games.filter { it.catalogSaveName != null },
                "Meus jogos" to games.filter { it.catalogSaveName == null },
                "PSP" to games.filter { it.console == GameConsole.PSP },
                "PlayStation" to games.filter { it.console == GameConsole.PS1 }
            ) + genres.toList() + ("Todos os jogos" to games)
        }.filter { it.second.isNotEmpty() }

        val views = rememberSaveableStateHolder()
        views.SaveableStateProvider(if (searching) "search" else category?.let { "genre:$it" } ?: "home") {
        val rowState = androidx.compose.foundation.lazy.rememberLazyListState()
        val context = LocalContext.current
        val imageHeight = artworkHeight()
        LaunchedEffect(rowState, sections, imageHeight) {
            snapshotFlow { rowState.layoutInfo.visibleItemsInfo.lastOrNull()?.key }.collectLatest { last ->
                val index = sections.indexOfFirst { it.first == last }
                val next = sections.getOrNull(index + 1)?.second.orEmpty()
                val requests = next.take(2).mapNotNull { game ->
                    artworkSources(game).firstOrNull()?.let { context.imageLoader.enqueue(coverRequest(context, it, imageHeight)) }
                }
                try {
                    kotlinx.coroutines.awaitCancellation()
                } finally {
                    requests.forEach { it.dispose() }
                }
            }
        }
        LaunchedEffect(focusReturn, sections) {
            if (focusReturn != restoredFocus) {
                val index = sections.indexOfFirst { (label, games) ->
                    label == focusedRow && games.any { it.romPath == focusedPath }
                }
                if (index >= 0) {
                    val heroRows = if (!searching && selectedGenre == null) 1 else 0
                    val rowKey = sections[index].first
                    if (rowState.layoutInfo.visibleItemsInfo.none { it.key == rowKey }) {
                        rowState.scrollToItem(index + heroRows)
                    }
                }
            }
        }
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
                val displayed = if (preview) list.take(12) else list
                val gameRow = androidx.compose.foundation.lazy.rememberLazyListState()
                LaunchedEffect(focusReturn, displayed) {
                    if (focusReturn != restoredFocus && focusedRow == label) {
                        val index = displayed.indexOfFirst { it.romPath == focusedPath }
                        if (index >= 0 && gameRow.layoutInfo.visibleItemsInfo.none { it.key == focusedPath }) {
                            gameRow.scrollToItem(index)
                        }
                    }
                }
                LazyRow(
                    state = gameRow,
                    contentPadding = PaddingValues(horizontal = 48.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(displayed, key = { it.romPath }) { game ->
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
}

@Composable
private fun Hero(
    game: Game?, modifier: Modifier, onPlay: (Game) -> Unit, onFavorite: (Game) -> Unit,
    favorite: Boolean, isDownloaded: (Game) -> Boolean
) {
    if (game == null) return
    Row(
        modifier.fillMaxWidth().padding(horizontal = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(game.title, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Medium,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(game.console.label, game.genre).joinToString(" · "), color = GsGrayText, fontSize = 14.sp)
            if (game.description.isNotBlank()) {
                Text(game.description, color = GsGrayText, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val action = when {
                game.downloadUrl != null && !isDownloaded(game) -> "Baixar"
                else -> "Jogar"
            }
            HeaderButton(action) { onPlay(game) }
            HeaderButton(if (favorite) "Desfavoritar" else "Favoritar") { onFavorite(game) }
        }
    }
}

@Composable
private fun artworkHeight(): Int = with(LocalDensity.current) { 124.dp.roundToPx() }.coerceIn(124, 384)

private fun coverRequest(context: Context, source: Any?, height: Int): ImageRequest =
    ImageRequest.Builder(context).data(source).size(height * 2, height).crossfade(false).build()

@Composable
internal fun rememberGameArtwork(game: Game, imageHeight: Int): AsyncImagePainter {
    val artwork = remember(game.coverPath, game.cachedCoverPath, game.artworkNames, game.name, game.console) { artworkSources(game) }
    var artworkIndex by remember(artwork) { mutableIntStateOf(0) }
    val source = artwork.getOrNull(artworkIndex)
    val context = LocalContext.current
    val painter = key(source) {
        rememberAsyncImagePainter(
            remember(context, source, imageHeight) { coverRequest(context, source, imageHeight) }
        )
    }
    val imageState = painter.state
    LaunchedEffect(source, imageState) {
        if (source != null && imageState is AsyncImagePainter.State.Error) artworkIndex++
    }
    return painter
}

@Composable
private fun GameCard(game: Game, modifier: Modifier, onFocus: () -> Unit, onClick: () -> Unit) {
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (isFocused) 1.08f else 1f, label = "scale")
    val shape = RoundedCornerShape(6.dp)

    val painter = rememberGameArtwork(game, artworkHeight())
    val imageState = painter.state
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
            .border(if (isFocused) 3.dp else 0.dp, if (isFocused) Color(0xFFFFE081) else Color.White, shape)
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
private fun HeaderIcon(
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    drawIcon: DrawScope.() -> Unit
) {
    HeaderAction(modifier.size(46.dp).semantics { contentDescription = label }, onClick) {
        Canvas(Modifier.size(20.dp), onDraw = drawIcon)
    }
}

private fun DrawScope.drawSettingsGear() {
    val path = Path()
    val segmentsPerTooth = 4
    val segments = 8 * segmentsPerTooth
    for (point in 0 until segments) {
        val angle = (point - 0.5) * 2.0 * Math.PI / segments
        val radius = size.minDimension * if (point % segmentsPerTooth in 1..2) 0.46f else 0.36f
        val x = center.x + radius * kotlin.math.cos(angle).toFloat()
        val y = center.y + radius * kotlin.math.sin(angle).toFloat()
        if (point == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path, Color.White)
    drawCircle(GsBlack, size.minDimension * 0.19f)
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
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

private fun searchKey(text: String): String =
    java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").lowercase()
