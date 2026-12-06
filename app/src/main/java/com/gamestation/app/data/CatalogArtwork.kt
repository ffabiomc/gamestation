package com.gamestation.app.data

import android.net.Uri
import java.io.File

fun artworkSources(game: Game): List<Any> = buildList {
    game.cachedCoverPath?.let { add(File(it)) }
    game.coverPath?.takeUnless { it.startsWith("https://") }?.let { add(File(it)) }
    addAll(artworkUrls(game))
}

fun artworkUrls(game: Game): List<String> {
    val repo = when (game.console) {
        GameConsole.SNES -> "Nintendo_-_Super_Nintendo_Entertainment_System"
        GameConsole.MEGA_DRIVE -> "Sega_-_Mega_Drive_-_Genesis"
        GameConsole.PSP -> "Sony_-_PlayStation_Portable"
        GameConsole.PS1 -> "Sony_-_PlayStation"
    }
    val base = "https://raw.githubusercontent.com/libretro-thumbnails/$repo/master"
    val files = game.artworkNames.ifEmpty { listOf(game.name) }.map { name ->
        Uri.encode(name.map { if (it in "&*/:`<>?\\|") '_' else it }.joinToString("")) + ".png"
    }
    return buildList {
        game.coverPath?.takeIf { it.startsWith("https://") }?.let(::add)
        files.forEach { add("$base/Named_Boxarts/$it") }
        files.forEach { add("$base/Named_Titles/$it") }
    }.distinct()
}
