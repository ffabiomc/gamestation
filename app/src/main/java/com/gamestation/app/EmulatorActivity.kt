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
import com.gamestation.app.data.ControllerProfiles
import com.gamestation.app.data.GameConsole
import com.gamestation.app.data.GameSaves
import com.gamestation.app.ui.GameStationTheme
import com.gamestation.app.ui.GamepadNavigation
import com.gamestation.app.ui.navigationKey
import com.gamestation.app.ui.SettingsScreen
import com.gamestation.app.ui.TouchControls
import com.gamestation.app.ui.GsRed
import com.swordfish.libretrodroid.GLRetroView
import com.swordfish.libretrodroid.GLRetroViewData
import com.swordfish.libretrodroid.ShaderConfig
import com.swordfish.libretrodroid.Variable
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import java.io.File

class EmulatorActivity : ComponentActivity() {

    companion object {
        const val EXTRA_ROM = "rom"
        const val EXTRA_CORE = "core"
        const val EXTRA_SYSTEM = "system"
        const val EXTRA_RESTART = "restart"
        const val EXTRA_SAVE_NAME = "catalog-save-name"
    }

    private lateinit var retroView: GLRetroView
    private lateinit var gameName: String
    private val navigation = GamepadNavigation()
    private var menuOpen by mutableStateOf(false)
    private var inSettings by mutableStateOf(false)
    private var settingsVersion by mutableStateOf(0)
    private var perfectScale = 0
    private var isGenesis = false
    private lateinit var controllerProfiles: ControllerProfiles
    private lateinit var gameConsole: GameConsole
    private var isPsp = false
    private var isPs1 = false
    private val held = mutableSetOf<Int>()
    private var boxW = 0
    private var boxH = 0
    private var bufW = 0
    private var bufH = 0
    private var fixedBuffer = false

