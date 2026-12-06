package com.gamestation.app.data

import android.content.Context
import android.net.Uri
import android.graphics.BitmapFactory
import android.util.AtomicFile
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.URL
import javax.net.ssl.HttpsURLConnection

class OnlineCatalog(private val context: Context) {
    private val base = "https://fabiomenezes.com/snes/"
    private val cache = AtomicFile(File(context.filesDir, "snes-catalog.json"))
    private val directory = File(context.filesDir, "snes-downloads")

    data class Update(val games: List<Game>, val newPaths: Set<String>, val changed: Int)

    fun load(): List<Game> = loadMetadata().map(::withStoredArtwork)

    private fun loadMetadata(): List<Game> {
        val bundled = context.assets.open("catalogo.json").bufferedReader().use { parse(it.readText()) }
        val cached = runCatching { parse(cache.readFully().decodeToString()) }.getOrDefault(emptyList())
        return merge(bundled, cached)
    }

    fun refresh(): Update {
        val json = request(base + "catalogo.json") { input, _ ->
            input.readBounded(2 * 1024 * 1024).decodeToString()
        }
        val latest = parse(json)
        check(latest.isNotEmpty()) { "Catálogo vazio" }
        val before = loadMetadata().associateBy { it.romPath }
        val games = merge(before.values.toList(), latest)
        val newPaths = games.map { it.romPath }.filterNot(before::containsKey).toSet()
        val changed = games.count { game -> before[game.romPath]?.let { it != game } == true }
        val previous = runCatching {
            JSONObject(cache.readFully().decodeToString()).getJSONArray("jogos")
        }.getOrNull()
        val records = linkedMapOf<String, JSONObject>()
        listOfNotNull(previous, JSONObject(json).getJSONArray("jogos")).forEach { array ->
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val path = item.optString("caminho_rom")
                if (validPath(path)) {
                    val record = records.getOrPut(path) { JSONObject() }
                    for (key in item.keys()) {
                        val value = item.opt(key)
                        if (value != null && value != JSONObject.NULL && (value !is String || value.isNotBlank()) &&
                            (value !is org.json.JSONArray || value.length() > 0)) {
                            record.put(key, value)
                        }
                    }
                }
            }
        }
        val output = cache.startWrite()
        try {
            val combined = JSONObject().put("jogos", org.json.JSONArray(records.values.toList()))
            output.write(combined.toString().encodeToByteArray())
            cache.finishWrite(output)
        } catch (e: Exception) {
            cache.failWrite(output)
            throw e
        }
        return Update(games.map(::withStoredArtwork), newPaths, changed)
    }

    private fun artworkFolder(game: Game) = File(context.filesDir, "snes-art/${digest(game.romPath)}")

    private fun currentArtwork(game: Game): File =
        File(artworkFolder(game), digest(artworkUrls(game).joinToString("\n")) + ".img")

    private fun withStoredArtwork(game: Game): Game {
        val current = currentArtwork(game)
        val available = current.takeIf { it.isFile } ?: current.parentFile?.listFiles()
            ?.filter { it.isFile && it.extension == "img" }?.maxByOrNull { it.lastModified() }
        return if (available == null) game else game.copy(cachedCoverPath = available.absolutePath)
    }

    fun storeArtwork(game: Game, checkActive: () -> Unit): Game {
        if (game.coverPath == null && game.artworkNames.isEmpty()) return game
        val file = currentArtwork(game)
        if (file.isFile) return game.copy(cachedCoverPath = file.absolutePath)
        for (url in artworkUrls(game)) {
            checkActive()
            val bytes = try {
                request(url, timeout = 5_000) { input, _ ->
                    input.readBounded(4 * 1024 * 1024)
                }
            } catch (e: IOException) {
                if (e is java.net.UnknownHostException || e is java.net.SocketTimeoutException ||
                    e is java.net.ConnectException || e is java.net.NoRouteToHostException) throw e
                continue
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth !in 1..4096 || bounds.outHeight !in 1..4096) continue
            checkActive()
            val directory = requireNotNull(file.parentFile)
            check(directory.isDirectory || directory.mkdirs())
            val atomic = AtomicFile(file)
            val output = atomic.startWrite()
            try {
                output.write(bytes)
                atomic.finishWrite(output)
            } catch (e: Exception) {
                atomic.failWrite(output)
                throw e
            }
            directory.listFiles().orEmpty().filter { it != file && it.extension == "img" }.forEach { it.delete() }
            return game.copy(cachedCoverPath = file.absolutePath)
        }
        return withStoredArtwork(game)
    }

    fun saveName(game: Game): String = fileFor(game).nameWithoutExtension

    fun downloadSize(game: Game): Long = fileFor(game).length()
    fun isDownloaded(game: Game): Boolean = fileFor(game).isFile

    fun removeDownload(game: Game): Boolean {
        if (game.downloadUrl == null) return false
        val file = fileFor(game)
        return !file.exists() || file.delete()
    }

    fun download(game: Game, checkActive: () -> Unit = {}, onProgress: (Int?) -> Unit): String {
        checkActive()
        val target = fileFor(game)
        if (target.isFile) return target.absolutePath
        check(directory.isDirectory || directory.mkdirs())
        val temporary = File.createTempFile("download-", ".part", directory)
        try {
            request(requireNotNull(game.downloadUrl)) { input, length ->
                val limit = 16L * 1024 * 1024
                if (length > limit) throw IOException("Jogo acima do limite")
                temporary.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    var lastProgress = -1
                    while (true) {
                        checkActive()
                        val count = input.read(buffer)
                        if (count == -1) break
                        total += count
                        if (total > limit) throw IOException("Jogo acima do limite")
                        output.write(buffer, 0, count)
                        val percent = if (length > 0) (total * 100 / length).toInt().coerceAtMost(100) else 0
                        if (lastProgress != percent) {
                            lastProgress = percent
                            onProgress(percent.takeIf { length > 0 })
                        }
                    }
                    if (total == 0L || (length >= 0 && total != length)) {
                        throw IOException("Download incompleto")
                    }
                }
            }
            checkActive()
            if (!temporary.renameTo(target)) throw IOException("Falha ao guardar o jogo")
            return target.absolutePath
        } finally {
            temporary.delete()
        }
    }

    private fun fileFor(game: Game) = File(directory, "${digest(game.romPath)}.${game.ext}")

    private fun digest(value: String): String = java.security.MessageDigest.getInstance("SHA-256")
        .digest(value.encodeToByteArray()).joinToString("") { "%02x".format(it) }

    private fun parse(json: String): List<Game> {
        val array = JSONObject(json).getJSONArray("jogos")
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val path = item.optString("caminho_rom")
            if (!validPath(path)) return@mapNotNull null
            val name = path.substringAfterLast('/').substringBeforeLast('.')
            val url = base + path.split('/').joinToString("/") { Uri.encode(it) }
            val artwork = item.optJSONArray("nomes_arte")
            val artworkNames = artwork?.let { names ->
                (0 until minOf(names.length(), 3)).mapNotNull { names.optString(it).takeIf { name -> name.isNotBlank() } }
            }.orEmpty()
            Game(
                item.optString("titulo").ifBlank { name }, GameConsole.SNES,
                url, name, path.substringAfterLast('.').lowercase(), false,
                item.optString("capa").takeIf { it.startsWith("https://") },
                item.optString("descricao"), url, artworkNames,
                item.optString("genero").trim().takeIf { it.isNotEmpty() }
            )
        }.distinctBy { it.romPath }
    }

    private fun validPath(path: String): Boolean =
        path.substringAfterLast('.', "").lowercase() in GameConsole.SNES.extensions &&
            path.split('/').all { it.isNotBlank() && it != "." && it != ".." } &&
            '\\' !in path && path.none { it.isISOControl() }

    private fun merge(old: List<Game>, new: List<Game>): List<Game> {
        val entries = old.associateBy { it.romPath }.toMutableMap()
        for (game in new) {
            val previous = entries[game.romPath]
            entries[game.romPath] = game.copy(
                coverPath = game.coverPath ?: previous?.coverPath,
                description = game.description.ifBlank { previous?.description.orEmpty() },
                artworkNames = game.artworkNames.ifEmpty { previous?.artworkNames.orEmpty() },
                genre = game.genre ?: previous?.genre
            )
        }
        return entries.values.sortedBy { it.title }
    }

    private fun <T> request(url: String, timeout: Int = 15_000, read: (InputStream, Long) -> T): T {
        val connection = URL(url).openConnection() as HttpsURLConnection
        connection.instanceFollowRedirects = false
        connection.connectTimeout = minOf(timeout, 10_000)
        connection.readTimeout = timeout
        try {
            if (connection.responseCode != 200 || connection.contentType.orEmpty().startsWith("text/html")) {
                throw IOException("Arquivo indisponível no servidor")
            }
            return connection.inputStream.use { read(it, connection.contentLengthLong) }
        } finally {
            connection.disconnect()
        }
    }

    private fun InputStream.readBounded(limit: Int): ByteArray {
        val data = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = read(buffer)
            if (count < 0) break
            if (data.size() + count > limit) throw IOException("Catálogo acima do limite")
            data.write(buffer, 0, count)
        }
        return data.toByteArray()
    }
}
