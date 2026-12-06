package com.gamestation.app.data

import java.io.File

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

    fun prepare() {
        states.mkdirs()
        savesDirectory.mkdirs()
    }
}
