package com.gamestation.app.data

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.util.Locale

class GameImporter(private val context: Context, private val games: File) {
    private data class Source(val uri: Uri, val name: String) {
        val extension get() = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val stem get() = name.substringBeforeLast('.')
    }

    data class Result(val added: Int, val errors: List<String>)

    fun importGames(console: GameConsole, uris: List<Uri>): Result {
        check(games.isDirectory || games.mkdirs())
        val sources = uris.distinct().mapNotNull { uri ->
            val name = DocumentFile.fromSingleUri(context, uri)?.name ?: return@mapNotNull null
            if (name.isBlank() || name.first() == '.' || name.any {
                    it == '/' || it == '\\' || it == ':' || it == '"' || it.isISOControl()
                }) return@mapNotNull null
            Source(uri, name)
        }
        var added = 0
        val errors = mutableListOf<String>()
        if (sources.size < uris.distinct().size) errors.add("Alguns arquivos não puderam ser identificados.")
        fun attempt(title: String, save: () -> Unit) {
            try {
                save()
                added++
            } catch (e: Ps1DiscException) {
                errors.add(e.message.orEmpty())
            } catch (_: Exception) {
                errors.add("Falha ao copiar $title. Verifique o espaço disponível.")
            }
        }
        val cues = sources.filter { it.extension == "cue" }
        val bins = sources.filter { it.extension == "bin" || it.extension == "ibin" }
        if (console == GameConsole.PS1) {
            for (cue in cues) attempt(cue.name) { importCue(cue, bins) }
            if (cues.isEmpty() && bins.size == 1) {
                attempt(bins.single().name) { importRawDisc(bins.single()) }
            } else if (cues.isEmpty() && bins.size > 1) {
                errors.add("Para vários BIN, selecione também o CUE correspondente a cada disco.")
            }
        }
        for (source in sources) {
            if (console == GameConsole.PS1 && (source in bins || source in cues)) continue
            if (source.extension !in console.extensions) {
                errors.add("${source.name}: formato incompatível com ${console.label}.")
                continue
            }
            attempt(source.name) {
                if (console == GameConsole.MEGA_DRIVE && source.extension == "bin" && Ps1Disc.looksLikeCd(open(source))) {
                    throw Ps1DiscException("${source.name} parece uma imagem de CD. Selecione PlayStation para um disco de PS1.")
                }
                val target = File(games, source.name)
                if (target.exists()) throw Ps1DiscException("${source.name} já está na biblioteca.")
                val temporary = File.createTempFile("import-", ".part", games)
                try {
                    copy(source, temporary)
                    Files.move(temporary.toPath(), target.toPath())
                } finally {
                    temporary.delete()
                }
            }
        }
        return Result(added, errors)
    }

    private fun importCue(cue: Source, selectedTracks: List<Source>) {
        val tracks = Ps1Disc.tracks(open(cue)).map { name ->
            selectedTracks.singleOrNull { it.name == name }
                ?: throw Ps1DiscException("Selecione ${cue.name} junto com a faixa $name.")
        }
        installDisc(cue.stem) { folder ->
            copy(cue, File(folder, cue.name))
            for (track in tracks) copy(track, File(folder, track.name))
        }
    }

    private fun importRawDisc(disc: Source) {
        val mode = Ps1Disc.rawSectorMode(open(disc))
            ?: throw Ps1DiscException("O BIN não tem setores de CD reconhecidos. Importe o CUE original com as faixas ou use CHD.")
        installDisc(disc.stem) { folder ->
            val bin = File(folder, "${disc.stem}.bin")
            copy(disc, bin)
            if (bin.length() % 2352L != 0L) {
                throw Ps1DiscException("O tamanho do BIN não corresponde a um CD de setores de 2352 bytes. Use o CUE original ou CHD.")
            }
            File(folder, "${disc.stem}.cue").writeText(
                "FILE \"${bin.name}\" BINARY\n  TRACK 01 MODE$mode/2352\n    INDEX 01 00:00:00\n"
            )
        }
    }

    private fun installDisc(name: String, write: (File) -> Unit) {
        val base = File(games, "PlayStation")
        check(base.isDirectory || base.mkdirs())
        val destination = File(base, name)
        if (destination.exists()) throw Ps1DiscException("$name já está na biblioteca.")
        val temporary = Files.createTempDirectory(base.toPath(), ".disc-import-").toFile()
        try {
            write(temporary)
            Files.move(temporary.toPath(), destination.toPath())
        } finally {
            temporary.deleteRecursively()
        }
    }

    private fun open(source: Source): InputStream = context.contentResolver.openInputStream(source.uri)
        ?: throw Ps1DiscException("Não foi possível ler ${source.name}.")

    private fun copy(source: Source, target: File) {
        val length = open(source).use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
        if (length <= 0L) throw Ps1DiscException("${source.name} está vazio.")
    }
}
