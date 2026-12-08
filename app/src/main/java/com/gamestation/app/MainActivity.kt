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
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.documentfile.provider.DocumentFile
import com.gamestation.app.data.GameConsole
import com.gamestation.app.data.ControllerProfiles
import com.gamestation.app.ui.ControllerSetupState
import com.gamestation.app.ui.ControllerSettings
import com.gamestation.app.data.OfflineCatalog
import com.gamestation.app.ui.CatalogInstallationScreen
import com.gamestation.app.data.PspAssets
import com.gamestation.app.data.Ps1Bios
import com.gamestation.app.data.Ps1Disc
import com.gamestation.app.data.Ps1DiscException
import android.provider.OpenableColumns
import com.gamestation.app.ui.GamepadNavigation
import com.gamestation.app.ui.navigationKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.gamestation.app.audio.SoundFx
import com.gamestation.app.data.Game
import com.gamestation.app.data.GameRepository
import com.gamestation.app.data.GameSaves
import com.gamestation.app.ui.GameDetailsScreen
import com.gamestation.app.data.GameImporter
import com.gamestation.app.data.MetadataScraper
import com.gamestation.app.data.Settings
import com.gamestation.app.data.SaveBackup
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
    private lateinit var offline: OfflineCatalog
    private lateinit var ps1Bios: Ps1Bios
    private var activePs1Bios by mutableStateOf<String?>(null)
    private val navigation = GamepadNavigation()
    private val preferences by lazy { getSharedPreferences("catalog-library", MODE_PRIVATE) }
    private var catalogLoading by mutableStateOf(true)
    private var onlineGames by mutableStateOf<List<Game>>(emptyList())
    private var favorites by mutableStateOf<Set<String>>(emptySet())
    private var recent by mutableStateOf<List<String>>(emptyList())
    private var showImport by mutableStateOf(false)
    private var importPlatform by mutableStateOf<GameConsole?>(null)
    private var importMessage by mutableStateOf<String?>(null)
    private var installerOpen by mutableStateOf(false)
    private var installerProgress by mutableStateOf<OfflineCatalog.Progress?>(null)
    private var installerError by mutableStateOf("")
    private var saveRevision by mutableIntStateOf(0)
    private var installerSpace by mutableStateOf("")
    private var installerJob: Job? = null
    private var packageInstalled by mutableStateOf(false)
    private var restartGame by mutableStateOf<Game?>(null)
    private var focusReturn by mutableStateOf(0)
    private var pendingGame by mutableStateOf<Game?>(null)
    private var busy by mutableStateOf(false)
    private var downloadError by mutableStateOf("")
    private var localLoad: Job? = null
    private var games by mutableStateOf<List<Game>>(emptyList())
    private var status by mutableStateOf("")
    private var searching = false
    private var showSplash by mutableStateOf(true)
    private var controllerSetup by mutableStateOf<ControllerSetupState?>(null)
    private var confirmRestore by mutableStateOf(false)
    private var showSettings by mutableStateOf(false)
    private var folderSet by mutableStateOf(false)

    private val emulator = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        saveRevision++
        focusReturn++
    }

    private val localCatalog = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) installCatalog(uri)
    }

    private val exportSaves = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) saveTransfer(uri, restore = false)
    }

    private val restoreSaves = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) saveTransfer(uri, restore = true)
    }

    private fun saveTransfer(uri: Uri, restore: Boolean) {
        if (busy) return
        busy = true
        lifecycleScope.launch {
            try {
                val count = withContext(Dispatchers.IO) {
                    val backup = SaveBackup(filesDir, cacheDir)
                    if (restore) {
                        val input = requireNotNull(contentResolver.openInputStream(uri))
                        backup.restore(input)
                    } else {
                        val output = requireNotNull(contentResolver.openOutputStream(uri, "wt"))
                        backup.export(output)
                    }
                }
                if (restore) saveRevision++
                Toast.makeText(this@MainActivity,
                    if (restore) "$count arquivos restaurados" else "$count arquivos exportados",
                    Toast.LENGTH_LONG).show()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Toast.makeText(this@MainActivity, "Não foi possível concluir o backup das partidas.", Toast.LENGTH_LONG).show()
            } finally {
                busy = false
            }
        }
    }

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

    private val pickPs1Bios = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null || busy) return@registerForActivityResult
        busy = true
        lifecycleScope.launch {
            try {
                val name = withContext(Dispatchers.IO) { ps1Bios.importImage(uri) }
                if (name != null) activePs1Bios = name
                Toast.makeText(this@MainActivity,
                    if (name == null) "BIOS de PS1 inválida ou fora dos modelos aceitos." else "BIOS instalada: $name",
                    Toast.LENGTH_LONG).show()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Toast.makeText(this@MainActivity, "Não foi possível importar a BIOS.", Toast.LENGTH_LONG).show()
            } finally {
                busy = false
            }
        }
    }

    private val pickFiles = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val platform = importPlatform
        if (uris.isEmpty() || busy || platform == null) return@registerForActivityResult
        importPlatform = null
        busy = true
        status = "Importando jogos de ${platform.label}…"
        lifecycleScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    GameImporter(this@MainActivity, repo.gamesDir).importGames(platform, uris)
                }
                if (result.errors.isNotEmpty()) {
                    val details = result.errors.take(3).joinToString("\n")
                    importMessage = "${result.added} jogos adicionados.\n\n$details"
                } else {
                    Toast.makeText(this@MainActivity, "${result.added} jogos adicionados", Toast.LENGTH_SHORT).show()
                }
                reloadLocal(scrape = true)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                importMessage = "Não foi possível importar os jogos. Verifique o armazenamento disponível."
            } finally {
                busy = false
                status = ""
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("import-platform", importPlatform?.name)
        super.onSaveInstanceState(outState)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        controllerSetup?.onKey(event) == true || super.dispatchKeyEvent(navigationKey(event))

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean =
        controllerSetup?.onMotion(event) == true || navigation.move(event, ::dispatchKeyEvent) ||
            super.dispatchGenericMotionEvent(event)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        importPlatform = savedInstanceState?.getString("import-platform")?.let { GameConsole.valueOf(it) }
        Settings.init(this)
        SoundFx.init()
        repo = GameRepository(this)
        folderSet = Settings.folderUri != null
        offline = OfflineCatalog(this)
        ps1Bios = Ps1Bios(this)
        activePs1Bios = ps1Bios.activeName
        favorites = preferences.getStringSet("favorites", emptySet()).orEmpty().toSet()
        recent = preferences.getString("recent", "").orEmpty().lineSequence().filter { it.isNotBlank() }.toList()
        setContent {
            GameStationTheme {
                val screens = rememberSaveableStateHolder()
                when {
                    showSplash -> SplashScreen { showSplash = false }
                    installerOpen -> CatalogInstallationScreen(
                        progress = installerProgress,
                        error = installerError,
                        running = busy,
                        requiredSpace = installerSpace,
                        onRetry = { installCatalog() },
                        onImport = ::chooseLocalCatalog,
                        onBack = {
                            installerJob?.cancel()
                            installerOpen = false
                            preferences.edit().putBoolean("skip-initial-snes", true).apply()
                        }
                    )
                    controllerSetup != null -> controllerSetup?.let { setup ->
                        ControllerSettings(setup) { controllerSetup = null }
                    }
                    pendingGame != null -> pendingGame?.let { selected ->
                        val game = (games + onlineGames).firstOrNull { it.romPath == selected.romPath } ?: selected
                        val downloaded = game.catalogSaveName != null
                        GameDetailsScreen(
                            game = game,
                            downloaded = downloaded,
                            hasSave = remember(game, saveRevision) { hasCheckpoint(game) },
                            favorite = game.romPath in favorites,
                            busy = busy,
                            status = if (busy) status else downloadError,
                            onDownload = {},
                            onPlay = { play(game) },
                            onRestart = { restartGame = game },
                            onFavorite = { toggleFavorite(game) },
                            onRemove = null,
                            onBack = {
                                pendingGame = null
                                focusReturn++
                            }
                        )
                    }
                    showSettings -> SettingsScreen(
                        folderSet = folderSet,
                        onPickFolder = { openFolderPicker() },
                        onClearFolder = { clearFolder() },
                        onBack = { focusReturn++; showSettings = false },
                        onControls = { controllerSetup = ControllerSetupState(ControllerProfiles(this)) },
                        onExportSaves = { if (!busy) openBackupPicker(restore = false) },
                        onRestoreSaves = { if (!busy) confirmRestore = true },
                        onInstallCatalog = if (packageInstalled) null else {
                            { installCatalog() }
                        },
                        catalogInstalled = packageInstalled,
                        ps1Bios = activePs1Bios,
                        onChoosePs1Bios = ::openBiosPicker,
                        onUseEmulatedBios = {
                            if (!busy) {
                                ps1Bios.useEmulated()
                                activePs1Bios = null
                            }
                        }
                    )
                    else -> screens.SaveableStateProvider("catalog") { CatalogScreen(
                        games = games + onlineGames,
                        loading = catalogLoading,
                        status = status,
                        favorites = favorites,
                        recent = remember(recent, games, onlineGames, saveRevision) {
                            val byPath = (games + onlineGames).associateBy { it.romPath }
                            recent.filter { path -> byPath[path]?.let(::hasCheckpoint) == true }
                        },
                        focusReturn = focusReturn,
                        isDownloaded = { it.catalogSaveName != null },
                        onAdd = { if (!busy) { importPlatform = null; showImport = true } },
                        onFavorite = { toggleFavorite(it) },
                        onSettings = { showSettings = true },
                        onPlay = { if (!busy) { downloadError = ""; pendingGame = it } }
                    ) }
                }
                if (confirmRestore) {
                    AlertDialog(
                        onDismissRequest = { confirmRestore = false },
                        title = { Text("Restaurar partidas?") },
                        text = { Text("O backup pode substituir saves com o mesmo nome. Os demais serão mantidos.") },
                        confirmButton = {
                            val restore = { confirmRestore = false; openBackupPicker(restore = true) }
                            TextButton(onClick = restore, modifier = Modifier.gamepadConfirm(restore)) { Text("Selecionar backup") }
                        },
                        dismissButton = {
                            val focus = remember { FocusRequester() }
                            TextButton(onClick = { confirmRestore = false },
                                modifier = Modifier.focusRequester(focus).gamepadConfirm { confirmRestore = false }) { Text("Cancelar") }
                            LaunchedEffect(Unit) { focus.requestFocus() }
                        }
                    )
                }
                restartGame?.let { game ->
                    AlertDialog(
                        onDismissRequest = { restartGame = null },
                        title = { Text("Reiniciar jogo?") },
                        text = { Text("O jogo abrirá desde o início. O próximo salvamento automático substituirá o anterior. O save manual continuará disponível.") },
                        confirmButton = {
                            val restart = { restartGame = null; play(game, restart = true) }
                            TextButton(onClick = restart, modifier = Modifier.gamepadConfirm(restart)) { Text("Reiniciar") }
                        },
                        dismissButton = {
                            val focus = remember { FocusRequester() }
                            TextButton(onClick = { restartGame = null },
                                modifier = Modifier.focusRequester(focus).gamepadConfirm { restartGame = null }) { Text("Cancelar") }
                            LaunchedEffect(Unit) { focus.requestFocus() }
                        }
                    )
                }
                if (showImport) {
                    val focus = remember { FocusRequester() }
                    val platform = importPlatform
                    AlertDialog(
                        onDismissRequest = { showImport = false; importPlatform = null },
                        title = { Text(platform?.let { "Adicionar jogos de ${it.label}" } ?: "Qual é a plataforma?") },
                        text = {
                            if (platform == null) {
                                androidx.compose.foundation.layout.Column {
                                    GameConsole.values().forEachIndexed { index, console ->
                                        val modifier = if (index == 0) Modifier.focusRequester(focus) else Modifier
                                        TextButton(onClick = { importPlatform = console },
                                            modifier = modifier.gamepadConfirm { importPlatform = console }) {
                                            Text(console.label)
                                        }
                                    }
                                }
                                LaunchedEffect(Unit) { focus.requestFocus() }
                            } else {
                                Text(when (platform) {
                                    GameConsole.PS1 -> "Selecione um CHD ou o CUE junto com seus BIN. Um BIN avulso pode ser importado como disco de faixa única."
                                    else -> "Selecione os arquivos de ${platform.label} (${platform.extensions.joinToString { ".$it" }})."
                                })
                            }
                        },
                        confirmButton = {
                            if (platform != null) {
                                val choose = remember { FocusRequester() }
                                TextButton(onClick = ::openFilePicker,
                                    modifier = Modifier.focusRequester(choose).gamepadConfirm(::openFilePicker)) { Text("Selecionar arquivos") }
                                LaunchedEffect(platform) { choose.requestFocus() }
                            }
                        },
                        dismissButton = {
                            if (platform == null) {
                                TextButton(modifier = Modifier.gamepadConfirm(::chooseFolder), onClick = ::chooseFolder) {
                                    Text("Selecionar pasta")
                                }
                            } else {
                                TextButton(onClick = { importPlatform = null },
                                    modifier = Modifier.gamepadConfirm { importPlatform = null }) { Text("Voltar") }
                            }
                        }
                    )
                }
                importMessage?.let { message ->
                    val focus = remember { FocusRequester() }
                    AlertDialog(
                        onDismissRequest = { importMessage = null },
                        title = { Text("Importação de jogos") },
                        text = { Text(message) },
                        confirmButton = {
                            TextButton(onClick = { importMessage = null },
                                modifier = Modifier.focusRequester(focus).gamepadConfirm { importMessage = null }) { Text("OK") }
                            LaunchedEffect(Unit) { focus.requestFocus() }
                        }
                    )
                }
            }
        }
        lifecycleScope.launch {
            try {
                applyCatalog(withContext(Dispatchers.IO) { offline.load() })
                if (!packageInstalled && intent.action != Intent.ACTION_VIEW &&
                    !preferences.getBoolean("skip-initial-snes", false)) installCatalog()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                installerOpen = true
                installerError = "Não foi possível abrir o catálogo salvo."
            } finally {
                catalogLoading = false
            }
        }
        if (savedInstanceState == null) openExternalRom(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openExternalRom(intent)
    }

    private fun openExternalRom(intent: Intent) {
        if (intent.action != Intent.ACTION_VIEW) return
        val uri = intent.data ?: return
        if (uri.scheme != "content" && uri.scheme != "file") return
        if (busy) {
            Toast.makeText(this, "Aguarde a operação atual antes de abrir outro jogo.", Toast.LENGTH_LONG).show()
            return
        }
        lifecycleScope.launch {
            val game = withContext(Dispatchers.IO) {
                val displayName = if (uri.scheme == "content") {
                    runCatching {
                        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                            if (it.moveToFirst()) it.getString(0) else null
                        }
                    }.getOrNull()
                } else null
                val filename = displayName ?: uri.lastPathSegment?.substringAfterLast('/') ?: return@withContext null
                val ext = filename.substringAfterLast('.', "").lowercase()
                val console = GameConsole.values().firstOrNull { ext in it.extensions } ?: return@withContext null
                val name = filename.substringBeforeLast('.')
                if (name.isBlank()) return@withContext null
                Game(name, console, uri.toString(), name, ext, true, null, "")
            }
            if (game == null) {
                Toast.makeText(this@MainActivity, "Formato não reconhecido pelo GameStation.", Toast.LENGTH_LONG).show()
                return@launch
            }
            play(game)
        }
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

    private fun applyCatalog(catalog: OfflineCatalog.Library) {
        packageInstalled = catalog.installed
        val previousPaths = onlineGames.associate { it.romPath to it.catalogSaveName }
        val aliases = buildMap {
            for (game in catalog.games) {
                game.legacyCatalogKey?.let { put(it, game.romPath) }
                previousPaths.filterValues { it == game.catalogSaveName }.keys.forEach { put(it, game.romPath) }
            }
        }
        val migratedFavorites = favorites.map { aliases[it] ?: it }.toSet()
        val migratedRecent = recent.map { aliases[it] ?: it }.distinct()
        if (migratedFavorites != favorites || migratedRecent != recent) {
            favorites = migratedFavorites
            recent = migratedRecent
            preferences.edit().putStringSet("favorites", favorites)
                .putString("recent", recent.joinToString("\n")).apply()
        }
        onlineGames = catalog.games
    }

    private fun chooseLocalCatalog() {
        if (busy) return
        try {
            localCatalog.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
        } catch (_: ActivityNotFoundException) {
            installerError = "O seletor de arquivos está indisponível nesta TV."
        }
    }

    private fun installCatalog(uri: Uri? = null) {
        if (busy || packageInstalled) return
        busy = true
        installerOpen = true
        installerError = ""
        installerSpace = ""
        installerProgress = OfflineCatalog.Progress("Preparando catálogo", 0f)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        installerJob = lifecycleScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val open = uri?.let { source ->
                        { contentResolver.openInputStream(source) ?: error("Não foi possível abrir o ZIP.") }
                    }
                    val required = android.text.format.Formatter.formatFileSize(this@MainActivity, offline.requiredSpace(uri != null))
                    runOnUiThread { installerSpace = required }
                    var lastProgress = -1
                    var lastPhase = ""
                    offline.install(open, active = { ensureActive() }) { step ->
                        val percent = (step.fraction * 100).toInt()
                        if (percent != lastProgress || step.phase != lastPhase) {
                            lastProgress = percent
                            lastPhase = step.phase
                            runOnUiThread { installerProgress = step }
                        }
                    }
                }
                applyCatalog(result)
                installerOpen = false
                showSettings = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: java.io.IOException) {
                installerError = e.message ?: "Não foi possível instalar o catálogo."
            } catch (_: Exception) {
                installerError = "Não foi possível verificar e extrair o pacote do catálogo."
            } finally {
                busy = false
                installerProgress = null
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }

    private fun openBackupPicker(restore: Boolean) {
        try {
            if (restore) restoreSaves.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
            else exportSaves.launch("GameStation-partidas.zip")
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "Seletor de arquivos indisponível nesta TV.", Toast.LENGTH_LONG).show()
        }
    }

    private fun toggleFavorite(game: Game) {
        favorites = if (game.romPath in favorites) favorites - game.romPath else favorites + game.romPath
        preferences.edit().putStringSet("favorites", favorites).apply()
    }

    private fun openBiosPicker() {
        if (busy) return
        try {
            pickPs1Bios.launch(arrayOf("*/*"))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "Seletor de arquivos indisponível nesta TV.", Toast.LENGTH_LONG).show()
        }
    }

    private fun openFilePicker() {
        showImport = false
        try {
            pickFiles.launch(arrayOf("*/*"))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "Seletor de arquivos indisponível nesta TV", Toast.LENGTH_LONG).show()
        }
    }

    private fun chooseFolder() {
        importPlatform = null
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

    private fun hasCheckpoint(game: Game): Boolean {
        val name = when {
            game.catalogSaveName != null -> game.catalogSaveName
            !game.isDocument -> File(game.romPath).nameWithoutExtension
            else -> {
                val uri = Uri.parse(game.romPath)
                if (uri.scheme == "file") uri.path?.let { File(it).nameWithoutExtension } ?: safeRomName(game.name)
                else safeRomName(game.name)
            }
        }
        return GameSaves(filesDir, game.console, name).checkpoints.isNotEmpty()
    }

    private fun play(game: Game, restart: Boolean = false) {
        val core = game.console.coreLib
        if (!File(applicationInfo.nativeLibraryDir, core).exists()) {
            Toast.makeText(this, "Core de ${game.console.label} não encontrado no app", Toast.LENGTH_LONG).show()
            return
        }
        if (busy) return
        busy = true
        downloadError = ""
        status = "Preparando jogo…"
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    if (game.ext.equals("bin", true)) {
                        val source = if (game.isDocument) contentResolver.openInputStream(Uri.parse(game.romPath))
                            else File(game.romPath).inputStream()
                        if (source != null && Ps1Disc.looksLikeCd(source)) {
                            throw Ps1DiscException("Disco de PS1 em BIN. Abra o CUE da mesma pasta ou use uma cópia em CHD.")
                        }
                    }
                }
                val system = withContext(Dispatchers.IO) {
                    when (game.console) {
                        GameConsole.PSP -> PspAssets.prepare(this@MainActivity).absolutePath
                        GameConsole.PS1 -> ps1Bios.directory().absolutePath
                        else -> null
                    }
                }
                val path = withContext(Dispatchers.IO) {
                    when {
                        game.ext.equals("cue", true) -> prepareCue(game)
                        game.isDocument -> materialize(game)
                        else -> game.romPath
                    }
                } ?: error("Arquivo indisponível")
                recent = (listOf(game.romPath) + recent.filterNot { it == game.romPath }).take(24)
                preferences.edit().putString("recent", recent.joinToString("\n")).apply()
                pendingGame = null
                emulator.launch(
                    Intent(this@MainActivity, EmulatorActivity::class.java)
                        .putExtra(EmulatorActivity.EXTRA_ROM, path)
                        .putExtra(EmulatorActivity.EXTRA_CORE, core)
                        .putExtra(EmulatorActivity.EXTRA_SYSTEM, system)
                        .putExtra(EmulatorActivity.EXTRA_RESTART, restart)
                        .putExtra(EmulatorActivity.EXTRA_SAVE_NAME, game.catalogSaveName)
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                downloadError = if (e is Ps1DiscException) e.message.orEmpty()
                    else if (e is InsufficientRomSpace) "Espaço insuficiente para abrir este jogo. Libere armazenamento ou copie para a pasta do app."
                    else "Não foi possível abrir o arquivo do jogo."
                if (pendingGame == null) Toast.makeText(this@MainActivity, downloadError, Toast.LENGTH_LONG).show()
            } finally {
                busy = false
                status = ""
            }
        }
    }

    private fun prepareCue(game: Game): String {
        val uri = if (game.isDocument) Uri.parse(game.romPath) else null
        if (uri == null || uri.scheme == "file") {
            val cue = if (uri == null) File(game.romPath) else uri.path?.let(::File)
            if (cue?.isFile == true && cue.canRead()) {
                for (name in Ps1Disc.tracks(cue.inputStream())) {
                    val track = File(cue.parentFile, name)
                    if (!track.isFile || !track.canRead() || track.length() == 0L) {
                        throw Ps1DiscException("Faixa não encontrada ou inválida: $name")
                    }
                }
                return cue.absolutePath
            }
            throw Ps1DiscException("Não foi possível ler o CUE. Selecione a pasta do disco no GameStation.")
        }

        fun open(source: Uri) = contentResolver.openInputStream(source)
            ?: throw Ps1DiscException("Não foi possível ler o arquivo do disco.")
        val names = Ps1Disc.tracks(open(uri))
        val tracks = repo.cueTracks(uri, names)
        val directory = File(cacheDir, "ps1-disc")
        val required = tracks.sumOf { it.length().coerceAtLeast(0) }
        directory.deleteRecursively()
        check(directory.mkdirs())
        if (required > directory.usableSpace) throw InsufficientRomSpace()
        val cue = File(directory, "${safeRomName(game.name)}.cue")
        try {
            for ((name, track) in names.zip(tracks)) {
                open(track.uri).use { source ->
                    val bytes = File(directory, name).outputStream().use { source.copyTo(it) }
                    if (bytes == 0L) throw Ps1DiscException("Faixa vazia: $name")
                }
            }
            open(uri).use { source -> cue.outputStream().use { output -> source.copyTo(output) } }
            return cue.absolutePath
        } catch (e: Exception) {
            directory.deleteRecursively()
            throw e
        }
    }

    private fun safeRomName(name: String): String =
        name.map { if (it == '/' || it == '\\' || it.isISOControl()) '_' else it }
            .joinToString("").take(100).ifBlank { "Jogo" }

    private class InsufficientRomSpace : java.io.IOException()

    /** A ROM do seletor é disponibilizada ao núcleo como arquivo normal. */
    private fun materialize(game: Game): String {
        val uri = Uri.parse(game.romPath)
        if (uri.scheme == "file") {
            val path = uri.path?.let(::File)
            if (path?.isFile == true && path.canRead()) return path.absolutePath
        }
        val dir = File(cacheDir, "roms").apply { mkdirs() }
        dir.listFiles().orEmpty().filter { it.isFile }.forEach { it.delete() }
        val size = runCatching {
            contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
        }.getOrNull()
        if (size != null && size > dir.usableSpace) throw InsufficientRomSpace()
        val name = safeRomName(game.name)
        val out = File(dir, "$name.${game.ext}")
        val input = contentResolver.openInputStream(uri) ?: error("Arquivo indisponível")
        try {
            val bytes = input.use { source -> out.outputStream().use { source.copyTo(it) } }
            check(bytes > 0 && (size == null || size < 0 || bytes == size))
            return out.absolutePath
        } catch (e: Exception) {
            out.delete()
            throw e
        }
    }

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
