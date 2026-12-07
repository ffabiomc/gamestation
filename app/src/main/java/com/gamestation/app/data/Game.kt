package com.gamestation.app.data

enum class GameConsole(val label: String, val extensions: List<String>, val coreLib: String) {
    SNES("SNES", listOf("sfc", "smc"), "libsnes9x_libretro_android.so"),
    MEGA_DRIVE("Mega Drive", listOf("md", "gen", "bin"), "libgenesis_plus_gx_libretro_android.so"),
    PSP("PSP", listOf("iso", "cso"), "libppsspp_libretro_android.so"),
    PS1("PlayStation", listOf("chd", "cue"), "libpcsx_rearmed_libretro_android.so")
}

data class Game(
    val title: String,
    val console: GameConsole,
    /** Caminho do arquivo, ou o endereço (content://) se o jogo está numa pasta escolhida. */
    val romPath: String,
    /** Nome do arquivo sem a extensão (usado para capas, descrições e saves). */
    val name: String,
    val ext: String,
    val isDocument: Boolean,
    val coverPath: String?,
    val description: String,
    val downloadUrl: String? = null,
    val artworkNames: List<String> = emptyList(),
    val genre: String? = null,
    val cachedCoverPath: String? = null,
    val catalogSaveName: String? = null,
    val legacyCatalogKey: String? = null
)
