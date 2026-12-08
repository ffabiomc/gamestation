package com.gamestation.app.ui

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gamestation.app.data.ControllerProfiles
import com.gamestation.app.data.GameConsole
import java.util.Locale

class ControllerSetupState(private val profiles: ControllerProfiles) {
    private sealed interface Capture {
        data class Player(val port: Int) : Capture
        data class Button(val code: Int, val label: String) : Capture
    }

    var testing by mutableStateOf(false)
        private set
    var console by mutableStateOf(GameConsole.SNES)
    var device by mutableStateOf<InputDevice?>(null)
        private set
    var lastInput by mutableStateOf("")
        private set
    var axes by mutableStateOf("")
        private set
    var prompt by mutableStateOf("")
        private set
    var message by mutableStateOf("")
        private set

    private var profileVersion by mutableIntStateOf(0)
    private var capture: Capture? = null
    private var physicalKey: Pair<Int, Int>? = null

    fun toggleTest() {
        testing = !testing
        lastInput = ""
        axes = ""
    }

    fun assign(port: Int) {
        capture = Capture.Player(port)
        physicalKey = null
        prompt = "Aperte um botão no controle do Jogador ${port + 1}"
    }

    fun bind(code: Int, name: String) {
        capture = Capture.Button(code, name)
        physicalKey = null
        prompt = "Aperte o botão para $name"
    }

    fun clearPlayers() {
        profiles.clearPlayers()
        message = "Jogadores atribuídos automaticamente"
    }

    fun reset() {
        val selected = device ?: return
        profiles.reset(selected, console)
        profileVersion++
        message = "Perfil restaurado para ${selected.name} · ${console.label}"
    }

    fun changeDeadZone() {
        val selected = device ?: return
        val value = when (profiles.deadZone(selected, console)) {
            0.10f -> 0.20f
            0.20f -> 0.30f
            else -> 0.10f
        }
        profiles.setDeadZone(selected, console, value)
        message = "Zona morta: ${(value * 100).toInt()}% · ${selected.name}"
    }

    fun cancel(): Boolean {
        if (capture == null) return false
        capture = null
        physicalKey = null
        prompt = ""
        return true
    }

    fun onKey(event: KeyEvent): Boolean {
        val device = event.device ?: return false
        if (ControllerProfiles.isController(device)) {
            this.device = device
            val state = if (event.action == KeyEvent.ACTION_UP) "solto" else "pressionado"
            val action = if (testing && profiles.mapping(device, console, event.keyCode) == ControllerProfiles.PAUSE)
                " · Abre o menu de pausa" else ""
            lastInput = "${ControllerProfiles.buttonName(event.keyCode)} · $state$action"
        }
        if (testing) {
            if (event.keyCode == KeyEvent.KEYCODE_BACK) return false
            if (event.action == KeyEvent.ACTION_UP && event.keyCode == KeyEvent.KEYCODE_BUTTON_B &&
                event.eventTime - event.downTime >= 1_000) toggleTest()
            return true
        }
        val target = capture ?: return false
        if (event.keyCode == KeyEvent.KEYCODE_BACK || !ControllerProfiles.isController(device)) return false
        val key = event.deviceId to event.keyCode
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) physicalKey = key
        if (event.action == KeyEvent.ACTION_UP && physicalKey == key && !event.isCanceled) {
            when (target) {
                is Capture.Player -> {
                    profiles.assign(target.port, device)
                    message = "Jogador ${target.port + 1}: ${device.name}"
                }
                is Capture.Button -> {
                    profiles.bind(device, console, event.keyCode, target.code)
                    profileVersion++
                    message = "${target.label}: ${ControllerProfiles.buttonName(event.keyCode)} · ${device.name}"
                }
            }
            cancel()
        }
        return true
    }

    fun onMotion(event: MotionEvent): Boolean {
        if (!event.isFromSource(InputDevice.SOURCE_JOYSTICK)) return false
        val x = event.getAxisValue(MotionEvent.AXIS_X)
        val y = event.getAxisValue(MotionEvent.AXIS_Y)
        val rightX = event.getAxisValue(MotionEvent.AXIS_Z)
        val rightY = event.getAxisValue(MotionEvent.AXIS_RZ)
        val hatX = event.getAxisValue(MotionEvent.AXIS_HAT_X)
        val hatY = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
        if (maxOf(kotlin.math.abs(x), kotlin.math.abs(y), kotlin.math.abs(rightX),
                kotlin.math.abs(rightY), kotlin.math.abs(hatX), kotlin.math.abs(hatY)) >= 0.18f) {
            device = event.device
        }
        if (device?.id == event.deviceId) {
            axes = String.format(Locale.ROOT,
                "Esq. %+.1f / %+.1f · Dir. %+.1f / %+.1f · Direcional %+.0f / %+.0f",
                x, y, rightX, rightY, hatX, hatY)
        }
        return testing || capture != null
    }

    @Composable
    fun mappingLabel(action: Int): String {
        val selected = device
        return remember(profileVersion, selected, console, action) {
            selected?.let { profiles.boundKey(it, console, action) }
                ?.let { ControllerProfiles.buttonName(it) } ?: "Padrão"
        }
    }

    fun selectedDeviceLabel(): String? = device?.let { active ->
        val player = profiles.player(active)?.let { " · P${it + 1}" }.orEmpty()
        active.name + player
    }

    fun playerLabel(port: Int): String = profiles.assigned(port)?.name ?: "Automático ou desconectado"
}

