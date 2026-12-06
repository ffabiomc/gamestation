package com.gamestation.app.data

import android.content.Context
import android.content.SharedPreferences

object Settings {
    private lateinit var prefs: SharedPreferences

    fun init(context: Context) {
        if (!::prefs.isInitialized) {
            prefs = context.applicationContext.getSharedPreferences("gamestation", Context.MODE_PRIVATE)
        }
    }

    /** 0 = nenhum, 1 = CRT, 2 = LCD */
    var filter: Int
        get() = prefs.getInt("filter", 0)
        set(v) = prefs.edit().putInt("filter", v).apply()

    /** 0 = tela cheia (padrão), 1 = original do jogo, 2 = 4:3, 3 = 16:9 */
    var aspect: Int
        get() = prefs.getInt("aspect", 0)
        set(v) = prefs.edit().putInt("aspect", v).apply()

    /** 0 = suave (padrão), 1 = nítido, 2 = pixel perfeito (escala inteira) */
    var sharpness: Int
        get() = prefs.getInt("sharpness", 0)
        set(v) = prefs.edit().putInt("sharpness", v).apply()

    /** 0 = desligadas, 1 = leves, 2 = médias, 3 = fortes */
    var scanlines: Int
        get() = prefs.getInt("scanlines", 0)
        set(v) = prefs.edit().putInt("scanlines", v).apply()

    var soundOn: Boolean
        get() = prefs.getBoolean("sound", true)
        set(v) = prefs.edit().putBoolean("sound", v).apply()

    /** Troca A↔B e X↔Y (layout de controle estilo Nintendo). */
    var nintendoLayout: Boolean
        get() = prefs.getBoolean("nintendo_layout", false)
        set(v) = prefs.edit().putBoolean("nintendo_layout", v).apply()

    /** Joystick e botões na tela, para jogar no celular. Desligado por padrão. */
    var touchControls: Boolean
        get() = prefs.getBoolean("touch_controls", false)
        set(v) = prefs.edit().putBoolean("touch_controls", v).apply()

    var lowPowerVideo: Boolean
        get() = prefs.getBoolean("low_power_video", false)
        set(value) = prefs.edit().putBoolean("low_power_video", value).apply()

    /** Pasta de jogos escolhida pelo usuário (endereço do seletor de pastas do Android). */
    var folderUri: String?
        get() = prefs.getString("folder_uri", null)
        set(v) = prefs.edit().putString("folder_uri", v).apply()
}
