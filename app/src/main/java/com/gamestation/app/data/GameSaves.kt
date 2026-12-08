package com.gamestation.app.data

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

class GameSaves(private val root: File, console: GameConsole, private val name: String) {
    private val suffix = when (console) {
        GameConsole.PSP -> "-psp"
        GameConsole.PS1 -> "-ps1"
        else -> ""
    }
    private val states = File(root, "estados$suffix")
    val savesDirectory = File(root, "saves$suffix")
    val automatic get() = File(states, "$name.auto")
    val manual get() = File(states, "$name.slot1")
    val sram get() = File(savesDirectory, "$name.srm")
    val checkpoints get() = listOf(automatic, manual).filter { it.isFile && it.length() > 0L }
        .sortedByDescending { it.lastModified() }

    fun write(file: File, bytes: ByteArray) {
        if (bytes.isEmpty()) throw IOException("Estado vazio")
        val pending = File.createTempFile(".save-", ".part", file.parentFile)
        try {
            pending.writeBytes(bytes)
            Files.move(pending.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            pending.delete()
        }
    }

    fun prepare() {
        states.mkdirs()
        savesDirectory.mkdirs()
    }
}