@Composable
fun ControllerSettings(state: ControllerSetupState, onBack: () -> Unit) {
    val first = remember { FocusRequester() }
    BackHandler {
        if (state.testing) state.toggleTest()
        else if (!state.cancel()) onBack()
    }
    LaunchedEffect(Unit) { first.requestFocus() }
    Column(Modifier.fillMaxSize().background(GsBlack).safeDrawingPadding().padding(28.dp)) {
        Text("Controles", color = Color.White, fontSize = 24.sp)
        Text(state.selectedDeviceLabel() ?: "Pressione um botão do joystick para identificá-lo.", color = GsGrayText)
        Text(state.lastInput.ifBlank { "Aguardando comando" }, color = Color.White)
        Text(state.axes, color = GsGrayText)
        val feedback = state.prompt.ifBlank { state.message }
        if (feedback.isNotBlank()) Text(feedback, color = Color.White)
        if (state.testing) {
            Text("Pressione os botões e mova os analógicos. Para sair, use Voltar ou segure B por um segundo.",
                color = GsGrayText)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SettingRow(if (state.testing) "Sair do teste" else "Testar controle", "",
                Modifier.focusRequester(first), onClick = state::toggleTest)
            if (state.testing) return@Column
            SettingRow("Atribuir Jogador 1", state.playerLabel(0)) { state.assign(0) }
            SettingRow("Atribuir Jogador 2", state.playerLabel(1)) { state.assign(1) }
            SettingRow("Atribuição automática", "") { state.clearPlayers() }
            SettingRow("Console do perfil", state.console.label) {
                val consoles = GameConsole.values()
                state.console = consoles[(state.console.ordinal + 1) % consoles.size]
            }
            SettingRow("Abrir menu de pausa", state.mappingLabel(ControllerProfiles.PAUSE)) {
                state.bind(ControllerProfiles.PAUSE, "abrir o menu de pausa")
            }
            val actions = remember(state.console) { controlActions(state.console) }
            for ((name, code) in actions) {
                SettingRow(name, state.mappingLabel(code)) { state.bind(code, name) }
            }
            SettingRow("Zona morta do analógico", "Alternar entre 10%, 20% e 30%") { state.changeDeadZone() }
            SettingRow("Restaurar perfil padrão", state.console.label) { state.reset() }
            SettingRow("Voltar", "", onClick = onBack)
        }
    }
}

private fun controlActions(console: GameConsole): List<Pair<String, Int>> {
    val buttons = when (console) {
        GameConsole.SNES -> listOf(
            "A" to KeyEvent.KEYCODE_BUTTON_A, "B" to KeyEvent.KEYCODE_BUTTON_B,
            "X" to KeyEvent.KEYCODE_BUTTON_X, "Y" to KeyEvent.KEYCODE_BUTTON_Y
        )
        GameConsole.MEGA_DRIVE -> listOf(
            "A" to KeyEvent.KEYCODE_BUTTON_B, "B" to KeyEvent.KEYCODE_BUTTON_A,
            "C" to KeyEvent.KEYCODE_BUTTON_R1
        )
        GameConsole.PS1, GameConsole.PSP -> listOf(
            "×" to KeyEvent.KEYCODE_BUTTON_B, "○" to KeyEvent.KEYCODE_BUTTON_A,
            "□" to KeyEvent.KEYCODE_BUTTON_Y, "△" to KeyEvent.KEYCODE_BUTTON_X
        )
    }
    val shoulders = if (console == GameConsole.MEGA_DRIVE) emptyList() else listOf(
        "R / R1" to KeyEvent.KEYCODE_BUTTON_R1, "L / L1" to KeyEvent.KEYCODE_BUTTON_L1
    )
    return buttons + shoulders + listOf(
        "Start" to KeyEvent.KEYCODE_BUTTON_START, "Select" to KeyEvent.KEYCODE_BUTTON_SELECT,
        "Direcional para cima" to KeyEvent.KEYCODE_DPAD_UP, "Direcional para baixo" to KeyEvent.KEYCODE_DPAD_DOWN,
        "Direcional para esquerda" to KeyEvent.KEYCODE_DPAD_LEFT, "Direcional para direita" to KeyEvent.KEYCODE_DPAD_RIGHT
    ) + if (console == GameConsole.PS1) listOf(
        "L2" to KeyEvent.KEYCODE_BUTTON_L2, "R2" to KeyEvent.KEYCODE_BUTTON_R2
    ) else emptyList()
}
