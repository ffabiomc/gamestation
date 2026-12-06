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

        val local = root.walkTopDown().onEnter { !it.name.startsWith(".disc-import-") }.maxDepth(16).filter { it.isFile }.groupBy { it.parentFile }
            .values.flatMap { siblings ->
                val tracks = siblings.filter { it.extension.equals("cue", true) }.flatMap { cue ->
                    runCatching { Ps1Disc.tracks(cue.inputStream()) }.getOrDefault(emptyList())
                }.toSet()
                siblings.filterNot { it.name in tracks }.mapNotNull {
                    build(it.nameWithoutExtension, it.extension, it.absolutePath, false)
                }
            }

        val chosen = Settings.folderUri?.let { uri ->
            runCatching {
                DocumentFile.fromTreeUri(context, Uri.parse(uri))?.let { folders(it, 0).flatMap { folder ->
                    val siblings = folder.listFiles().filter { it.isFile }
                    val tracks = siblings.filter { it.name?.endsWith(".cue", true) == true }.flatMap { cue ->
                        runCatching { Ps1Disc.tracks(openTrack(cue.uri)) }.getOrDefault(emptyList())
                    }.toSet()
                    siblings.filterNot { it.name in tracks }.mapNotNull { file ->
                        val name = file.name ?: return@mapNotNull null
                        build(name.substringBeforeLast('.'), name.substringAfterLast('.', ""), file.uri.toString(), true)
                    }
                } }.orEmpty()
            }.getOrNull()
        }.orEmpty()

        return (local + chosen).sortedBy { it.title }
    }

    private fun folders(folder: DocumentFile, depth: Int): Sequence<DocumentFile> = sequence {
        yield(folder)
        if (depth < 15) {
            for (child in folder.listFiles()) if (child.isDirectory) yieldAll(folders(child, depth + 1))
        }
    }

    fun cueTracks(uri: Uri, names: List<String>): List<DocumentFile> {
        val tree = Settings.folderUri?.let { DocumentFile.fromTreeUri(context, Uri.parse(it)) }
            ?: throw Ps1DiscException("Em Adicionar jogos → Pasta, selecione a pasta que contém o CUE e os BIN.")
        val id = runCatching { android.provider.DocumentsContract.getDocumentId(uri) }.getOrNull()
        for (folder in folders(tree, 0)) {
            val siblings = folder.listFiles().filter { it.isFile }
            val found = siblings.any { file ->
                file.uri == uri || (id != null && file.uri.authority == uri.authority &&
                    android.provider.DocumentsContract.getDocumentId(file.uri) == id)
            }
            if (found) return names.map { name ->
                siblings.firstOrNull { it.name == name }
                    ?: throw Ps1DiscException("Faixa não encontrada na pasta: $name")
            }
        }
        throw Ps1DiscException("Em Adicionar jogos → Pasta, selecione a pasta que contém o CUE e os BIN.")
    }

    private fun openTrack(uri: Uri) =
        context.contentResolver.openInputStream(uri) ?: throw Ps1DiscException("Não foi possível ler o CUE.")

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
