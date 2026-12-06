package com.gamestation.app

import android.os.Bundle
import android.os.Build
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.gamestation.app.data.Settings
import com.gamestation.app.ui.GameStationTheme
import com.gamestation.app.ui.GamepadNavigation
import com.gamestation.app.ui.navigationKey
import com.gamestation.app.ui.SettingsScreen
import com.gamestation.app.ui.TouchControls
import com.gamestation.app.ui.GsRed
import com.swordfish.libretrodroid.GLRetroView
import com.swordfish.libretrodroid.GLRetroViewData
import com.swordfish.libretrodroid.ShaderConfig
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File

class EmulatorActivity : ComponentActivity() {

    companion object {
        const val EXTRA_ROM = "rom"
        const val EXTRA_CORE = "core"
        const val EXTRA_SYSTEM = "system"
    }

    private lateinit var retroView: GLRetroView
    private lateinit var gameName: String
    private val navigation = GamepadNavigation()
    private var menuOpen by mutableStateOf(false)
    private var inSettings by mutableStateOf(false)
    private var settingsVersion by mutableStateOf(0)
    private var perfectScale = 0
    private var isGenesis = false
    private var isPsp = false
    private var isPs1 = false
    private val consoleSuffix get() = when {
        isPsp -> "-psp"
        isPs1 -> "-ps1"
        else -> ""
    }
    private val held = mutableSetOf<Int>()
    private var boxW = 0
    private var boxH = 0
    private var bufW = 0
    private var bufH = 0
    private var fixedBuffer = false

    private val statesDir by lazy { File(filesDir, "estados$consoleSuffix").apply { mkdirs() } }
    private val savesDir by lazy { File(filesDir, "saves$consoleSuffix").apply { mkdirs() } }
    private val autoState get() = File(statesDir, "$gameName.auto")
    private val slotState get() = File(statesDir, "$gameName.slot1")
    private val sramFile get() = File(savesDir, "$gameName.srm")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val romPath = intent.getStringExtra(EXTRA_ROM)
        val coreLib = intent.getStringExtra(EXTRA_CORE)
        if (romPath == null || coreLib == null) { finish(); return }
        gameName = File(romPath).nameWithoutExtension
        Settings.init(this)
        isGenesis = coreLib.contains("genesis")
        isPsp = coreLib.contains("ppsspp")
        isPs1 = coreLib.contains("pcsx_rearmed")
        computeLayout()

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        if (Build.VERSION.SDK_INT >= 28) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        val data = GLRetroViewData(this).apply {
            coreFilePath = coreLib
            gameFilePath = romPath
            systemDirectory = intent.getStringExtra(EXTRA_SYSTEM) ?: filesDir.absolutePath
            savesDirectory = savesDir.absolutePath
            saveRAMState = sramFile.takeIf { it.exists() }?.readBytes()
            shader = pickShader()
            preferLowLatencyAudio = true
        }
        retroView = GLRetroView(this, data)
        lifecycle.addObserver(retroView)
        if (fixedBuffer) retroView.holder.setFixedSize(bufW, bufH)

        val root = FrameLayout(this)
        val match = ViewGroup.LayoutParams.MATCH_PARENT
        root.addView(retroView, gameLayoutParams())
        root.addView(ComposeView(this).apply {
            setContent {
                GameStationTheme {
                    @Suppress("UNUSED_VARIABLE") val version = settingsVersion
                    if (!isPsp && !isPs1) ScanlineOverlay(Settings.scanlines, perfectScale)
                    if (Settings.touchControls && !menuOpen && !isPsp && !isPs1) {
                        TouchControls(
                            isGenesis = isGenesis,
                            onKey = { code, pressed -> touchKey(code, pressed) },
                            onMenu = { setMenu(true) }
                        )
                    }
                    if (menuOpen && !inSettings) {
                        PauseMenu(
                            onResume = { setMenu(false) },
                            onSave = { saveSlot() },
                            onLoad = { loadSlot() },
                            onSettings = { inSettings = true },
                            onExit = { exitGame() }
                        )
                    }
                    if (inSettings) {
                        SettingsScreen(
                            folderSet = false,
                            onPickFolder = {},
                            onClearFolder = {},
                            onBack = { inSettings = false },
                            inGame = true,
                            onChanged = { applyLive() }
                        )
                    }
                }
            }
        }, FrameLayout.LayoutParams(match, match))
        setContentView(root)

