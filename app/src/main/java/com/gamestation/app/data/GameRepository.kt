package com.gamestation.app.data

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.File

/**
 * Jogos vêm de dois lugares:
 *  1. Pasta do app: Android/data/com.gamestation.app/files/games
 *  2. Pasta escolhida em Configurações (se houver). Inclui subpastas.
 * Capas e descrições ficam sempre na pasta do app:
 *   games/capas/Nome.png  e  games/info/Nome.txt
 */
class GameRepository(private val context: Context) {

    val gamesDir: File
        get() = context.getExternalFilesDir("games") ?: File(context.filesDir, "games")

    fun load(): List<Game> {
        val root = gamesDir.apply { mkdirs() }
        val covers = File(root, "capas").apply { mkdirs() }
        val info = File(root, "info").apply { mkdirs() }

        fun build(name: String, ext: String, path: String, isDoc: Boolean): Game? {
            val console = GameConsole.values().firstOrNull { ext.lowercase() in it.extensions } ?: return null
            return Game(
                title = name.replace('_', ' '),
                console = console,
                romPath = path,
                name = name,
                ext = ext,
                isDocument = isDoc,
                coverPath = File(covers, "$name.png").takeIf { it.exists() }?.absolutePath,
                description = File(info, "$name.txt").takeIf { it.exists() }?.readText().orEmpty()
            )
        }

        val local = root.walkTopDown().maxDepth(16)
            .filter { it.isFile }
            .mapNotNull { build(it.nameWithoutExtension, it.extension, it.absolutePath, false) }.toList()

        val chosen = Settings.folderUri?.let { uri ->
            runCatching {
                DocumentFile.fromTreeUri(context, Uri.parse(uri))?.let { documents(it, 0) }.orEmpty()
                    .filter { it.isFile }
                    .mapNotNull { f ->
                        val fileName = f.name ?: return@mapNotNull null
                        build(fileName.substringBeforeLast('.'), fileName.substringAfterLast('.', ""), f.uri.toString(), true)
                    }
            }.getOrNull()
        }.orEmpty()

        return (local + chosen).sortedBy { it.title }
    }

    private fun documents(folder: DocumentFile, depth: Int): List<DocumentFile> {
        if (depth >= 16) return emptyList()
        return folder.listFiles().flatMap { if (it.isDirectory) documents(it, depth + 1) else listOf(it) }
    }

    fun saveCover(game: Game, bytes: ByteArray) {
        val dir = File(gamesDir, "capas").apply { mkdirs() }
        File(dir, "${game.name}.png").writeBytes(bytes)
    }

    fun saveDescription(game: Game, text: String) {
        val dir = File(gamesDir, "info").apply { mkdirs() }
        File(dir, "${game.name}.txt").writeText(text)
    }

    /** Marca que já tentamos buscar este jogo, para não repetir a busca a cada abertura. */
    fun markTried(game: Game) {
        val dir = File(gamesDir, "info").apply { mkdirs() }
        File(dir, "${game.name}.tentado").writeText("1")
    }

    fun wasTried(game: Game) = File(File(gamesDir, "info"), "${game.name}.tentado").exists()
}
