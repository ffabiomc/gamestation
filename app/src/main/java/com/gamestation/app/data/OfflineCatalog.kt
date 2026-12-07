package com.gamestation.app.data

import android.content.Context
import android.net.Uri
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.zip.ZipFile
import javax.net.ssl.HttpsURLConnection

class OfflineCatalog(private val context: Context) {
    private val target = File(context.filesDir, "snes-catalog-1.0.0")
    private val archive = File(context.filesDir, "snes-catalog-1.0.0.zip")
    private val manifest = "catalogo.json"

    data class Progress(val phase: String, val fraction: Float)
    data class Library(val installed: Boolean, val games: List<Game>)

    fun load(): Library = if (target.isDirectory) {
        val games = readManifest(target)
        Library(true, games)
    } else Library(false, previousDownloads())

    fun install(input: (() -> InputStream)? = null, active: () -> Unit, progress: (Progress) -> Unit): Library {
        if (target.isDirectory) return load()
        val root = context.filesDir
        val haveArchive = archive.isFile && archive.length() == ARCHIVE_BYTES
        val needed = EXTRACTED_BYTES + if (haveArchive) 0L else ARCHIVE_BYTES
        if (root.usableSpace < needed + 16L * 1024 * 1024) {
            throw IOException("Libere pelo menos 1,1 GB no aparelho para instalar o catálogo.")
        }
        val part = File(root, "${archive.name}.part")
        if (!haveArchive) {
            try {
                val source = input?.invoke()
                if (source != null) writeArchive(source, part, "Copiando pacote", active, progress)
                else openDownload { remote -> writeArchive(remote, part, "Baixando catálogo", active, progress) }
                Files.move(part.toPath(), archive.toPath(), StandardCopyOption.REPLACE_EXISTING)
            } finally {
                part.delete()
            }
        }
        val stage = Files.createTempDirectory(root.toPath(), ".snes-install-").toFile()
        try {
            progress(Progress("Verificando pacote", 0f))
            val checksum = archive.inputStream().use { sha256(it, active) }
            if (checksum != ARCHIVE_SHA256) {
                archive.delete()
                throw IOException("O ZIP não corresponde ao pacote oficial do GameStation.")
            }
            extract(archive, stage, active, progress)
            progress(Progress("Verificando jogos", 1f))
            readManifest(stage, verifyRoms = true, active = active)
            active()
            Files.move(stage.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
            archive.delete()
            return load()
        } finally {
            stage.deleteRecursively()
        }
    }

    private fun writeArchive(
        source: InputStream, part: File, phase: String, active: () -> Unit, progress: (Progress) -> Unit
    ) {
        source.use { input ->
            part.outputStream().buffered().use { output ->
                val copied = copy(input, ARCHIVE_BYTES, active) { bytes, count, total ->
                    output.write(bytes, 0, count)
                    progress(Progress(phase, total.toFloat() / ARCHIVE_BYTES))
                }
                if (copied != ARCHIVE_BYTES) throw IOException("Download incompleto. Tente novamente.")
            }
        }
    }

    private fun extract(zip: File, destination: File, active: () -> Unit, progress: (Progress) -> Unit) {
        ZipFile(zip).use { source ->
            var extracted = 0L
            val used = mutableSetOf<String>()
            for (entry in source.entries().asSequence()) {
                active()
                if (entry.isDirectory) continue
                require(used.add(entry.name) && used.size <= 926)
                val file = resolve(destination, entry.name)
                require(entry.size >= 0L && entry.size <= EXTRACTED_BYTES - extracted)
                file.parentFile?.mkdirs()
                val size = source.getInputStream(entry).use { input ->
                    file.outputStream().buffered().use { output ->
                        copy(input, entry.size, active) { buffer, count, total ->
                            output.write(buffer, 0, count)
                            progress(Progress("Extraindo jogos e capas", (extracted + total).toFloat() / EXTRACTED_BYTES))
                        }
                    }
                }
                require(size == entry.size)
                extracted += size
            }
            require(used.size == 926 && extracted == EXTRACTED_BYTES)
        }
    }

    private fun readManifest(
        root: File, verifyRoms: Boolean = false, active: () -> Unit = {}
    ): List<Game> {
        val content = JSONObject(File(root, manifest).readText())
        require(content.getInt("versao_esquema") == 1)
        val entries = content.getJSONArray("jogos")
        require(entries.length() == 308)
        val paths = mutableSetOf<String>()
        return (0 until entries.length()).map { i ->
            active()
            val entry = entries.getJSONObject(i)
            val relative = entry.getString("caminho_rom")
            require(paths.add(relative))
            val rom = resolve(root, relative)
            val cover = resolve(root, entry.getString("capa"))
            val description = resolve(root, entry.getString("descricao_txt"))
            require(rom.isFile && rom.length() == entry.getLong("bytes_rom"))
            require(cover.isFile && description.isFile)
            if (verifyRoms) require(rom.inputStream().use { sha256(it, active) } == entry.getString("sha256_rom"))
            val original = legacyKey(entry.getString("caminho_original"))
            Game(
                title = entry.getString("titulo"), console = GameConsole.SNES,
                romPath = rom.absolutePath, name = rom.nameWithoutExtension, ext = rom.extension,
                isDocument = false, coverPath = cover.absolutePath, description = description.readText().trim(),
                genre = entry.optString("genero").takeIf { it.isNotBlank() },
                catalogSaveName = hash(original), legacyCatalogKey = original
            )
        }
    }

    /** Older installs keep access to their already-downloaded games while the ZIP is unavailable. */
    private fun previousDownloads(): List<Game> {
        val previous = context.assets.open("catalogo.json").bufferedReader().use { JSONObject(it.readText()) }
        val entries = previous.getJSONArray("jogos")
        return (0 until entries.length()).mapNotNull { i ->
            val entry = entries.getJSONObject(i)
            val original = entry.getString("caminho_rom")
            val key = legacyKey(original)
            val id = hash(key)
            val ext = original.substringAfterLast('.').lowercase()
            val rom = File(context.filesDir, "snes-downloads/$id.$ext")
            if (!rom.isFile) return@mapNotNull null
            val art = File(context.filesDir, "snes-art/$id").listFiles()
                ?.filter { it.isFile && it.extension == "img" }?.maxByOrNull { it.lastModified() }
            Game(
                title = entry.getString("titulo"), console = GameConsole.SNES,
                romPath = rom.absolutePath, name = original.substringAfterLast('/').substringBeforeLast('.'),
                ext = ext, isDocument = false, coverPath = art?.absolutePath,
                description = entry.optString("descricao"), genre = entry.optString("genero").takeIf { it.isNotBlank() },
                catalogSaveName = id, legacyCatalogKey = key
            )
        }
    }

    private fun resolve(root: File, path: String): File {
        val segments = path.split('/')
        require(path.length <= 512 && segments.all { it.isNotBlank() && it != "." && it != ".." } &&
            '\\' !in path && path.none { it.isISOControl() })
        require(path in setOf(manifest, "LEIA-ME.txt") || (segments.size == 3 && segments.first() == "jogos"))
        return File(root, path)
    }

    private fun openDownload(read: (InputStream) -> Unit) {
        var address = URL(DOWNLOAD_URL)
        repeat(6) {
            if (address.protocol != "https" || address.host !in HOSTS) throw IOException("Endereço do pacote inválido.")
            val connection = address.openConnection() as HttpsURLConnection
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 12_000
            connection.readTimeout = 30_000
            try {
                when (connection.responseCode) {
                    200 -> {
                        connection.inputStream.use(read)
                        return
                    }
                    301, 302, 303, 307, 308 -> {
                        val redirect = connection.getHeaderField("Location") ?: throw IOException("Link inválido.")
                        address = URL(address, redirect)
                    }
                    404 -> throw IOException("O pacote ainda não está publicado no GitHub. Você também pode importar o ZIP.")
                    else -> throw IOException("O GitHub não conseguiu entregar o pacote. Tente novamente.")
                }
            } finally {
                connection.disconnect()
            }
        }
        throw IOException("Redirecionamentos demais ao baixar o pacote.")
    }

    private fun copy(input: InputStream, limit: Long, active: () -> Unit, write: (ByteArray, Int, Long) -> Unit): Long {
        var total = 0L
        val buffer = ByteArray(128 * 1024)
        while (true) {
            active()
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            if (total > limit) throw IOException("Tamanho do pacote inválido.")
            write(buffer, count, total)
        }
        return total
    }

    private fun sha256(input: InputStream, active: () -> Unit): String {
        val digest = MessageDigest.getInstance("SHA-256")
        copy(input, Long.MAX_VALUE, active) { buffer, count, _ -> digest.update(buffer, 0, count) }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun hash(text: String): String = text.byteInputStream().use { sha256(it) {} }

    // This legacy address is used solely as a save/favorites ID. It is never accessed.
    private fun legacyKey(relative: String) =
        "https://fabiomenezes.com/snes/" + relative.split('/').joinToString("/") { Uri.encode(it) }

    companion object {
        const val DOWNLOAD_URL = "https://github.com/ffabiomc/gamestation/releases/download/catalogo-snes-1.0.0/GameStation-Catalogo-SNES-1.0.0.zip"
        private const val ARCHIVE_BYTES = 383842695L
        private const val EXTRACTED_BYTES = 660896445L
        private const val ARCHIVE_SHA256 = "43ae426d0312dd0cd7899a2d691428c6b37d79e13e9061f51fbbc880221890f4"
        private val HOSTS = setOf("github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com")
    }
}
