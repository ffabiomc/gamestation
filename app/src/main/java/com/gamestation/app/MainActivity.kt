package com.gamestation.app

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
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
            games = repo.load()
            fetchMissing(force = false)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Settings.init(this)
        SoundFx.init()
        repo = GameRepository(this)
        folderSet = Settings.folderUri != null
        games = repo.load()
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
                        games = games,
                        gamesFolder = repo.gamesDir.absolutePath,
                        status = status,
                        onRefresh = { fetchMissing(force = true) },
                        onSettings = { showSettings = true },
                        onPlay = { play(it) }
                    )
                }
            }
        }
        fetchMissing(force = false)
    }

    override fun onResume() {
        super.onResume()
        games = repo.load()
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
        games = repo.load()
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
                if (result.cover != null || result.description != null) games = repo.load()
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
        lifecycleScope.launch {
            val path = if (game.isDocument) withContext(Dispatchers.IO) { materialize(game) } else game.romPath
            if (path == null) {
                Toast.makeText(this@MainActivity, "Não foi possível abrir o arquivo do jogo", Toast.LENGTH_LONG).show()
                return@launch
            }
            startActivity(
                Intent(this@MainActivity, EmulatorActivity::class.java)
                    .putExtra(EmulatorActivity.EXTRA_ROM, path)
                    .putExtra(EmulatorActivity.EXTRA_CORE, core)
            )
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
