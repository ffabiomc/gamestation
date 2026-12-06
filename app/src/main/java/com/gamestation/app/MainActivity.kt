package com.gamestation.app

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.documentfile.provider.DocumentFile
import com.gamestation.app.data.GameConsole
import com.gamestation.app.data.OnlineCatalog
import com.gamestation.app.ui.GamepadNavigation
import com.gamestation.app.ui.navigationKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.gamestation.app.audio.SoundFx
import com.gamestation.app.data.Game
import com.gamestation.app.data.GameRepository
import com.gamestation.app.data.MetadataScraper
import com.gamestation.app.data.Settings
import com.gamestation.app.ui.CatalogScreen
import com.gamestation.app.ui.GameStationTheme
import com.gamestation.app.ui.SettingsScreen
import com.gamestation.app.ui.SplashScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : ComponentActivity() {
    private lateinit var repo: GameRepository
    private lateinit var online: OnlineCatalog
    private val navigation = GamepadNavigation()
    private val preferences by lazy { getSharedPreferences("catalog-library", MODE_PRIVATE) }
    private var onlineGames by mutableStateOf<List<Game>>(emptyList())
    private var favorites by mutableStateOf<Set<String>>(emptySet())
    private var recent by mutableStateOf<List<String>>(emptyList())
    private var showImport by mutableStateOf(false)
    private var pendingGame by mutableStateOf<Game?>(null)
    private var busy by mutableStateOf(false)
    private var downloadError by mutableStateOf("")
    private var localLoad: Job? = null
    private var games by mutableStateOf<List<Game>>(emptyList())
    private var status by mutableStateOf("")
    private var searching = false
    private var showSplash by mutableStateOf(true)
    private var showSettings by mutableStateOf(false)
    private var folderSet by mutableStateOf(false)

    private val pickFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            Settings.folderUri = uri.toString()
            folderSet = true
            reloadLocal(scrape = true)
        }
    }

    private val pickFiles = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty() || busy) return@registerForActivityResult
        busy = true
        lifecycleScope.launch {
            val imported = withContext(Dispatchers.IO) { uris.count { importFile(it) } }
            busy = false
            reloadLocal(scrape = true)
            Toast.makeText(this@MainActivity, "$imported de ${uris.size} jogos adicionados", Toast.LENGTH_SHORT).show()
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean = super.dispatchKeyEvent(navigationKey(event))

    override fun onGenericMotionEvent(event: MotionEvent): Boolean =
        navigation.move(event, ::dispatchKeyEvent) || super.onGenericMotionEvent(event)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Settings.init(this)
        SoundFx.init()
        repo = GameRepository(this)
        folderSet = Settings.folderUri != null
        online = OnlineCatalog(this)
        favorites = preferences.getStringSet("favorites", emptySet()).orEmpty().toSet()
        recent = preferences.getString("recent", "").orEmpty().lineSequence().filter { it.isNotBlank() }.toList()
        setContent {
            GameStationTheme {
                when {
                    showSplash -> SplashScreen { showSplash = false }
                    showSettings -> SettingsScreen(
                        folderSet = folderSet,
                        onPickFolder = { openFolderPicker() },
                        onClearFolder = { clearFolder() },
                        onBack = { showSettings = false }
                    )
                    else -> CatalogScreen(
                        games = games + onlineGames,
                        gamesFolder = repo.gamesDir.absolutePath,
                        status = status,
                        favorites = favorites,
                        recent = recent,
                        isDownloaded = { online.isDownloaded(it) },
                        onAdd = { if (!busy) showImport = true },
                        onFavorite = { toggleFavorite(it) },
                        onSettings = { showSettings = true },
                        onPlay = { if (!busy) { downloadError = ""; pendingGame = it } }
                    )
                }
                pendingGame?.let { game ->
                    val focus = remember { FocusRequester() }
                    val action = when {
                        recent.contains(game.romPath) && (game.downloadUrl == null || online.isDownloaded(game)) -> "Continuar"
                        game.downloadUrl != null && !online.isDownloaded(game) -> "Baixar e jogar"
                        else -> "Jogar"
                    }
                    AlertDialog(
                        onDismissRequest = { if (!busy) pendingGame = null },
                        title = { Text(game.title) },
                        text = { Text(if (busy) status.ifBlank { "Preparando jogo…" } else
                            downloadError.ifBlank { game.description.ifBlank { game.console.label } }) },
                        confirmButton = {
                            TextButton(onClick = { play(game) }, enabled = !busy,
                                modifier = Modifier.focusRequester(focus).gamepadConfirm { if (!busy) play(game) }) {
                                Text(action)
                            }
                            LaunchedEffect(game.romPath) { focus.requestFocus() }
                        },
                        dismissButton = {
                            TextButton(onClick = { toggleFavorite(game) }, enabled = !busy,
                                modifier = Modifier.gamepadConfirm { if (!busy) toggleFavorite(game) }) {
                                Text(if (game.romPath in favorites) "Desfavoritar" else "Favoritar")
                            }
                        }
                    )
                }
                if (showImport) {
                    val focus = remember { FocusRequester() }
                    AlertDialog(
                        onDismissRequest = { showImport = false },
                        title = { Text("Adicionar jogos") },
                        text = { Text("Selecione arquivos ou uma pasta do aparelho ou pendrive.") },
                        confirmButton = {
                            TextButton(modifier = Modifier.focusRequester(focus).gamepadConfirm(::openFilePicker),
                                onClick = ::openFilePicker) { Text("Arquivos") }
                            LaunchedEffect(Unit) { focus.requestFocus() }
                        },
                        dismissButton = {
                            TextButton(modifier = Modifier.gamepadConfirm(::chooseFolder), onClick = ::chooseFolder) { Text("Pasta") }
                        }
                    )
                }
            }
        }
        refreshCatalog()
    }

    override fun onResume() {
        super.onResume()
        reloadLocal(scrape = true)
    }

    private fun reloadLocal(scrape: Boolean = false) {
        localLoad?.cancel()
        localLoad = lifecycleScope.launch {
            games = withContext(Dispatchers.IO) { repo.load() }
            if (scrape) fetchMissing(force = false)
        }
    }

    private var catalogRefresh: Job? = null

    private fun refreshCatalog() {
        if (catalogRefresh?.isActive == true) return
        catalogRefresh = lifecycleScope.launch {
            onlineGames = withContext(Dispatchers.IO) { online.load() }
            try {
                onlineGames = withContext(Dispatchers.IO) { online.refresh() }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The last available catalog remains usable offline.
            }
        }
    }

    private fun toggleFavorite(game: Game) {
        favorites = if (game.romPath in favorites) favorites - game.romPath else favorites + game.romPath
        preferences.edit().putStringSet("favorites", favorites).apply()
    }

    private fun importFile(uri: Uri): Boolean = runCatching {
        val name = DocumentFile.fromSingleUri(this, uri)?.name ?: return false
        if (name != File(name).name || name.isBlank()) return false
        val ext = name.substringAfterLast('.', "").lowercase()
        if (GameConsole.values().none { ext in it.extensions }) return false
        val directory = repo.gamesDir.apply { mkdirs() }
        val target = File(directory, name)
        if (target.exists()) return false
        val temporary = File.createTempFile("import-", ".part", directory)
        try {
            val input = contentResolver.openInputStream(uri) ?: return false
            input.use { source -> temporary.outputStream().use { source.copyTo(it) } }
            temporary.length() > 0 && !target.exists() && temporary.renameTo(target)
        } finally {
            temporary.delete()
        }
    }.getOrDefault(false)

    private fun openFilePicker() {
        showImport = false
        try {
            pickFiles.launch(arrayOf("*/*"))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "Seletor de arquivos indisponível nesta TV", Toast.LENGTH_LONG).show()
        }
    }

    private fun chooseFolder() {
        showImport = false
        openFolderPicker()
    }

    private fun openFolderPicker() {
        try {
            pickFolder.launch(null)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "Este aparelho não tem seletor de pastas. Use a pasta do app.", Toast.LENGTH_LONG).show()
        }
    }

    private fun clearFolder() {
        Settings.folderUri?.let { uri ->
            runCatching {
                contentResolver.releasePersistableUriPermission(Uri.parse(uri), Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        Settings.folderUri = null
        folderSet = false
        reloadLocal()
    }

    /** Busca capa e descrição dos jogos que não têm. force = true ignora tentativas anteriores. */
    private fun fetchMissing(force: Boolean) {
        if (searching) return
        val pending = games.filter {
            (it.coverPath == null || it.description.isBlank()) && (force || !repo.wasTried(it))
        }
        if (pending.isEmpty()) {
            if (force) Toast.makeText(this, "Todos os jogos já têm capa e descrição", Toast.LENGTH_SHORT).show()
            return
        }
        searching = true
        lifecycleScope.launch {
            pending.forEachIndexed { i, game ->
                status = "Buscando capas e descrições… ${i + 1}/${pending.size}"
                val result = MetadataScraper.fetch(game)
                result.cover?.let { runCatching { repo.saveCover(game, it) } }
                result.description?.let { runCatching { repo.saveDescription(game, it) } }
                runCatching { repo.markTried(game) }
                if (result.cover != null || result.description != null) reloadLocal()
                delay(400)
            }
            status = ""
            searching = false
        }
    }

    private fun play(game: Game) {
        val core = game.console.coreLib
        if (!File(applicationInfo.nativeLibraryDir, core).exists()) {
            Toast.makeText(this, "Core de ${game.console.label} não encontrado no app", Toast.LENGTH_LONG).show()
            return
        }
        if (busy) return
        busy = true
        downloadError = ""
        status = if (game.downloadUrl != null && !online.isDownloaded(game)) "Baixando jogo…" else "Preparando jogo…"
        lifecycleScope.launch {
            try {
                val path = withContext(Dispatchers.IO) {
                    when {
                        game.downloadUrl != null -> online.download(game) { percent ->
                            runOnUiThread { if (busy) status = percent?.let { "Baixando jogo… $it%" } ?: "Baixando jogo…" }
                        }
                        game.isDocument -> materialize(game)
                        else -> game.romPath
                    }
                } ?: error("Arquivo indisponível")
                recent = (listOf(game.romPath) + recent.filterNot { it == game.romPath }).take(24)
                preferences.edit().putString("recent", recent.joinToString("\n")).apply()
                pendingGame = null
                startActivity(
                    Intent(this@MainActivity, EmulatorActivity::class.java)
                        .putExtra(EmulatorActivity.EXTRA_ROM, path)
                        .putExtra(EmulatorActivity.EXTRA_CORE, core)
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                downloadError = if (game.downloadUrl != null) "Falha ao baixar. Confira a conexão e tente novamente."
                    else "Não foi possível abrir o arquivo do jogo."
            } finally {
                busy = false
                status = ""
            }
        }
    }

    /** Jogos de uma pasta escolhida são copiados para o cache do app antes de abrir. */
    private fun materialize(game: Game): String? = runCatching {
        val dir = File(cacheDir, "roms").apply { mkdirs() }
        val out = File(dir, "${game.name}.${game.ext}")
        contentResolver.openInputStream(Uri.parse(game.romPath))!!.use { input ->
            out.outputStream().use { input.copyTo(it) }
        }
        out.absolutePath
    }.getOrNull()
}


private fun Modifier.gamepadConfirm(onConfirm: () -> Unit): Modifier = onPreviewKeyEvent { event ->
    val key = event.nativeKeyEvent
    if (key.keyCode != KeyEvent.KEYCODE_BUTTON_A) {
        false
    } else {
        if (key.action == KeyEvent.ACTION_UP && !key.isCanceled) onConfirm()
        true
    }
}
