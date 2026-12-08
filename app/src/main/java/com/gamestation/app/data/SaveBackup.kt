package com.gamestation.app.data

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class SaveBackup(private val root: File, private val stagingRoot: File) {
    private val folders = setOf("estados", "saves", "estados-psp", "saves-psp", "estados-ps1", "saves-ps1")
    private val maxBytes = 256L * 1024 * 1024

    fun export(output: OutputStream): Int {
        var count = 0
        ZipOutputStream(output).use { zip ->
            for (folder in folders) {
                val directory = File(root, folder)
                if (!directory.isDirectory) continue
                for (file in directory.walkTopDown().filter { it.isFile && !(it.name.startsWith(".save-") && it.name.endsWith(".part")) }) {
                    val path = file.relativeTo(root).invariantSeparatorsPath
                    zip.putNextEntry(ZipEntry(path).apply { time = file.lastModified() })
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                    count++
                }
            }
        }
        return count
    }

    fun restore(input: InputStream): Int {
        val staging = Files.createTempDirectory(stagingRoot.toPath(), "save-restore-").toFile()
        val staged = linkedMapOf<String, File>()
        val journal = linkedMapOf<File, File?>()
        var total = 0L
        try {
            ZipInputStream(input).use { zip ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.isDirectory) continue
                    val filename = entry.name
                    val segments = filename.split('/')
                    require(segments.size > 1 && segments.first() in folders &&
                        segments.all { it.isNotEmpty() && it != "." && it != ".." && '\\' !in it &&
                            it.none(Char::isISOControl) } && filename.length <= 1024 &&
                        filename !in staged && staged.size < 4096) { "Backup de partidas inválido" }
                    val target = File(staging, "incoming/$filename")
                    check(requireNotNull(target.parentFile).let { it.isDirectory || it.mkdirs() })
                    target.outputStream().use { output ->
                        while (true) {
                            val length = zip.read(buffer)
                            if (length < 0) break
                            total += length
                            require(total <= maxBytes) { "Backup acima de 256 MB" }
                            output.write(buffer, 0, length)
                        }
                    }
                    if (entry.time > 0) target.setLastModified(entry.time)
                    staged[filename] = target
                }
            }
            require(staged.isNotEmpty()) { "Nenhuma partida encontrada no backup" }
            for ((path, source) in staged) {
                val destination = File(root, path)
                check(requireNotNull(destination.parentFile).let { it.isDirectory || it.mkdirs() })
                require(!destination.isDirectory) { "Conflito no destino do backup" }
                val previous = destination.takeIf { it.isFile }?.let {
                    File(staging, "previous/$path").also { copy -> it.copyTo(copy); copy.setLastModified(it.lastModified()) }
                }
                journal[destination] = previous
                replace(source, destination)
            }
            return staged.size
        } catch (e: Exception) {
            for ((destination, previous) in journal.entries.reversed()) {
                runCatching {
                    if (previous == null) destination.delete() else replace(previous, destination)
                }.onFailure(e::addSuppressed)
            }
            throw e
        } finally {
            staging.deleteRecursively()
        }
    }

    private fun replace(source: File, destination: File) {
        val temporary = File.createTempFile("restore-", ".part", destination.parentFile)
        try {
            source.copyTo(temporary, overwrite = true)
            temporary.setLastModified(source.lastModified())
            Files.move(temporary.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } finally {
            temporary.delete()
        }
    }
}
