package com.gamestation.app.data

import java.io.IOException
import java.io.InputStream

class Ps1DiscException(message: String) : IOException(message)

object Ps1Disc {
    private val fileCommand = Regex("""^\s*FILE\s+(?:"([^"]+)"|(\S+))\s+BINARY\s*$""", RegexOption.IGNORE_CASE)
    private val filePrefix = Regex("""^\s*FILE\s""", RegexOption.IGNORE_CASE)

    /** Disc tracks must be BIN files beside the CUE. Reject paths outside that folder. */
    fun tracks(input: InputStream): List<String> {
        val data = input.use { it.readNBytesCompat(64 * 1024 + 1) }
        if (data.size > 64 * 1024) throw Ps1DiscException("O arquivo CUE é grande demais.")
        val utf8 = data.decodeToString()
        val text = if ('\uFFFD' in utf8) data.toString(Charsets.ISO_8859_1) else utf8
        val tracks = text.removePrefix("\uFEFF").lineSequence().filter { filePrefix.containsMatchIn(it) }
            .map { line ->
                val match = fileCommand.matchEntire(line)
                    ?: throw Ps1DiscException("Use um CUE com faixas BIN.")
                val name = match.groupValues[1].ifEmpty { match.groupValues[2] }
                if (!name.endsWith(".bin", ignoreCase = true) ||
                    name.any { it == '/' || it == '\\' || it == ':' || it.isISOControl() }) {
                    throw Ps1DiscException("Coloque o CUE e as faixas BIN na mesma pasta.")
                }
                name
            }.distinct().toList()
        if (tracks.isEmpty()) throw Ps1DiscException("O CUE não indica nenhuma faixa BIN.")
        return tracks
    }

    fun looksLikeCd(input: InputStream): Boolean = rawSectorMode(input) != null

    fun rawSectorMode(input: InputStream): Int? = input.use {
        val header = it.readNBytesCompat(16)
        if (header.size != 16 || header[0] != 0.toByte() || header[11] != 0.toByte() ||
            (1..10).any { index -> header[index] != 0xff.toByte() }) return@use null
        header[15].toInt().takeIf { mode -> mode in 1..2 }
    }

    private fun InputStream.readNBytesCompat(limit: Int): ByteArray {
        val bytes = ByteArray(limit)
        var offset = 0
        while (offset < limit) {
            val count = read(bytes, offset, limit - offset)
            if (count <= 0) break
            offset += count
        }
        return bytes.copyOf(offset)
    }
}