    private lateinit var saveFiles: GameSaves
    private val autoState get() = saveFiles.automatic
    private val slotState get() = saveFiles.manual
    private val sramFile get() = saveFiles.sram

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val romPath = intent.getStringExtra(EXTRA_ROM)
        val coreLib = intent.getStringExtra(EXTRA_CORE)
        if (romPath == null || coreLib == null) { finish(); return }
        gameName = intent.getStringExtra(EXTRA_SAVE_NAME)?.takeIf { it.matches(Regex("[a-f0-9]{64}")) }
            ?: File(romPath).nameWithoutExtension
        Settings.init(this)
        isGenesis = coreLib.contains("genesis")
        isPsp = coreLib.contains("ppsspp")
        isPs1 = coreLib.contains("pcsx_rearmed")
        gameConsole = GameConsole.values().firstOrNull { it.coreLib == coreLib } ?: GameConsole.SNES
        controllerProfiles = ControllerProfiles(this)
        saveFiles = GameSaves(filesDir, gameConsole, gameName).apply { prepare() }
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
            savesDirectory = saveFiles.savesDirectory.absolutePath
            saveRAMState = sramFile.takeIf { it.exists() }?.readBytes()
            shader = pickShader()
            variables = when {
                Settings.lowPowerVideo && isPsp -> arrayOf(
                    Variable("ppsspp_internal_resolution", "480x272"),
                    Variable("ppsspp_frameskip", "1"),
                    Variable("ppsspp_auto_frameskip", "enabled")
                )
                Settings.lowPowerVideo && isPs1 -> arrayOf(
                    Variable("pcsx_rearmed_frameskip_type", "Auto"),
                    Variable("pcsx_rearmed_gpu_thread_rendering", "enabled")
                )
                else -> emptyArray()
            }
            preferLowLatencyAudio = !(Settings.lowPowerVideo && (isPsp || isPs1))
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
            if (!intent.getBooleanExtra(EXTRA_RESTART, false)) {
                saveFiles.checkpoints.any { checkpoint ->
                    runCatching { retroView.unserializeState(checkpoint.readBytes()) }.getOrDefault(false)
                }
            }
        }
    }

    // ---------- Entrada (teclado, controle remoto, gamepads USB/Bluetooth) ----------

    // Assign ports by actual input instead of the system's list of connected or virtual devices.
    private val controllerPorts = IntArray(2) { -1 }
    private val heldButtons = Array(2) { mutableSetOf<Int>() }
    private val dpadKeys = Array(2) { mutableSetOf<Int>() }
    private val dpadAxes = Array(2) { FloatArray(2) }

    private fun portOf(device: InputDevice?, active: Boolean): Int? {
        if (device == null || !ControllerProfiles.isController(device)) return 0
        val assigned = controllerPorts.indexOf(device.id)
        if (assigned >= 0) return assigned
        if (!active) return null
        val preferred = controllerProfiles.player(device)
        val free = preferred ?: controllerPorts.indices.firstOrNull { port ->
            val old = controllerPorts[port]
            controllerProfiles.assigned(port) == null && (old < 0 || InputDevice.getDevice(old) == null)
        } ?: return null
        if (free < 0) return null
        releasePort(free)
        controllerPorts[free] = device.id
        return free
    }

    private fun updateDpad(port: Int) {
        val keys = dpadKeys[port]
        val keyX = when {
            KeyEvent.KEYCODE_DPAD_LEFT in keys -> -1f
            KeyEvent.KEYCODE_DPAD_RIGHT in keys -> 1f
            else -> 0f
        }
        val keyY = when {
            KeyEvent.KEYCODE_DPAD_UP in keys -> -1f
            KeyEvent.KEYCODE_DPAD_DOWN in keys -> 1f
            else -> 0f
        }
        retroView.sendMotionEvent(
            GLRetroView.MOTION_SOURCE_DPAD,
            if (keyX != 0f) keyX else dpadAxes[port][0],
            if (keyY != 0f) keyY else dpadAxes[port][1],
            port
        )
    }

    private fun releasePort(port: Int) {
        heldButtons[port].forEach { retroView.sendKeyEvent(KeyEvent.ACTION_UP, it, port) }
        heldButtons[port].clear()
        dpadKeys[port].clear()
        dpadAxes[port].fill(0f)
        updateDpad(port)
        retroView.sendMotionEvent(GLRetroView.MOTION_SOURCE_ANALOG_LEFT, 0f, 0f, port)
        retroView.sendMotionEvent(GLRetroView.MOTION_SOURCE_ANALOG_RIGHT, 0f, 0f, port)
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

    private fun gameButton(key: Int): Int = when {
        key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER -> KeyEvent.KEYCODE_BUTTON_START
        (isPsp || isPs1 || !Settings.nintendoLayout) -> when (key) {
            // GLRetroView.sendKeyEvent expects the RetroPad layout.
            KeyEvent.KEYCODE_BUTTON_A -> KeyEvent.KEYCODE_BUTTON_B
            KeyEvent.KEYCODE_BUTTON_B -> KeyEvent.KEYCODE_BUTTON_A
            KeyEvent.KEYCODE_BUTTON_X -> KeyEvent.KEYCODE_BUTTON_Y
            KeyEvent.KEYCODE_BUTTON_Y -> KeyEvent.KEYCODE_BUTTON_X
            else -> key
        }
        else -> key
    }

    private val pauseHolds = mutableMapOf<Pair<Int, Int>, Job>()
    private val stickHolds = arrayOfNulls<Job>(2)
    private val stickButtons = setOf(KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.KEYCODE_BUTTON_THUMBR)

    private fun handlePauseHold(event: KeyEvent, button: Int): Boolean {
        val input = event.deviceId to event.keyCode
        if (event.action == KeyEvent.ACTION_UP) {
            val hold = pauseHolds.remove(input) ?: return false
            val tap = hold.isActive && !event.isCanceled && !menuOpen
            hold.cancel()
            if (tap) {
                val port = portOf(event.device, true) ?: return true
                retroView.sendKeyEvent(KeyEvent.ACTION_DOWN, button, port)
                lifecycleScope.launch {
                    delay(100)
                    retroView.sendKeyEvent(KeyEvent.ACTION_UP, button, port)
                }
            }
            return true
        }
        if (menuOpen || event.action != KeyEvent.ACTION_DOWN) return false
        if (event.repeatCount == 0 && input !in pauseHolds) {
            portOf(event.device, true) ?: return true
            pauseHolds[input] = lifecycleScope.launch {
                delay(1_000)
                if (!menuOpen) setMenu(true)
            }
        }
        return true
    }

    private fun updateStickShortcut(port: Int) {
        if (heldButtons[port].containsAll(stickButtons)) {
            if (stickHolds[port] == null) {
                stickHolds[port] = lifecycleScope.launch {
                    delay(1_000)
                    if (!menuOpen) setMenu(true)
                }
            }
        } else {
            stickHolds[port]?.cancel()
            stickHolds[port] = null
        }
    }

    private fun cancelPauseShortcuts() {
        pauseHolds.values.forEach { it.cancel() }
        pauseHolds.clear()
        for (port in stickHolds.indices) {
            stickHolds[port]?.cancel()
            stickHolds[port] = null
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (!::retroView.isInitialized) return super.dispatchKeyEvent(event)
        val mapped = controllerProfiles.mapping(event.device, gameConsole, event.keyCode)
        val menuNavigation = menuOpen && navigationKey(event).keyCode in setOf(
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT
        )
        if (mapped == ControllerProfiles.PAUSE && !menuNavigation) {
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) {
                if (inSettings) inSettings = false else setMenu(!menuOpen)
            }
            return true
        }
        val gameplayButton = mapped ?: gameButton(event.keyCode)
        if ((gameplayButton == KeyEvent.KEYCODE_BUTTON_START || gameplayButton == KeyEvent.KEYCODE_BUTTON_SELECT) &&
            handlePauseHold(event, gameplayButton)) return true
        val uiEvent = if (menuOpen) navigationKey(event) else event
        val key = uiEvent.keyCode
        if (key == KeyEvent.KEYCODE_BACK || key == KeyEvent.KEYCODE_MENU || key == KeyEvent.KEYCODE_BUTTON_MODE) {
            if (event.action == KeyEvent.ACTION_UP) {
                if (inSettings) inSettings = false else setMenu(!menuOpen)
            }
            return true
        }
        if (menuOpen) return super.dispatchKeyEvent(uiEvent)
        val directionKey = mapped ?: key
        val directions = when (directionKey) {
            KeyEvent.KEYCODE_DPAD_UP_LEFT -> listOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_LEFT)
            KeyEvent.KEYCODE_DPAD_UP_RIGHT -> listOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_RIGHT)
            KeyEvent.KEYCODE_DPAD_DOWN_LEFT -> listOf(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT)
            KeyEvent.KEYCODE_DPAD_DOWN_RIGHT -> listOf(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT)
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> listOf(directionKey)
            else -> emptyList()
        }
        val button = gameplayButton
        if (directions.isEmpty() && !KeyEvent.isGamepadButton(button)) return super.dispatchKeyEvent(event)
        val pressed = event.action == KeyEvent.ACTION_DOWN
        if (!pressed && event.action != KeyEvent.ACTION_UP) return true
        val port = portOf(event.device, pressed) ?: return true
        if (directions.isNotEmpty()) {
            if (pressed) dpadKeys[port].addAll(directions) else dpadKeys[port].removeAll(directions.toSet())
            updateDpad(port)
        } else {
            val changed = if (pressed) heldButtons[port].add(button) else heldButtons[port].remove(button)
            if (changed) {
                retroView.sendKeyEvent(event.action, button, port)
                if (button in stickButtons) updateStickShortcut(port)
            }
        }
        return true
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (!::retroView.isInitialized || !event.isFromSource(InputDevice.SOURCE_JOYSTICK)) {
            return super.dispatchGenericMotionEvent(event)
        }
        if (menuOpen) return navigation.move(event, ::dispatchKeyEvent)
        val leftX = event.getAxisValue(MotionEvent.AXIS_X)
        val leftY = event.getAxisValue(MotionEvent.AXIS_Y)
        val rightX = event.getAxisValue(MotionEvent.AXIS_Z)
        val rightY = event.getAxisValue(MotionEvent.AXIS_RZ)
        val hatX = event.getAxisValue(MotionEvent.AXIS_HAT_X)
        val hatY = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
        val active = listOf(leftX, leftY, hatX, hatY).any { kotlin.math.abs(it) >= 0.5f }
        val port = portOf(event.device, active) ?: return true
        val classic = !isPsp && !isPs1
        val deadZone = controllerProfiles.deadZone(event.device, gameConsole)
        fun analog(value: Float) = if (kotlin.math.abs(value) < deadZone) 0f else value
        fun direction(hat: Float, stick: Float): Float {
            val value = if (hat != 0f) hat else if (classic) stick else 0f
            return if (kotlin.math.abs(value) >= maxOf(deadZone, 0.35f)) kotlin.math.sign(value) else 0f
        }
        dpadAxes[port][0] = direction(hatX, leftX)
        dpadAxes[port][1] = direction(hatY, leftY)
        updateDpad(port)
        retroView.sendMotionEvent(GLRetroView.MOTION_SOURCE_ANALOG_LEFT, analog(leftX), analog(leftY), port)
        retroView.sendMotionEvent(GLRetroView.MOTION_SOURCE_ANALOG_RIGHT, analog(rightX), analog(rightY), port)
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
        if (open) {
            cancelPauseShortcuts()
            releaseTouchKeys()
            for (port in controllerPorts.indices) releasePort(port)
        }
        retroView.frameSpeed = if (open) 0 else 1
        retroView.audioEnabled = !open
    }

    private fun saveSlot() {
        runCatching { saveFiles.write(slotState, retroView.serializeState()) }
            .onSuccess { toast("Jogo salvo") }
            .onFailure { toast("Não foi possível salvar") }
        setMenu(false)
    }

    private fun loadSlot() {
        val restored = saveFiles.checkpoints.any { checkpoint ->
            runCatching { retroView.unserializeState(checkpoint.readBytes()) }.getOrDefault(false)
        }
        if (restored) {
            toast("Jogo carregado")
            setMenu(false)
        } else {
            toast("Nenhum salvamento pôde ser carregado")
        }
    }

    private fun persist() {
        if (!::retroView.isInitialized) return
        runCatching { saveFiles.write(autoState, retroView.serializeState()) }
        runCatching { saveFiles.write(sramFile, retroView.serializeSRAM()) }
    }

    private fun exitGame() { persist(); finish() }

    override fun onPause() {
        cancelPauseShortcuts()
        if (::retroView.isInitialized) {
            releaseTouchKeys()
            for (port in controllerPorts.indices) releasePort(port)
        }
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
            MenuButton("Salvar agora", onSave)
            MenuButton("Carregar último save", onLoad)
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