        // Retoma de onde parou (salvamento automático)
        lifecycleScope.launch {
            retroView.getGLRetroEvents()
                .filterIsInstance<GLRetroView.GLRetroEvents.FrameRendered>()
                .first()
            if (autoState.exists()) runCatching { retroView.unserializeState(autoState.readBytes()) }
        }
    }

    // ---------- Entrada (teclado, controle remoto, gamepads USB/Bluetooth) ----------

    private fun portOf(deviceId: Int): Int {
        val pads = InputDevice.getDeviceIds().filter { id ->
            val sources = InputDevice.getDevice(id)?.sources ?: 0
            sources and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD
        }
        return pads.indexOf(deviceId).coerceAtLeast(0)
    }

    /** Filtro escolhido tem prioridade; senão, a nitidez (suave/nítido/pixel perfeito). */
    private fun pickShader(): ShaderConfig = when {
        isPsp -> ShaderConfig.Default
        Settings.filter == 1 -> ShaderConfig.CRT
        Settings.filter == 2 -> ShaderConfig.LCD
        Settings.sharpness >= 1 -> sharpShader() ?: ShaderConfig.Default
        else -> ShaderConfig.Default
    }

    /** Shader "Sharp" da biblioteca, buscado por reflexão: se não existir, usa o padrão. */
    private fun sharpShader(): ShaderConfig? = runCatching {
        Class.forName("com.swordfish.libretrodroid.ShaderConfig\$Sharp").getField("INSTANCE").get(null) as ShaderConfig
    }.getOrNull()

    /**
     * Calcula o tamanho da imagem na tela. A biblioteca sempre mantém a proporção do jogo dentro da
     * própria imagem; para esticar até a tela cheia, o app desenha numa imagem fixa 4:3 e deixa o
     * Android ampliar essa imagem até o tamanho da tela.
     */
    private fun computeLayout() {
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealMetrics(dm)
        val screenW = maxOf(dm.widthPixels, dm.heightPixels)
        val screenH = minOf(dm.widthPixels, dm.heightPixels)
        if (isPsp || isPs1) {
            perfectScale = 0
            fixedBuffer = false
            boxW = screenW
            boxH = screenH
            return
        }
        val gameAspect = 4f / 3f

        fun fit(ratio: Float) {
            val w = minOf(screenW.toFloat(), screenH * ratio)
            boxW = w.toInt(); boxH = (w / ratio).toInt()
        }

        perfectScale = 0
        fixedBuffer = true
        when {
            Settings.sharpness == 2 -> {
                val k = maxOf(1, minOf(screenH / 224, (screenW / (224 * gameAspect)).toInt()))
                perfectScale = k
                boxH = 224 * k
                boxW = (boxH * gameAspect).toInt()
                bufW = boxW; bufH = boxH
                return
            }
            Settings.aspect == 0 -> { boxW = screenW; boxH = screenH }
            Settings.aspect == 1 -> { boxW = screenW; boxH = screenH; fixedBuffer = false }
            Settings.aspect == 2 -> fit(4f / 3f)
            else -> fit(16f / 9f)
        }
        bufW = 1024; bufH = 768
    }

    private fun gameLayoutParams(): FrameLayout.LayoutParams =
        FrameLayout.LayoutParams(boxW, boxH, Gravity.CENTER)

    /** Layout estilo Nintendo: troca A↔B e X↔Y. */
    private fun remap(code: Int): Int {
        if (isPsp || isPs1 || !Settings.nintendoLayout) return code
        return when (code) {
            KeyEvent.KEYCODE_BUTTON_A -> KeyEvent.KEYCODE_BUTTON_B
            KeyEvent.KEYCODE_BUTTON_B -> KeyEvent.KEYCODE_BUTTON_A
            KeyEvent.KEYCODE_BUTTON_X -> KeyEvent.KEYCODE_BUTTON_Y
            KeyEvent.KEYCODE_BUTTON_Y -> KeyEvent.KEYCODE_BUTTON_X
            else -> code
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val uiEvent = if (menuOpen) navigationKey(event) else event
        val key = uiEvent.keyCode
        if (key == KeyEvent.KEYCODE_BACK || key == KeyEvent.KEYCODE_MENU || key == KeyEvent.KEYCODE_BUTTON_MODE) {
            if (event.action == KeyEvent.ACTION_UP) {
                if (inSettings) inSettings = false else setMenu(!menuOpen)
            }
            return true
        }
        if (menuOpen) {
            return super.dispatchKeyEvent(uiEvent)
        }
        retroView.sendKeyEvent(event.action, remap(key), portOf(event.deviceId))
        return true
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (menuOpen) return navigation.move(event, ::dispatchKeyEvent) || super.onGenericMotionEvent(event)
        if (event.source and InputDevice.SOURCE_JOYSTICK != InputDevice.SOURCE_JOYSTICK) {
            return super.onGenericMotionEvent(event)
        }
        val port = portOf(event.deviceId)
        retroView.sendMotionEvent(
            GLRetroView.MOTION_SOURCE_DPAD,
            event.getAxisValue(MotionEvent.AXIS_HAT_X), event.getAxisValue(MotionEvent.AXIS_HAT_Y), port
        )
        retroView.sendMotionEvent(
            GLRetroView.MOTION_SOURCE_ANALOG_LEFT,
            event.getAxisValue(MotionEvent.AXIS_X), event.getAxisValue(MotionEvent.AXIS_Y), port
        )
        return true
    }

    // ---------- Menu de pausa e salvamentos ----------

    /** Aplica na hora o que foi mudado em Configurações durante o jogo. */
    private fun applyLive() {
        computeLayout()
        retroView.shader = pickShader()
        retroView.layoutParams = gameLayoutParams()
        if (fixedBuffer) retroView.holder.setFixedSize(bufW, bufH) else retroView.holder.setSizeFromLayout()
        settingsVersion++
    }

    /** Teclas enviadas pelos controles na tela (porta 0). */
    private fun touchKey(code: Int, pressed: Boolean) {
        if (menuOpen) return
        if (pressed) {
            if (held.add(code)) retroView.sendKeyEvent(KeyEvent.ACTION_DOWN, code, 0)
        } else if (held.remove(code)) {
            retroView.sendKeyEvent(KeyEvent.ACTION_UP, code, 0)
        }
    }

    private fun releaseTouchKeys() {
        held.toList().forEach { retroView.sendKeyEvent(KeyEvent.ACTION_UP, it, 0) }
        held.clear()
    }

    private fun setMenu(open: Boolean) {
        menuOpen = open
        if (open) releaseTouchKeys()
        retroView.frameSpeed = if (open) 0 else 1
        retroView.audioEnabled = !open
    }

    private fun saveSlot() {
        runCatching { slotState.writeBytes(retroView.serializeState()) }
            .onSuccess { toast("Jogo salvo") }
            .onFailure { toast("Não foi possível salvar") }
        setMenu(false)
    }

    private fun loadSlot() {
        if (!slotState.exists()) { toast("Nenhum jogo salvo ainda"); return }
        runCatching { retroView.unserializeState(slotState.readBytes()) }
            .onSuccess { toast("Jogo carregado") }
            .onFailure { toast("Não foi possível carregar") }
        setMenu(false)
    }

    private fun persist() {
        if (!::retroView.isInitialized) return
        runCatching { autoState.writeBytes(retroView.serializeState()) }
        runCatching { sramFile.writeBytes(retroView.serializeSRAM()) }
    }

    private fun exitGame() { persist(); finish() }

    override fun onPause() {
        releaseTouchKeys()
        persist()
        super.onPause()
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}

@Composable
private fun PauseMenu(
    onResume: () -> Unit,
    onSave: () -> Unit,
    onLoad: () -> Unit,
    onSettings: () -> Unit,
    onExit: () -> Unit
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocus() }

    Box(Modifier.fillMaxSize().background(Color(0xCC0A0A0A)), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Pausado", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(8.dp))
            MenuButton("Continuar", onResume, Modifier.focusRequester(first))
            MenuButton("Salvar jogo", onSave)
            MenuButton("Carregar jogo", onLoad)
            MenuButton("Configurações", onSettings)
            MenuButton("Sair para o catálogo", onExit)
        }
    }
}

@Composable
private fun MenuButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(
        onClick = onClick,
        modifier = modifier.width(280.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2A2A2A), contentColor = Color.White)
    ) { Text(label, fontSize = 16.sp) }
}

/** Linhas escuras sobre a imagem, uma por linha original do jogo (224). */
@Composable
private fun ScanlineOverlay(level: Int, perfectScale: Int) {
    if (level == 0) return
    val alpha = when (level) { 1 -> 0.12f; 2 -> 0.22f; else -> 0.34f }
    Canvas(Modifier.fillMaxSize()) {
        val step = if (perfectScale > 0) perfectScale.toFloat() else size.height / 224f
        val top = if (perfectScale > 0) (size.height - 224f * perfectScale) / 2f else 0f
        var y = top + step * 0.55f
        while (y < size.height) {
            drawRect(Color.Black.copy(alpha = alpha), Offset(0f, y), Size(size.width, step * 0.4f))
            y += step
        }
    }
}
