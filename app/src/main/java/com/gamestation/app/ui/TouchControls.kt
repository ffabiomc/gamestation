package com.gamestation.app.ui

import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt

private val Fill = Color(0x33FFFFFF)
private val FillPressed = Color(0x77FFFFFF)
private val Line = Color(0x66FFFFFF)

/**
 * Controles na tela para jogar no celular: joystick à esquerda, botões à direita.
 * Os códigos de tecla são os mesmos de um controle físico (a biblioteca já converte para o console).
 */
@Composable
fun TouchControls(isGenesis: Boolean, onKey: (Int, Boolean) -> Unit, onMenu: () -> Unit) {
    Box(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp)) {
        Pill("Menu", Modifier.align(Alignment.TopCenter), onPress = { if (it) onMenu() })
        VirtualJoystick(onKey, Modifier.align(Alignment.BottomStart))

        if (isGenesis) {
            // Mega Drive: A, B, C (o core usa B, A e R do controle padrão)
            Row(
                Modifier.align(Alignment.BottomEnd).padding(bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                RoundButton("A", KeyEvent.KEYCODE_BUTTON_B, onKey)
                RoundButton("B", KeyEvent.KEYCODE_BUTTON_A, onKey)
                RoundButton("C", KeyEvent.KEYCODE_BUTTON_R1, onKey)
            }
            Pill("Start", Modifier.align(Alignment.BottomCenter)) { onKey(KeyEvent.KEYCODE_BUTTON_START, it) }
        } else {
            Pill("L", Modifier.align(Alignment.TopStart), wide = true) { onKey(KeyEvent.KEYCODE_BUTTON_L1, it) }
            Pill("R", Modifier.align(Alignment.TopEnd), wide = true) { onKey(KeyEvent.KEYCODE_BUTTON_R1, it) }
            Box(Modifier.align(Alignment.BottomEnd).size(180.dp)) {
                RoundButton("X", KeyEvent.KEYCODE_BUTTON_X, onKey, Modifier.align(Alignment.TopCenter))
                RoundButton("B", KeyEvent.KEYCODE_BUTTON_B, onKey, Modifier.align(Alignment.BottomCenter))
                RoundButton("Y", KeyEvent.KEYCODE_BUTTON_Y, onKey, Modifier.align(Alignment.CenterStart))
                RoundButton("A", KeyEvent.KEYCODE_BUTTON_A, onKey, Modifier.align(Alignment.CenterEnd))
            }
            Row(Modifier.align(Alignment.BottomCenter), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Pill("Select") { onKey(KeyEvent.KEYCODE_BUTTON_SELECT, it) }
                Pill("Start") { onKey(KeyEvent.KEYCODE_BUTTON_START, it) }
            }
        }
    }
}

/** Reage a toque: onPress(true) ao encostar, onPress(false) ao soltar. Cada controle é independente (multitoque). */
private fun Modifier.pressable(onPress: (Boolean) -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown()
        down.consume()
        onPress(true)
        waitForUpOrCancellation()
        onPress(false)
    }
}

@Composable
private fun RoundButton(
    label: String,
    keyCode: Int,
    onKey: (Int, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var pressed by remember { mutableStateOf(false) }
    val view = LocalView.current
    Box(
        modifier
            .size(60.dp)
            .clip(CircleShape)
            .background(if (pressed) FillPressed else Fill)
            .border(1.dp, Line, CircleShape)
            .pressable { p ->
                pressed = p
                if (p) view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                onKey(keyCode, p)
            },
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun Pill(
    label: String,
    modifier: Modifier = Modifier,
    wide: Boolean = false,
    onPress: (Boolean) -> Unit
) {
    var pressed by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier
            .size(if (wide) 76.dp else 64.dp, 32.dp)
            .clip(shape)
            .background(if (pressed) FillPressed else Fill)
            .border(1.dp, Line, shape)
            .pressable { p -> pressed = p; onPress(p) },
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = Color.White, fontSize = 13.sp)
    }
}

@Composable
private fun VirtualJoystick(onKey: (Int, Boolean) -> Unit, modifier: Modifier = Modifier) {
    var knob by remember { mutableStateOf(Offset.Zero) }
    val state = remember { BooleanArray(4) }
    val codes = intArrayOf(
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT
    )

    fun apply(up: Boolean, down: Boolean, left: Boolean, right: Boolean) {
        val now = booleanArrayOf(up, down, left, right)
        for (i in 0..3) {
            if (state[i] != now[i]) {
                state[i] = now[i]
                onKey(codes[i], now[i])
            }
        }
    }

    Box(
        modifier
            .size(150.dp)
            .clip(CircleShape)
            .background(Color(0x26FFFFFF))
            .border(1.dp, Line, CircleShape)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val radius = size.width / 2f
                    val center = Offset(radius, size.height / 2f)

                    fun update(p: Offset) {
                        val d = p - center
                        val dead = radius * 0.28f
                        var horizontal = abs(d.x) > dead
                        var vertical = abs(d.y) > dead
                        if (abs(d.x) > 2 * abs(d.y)) vertical = false
                        if (abs(d.y) > 2 * abs(d.x)) horizontal = false
                        apply(vertical && d.y < 0, vertical && d.y > 0, horizontal && d.x < 0, horizontal && d.x > 0)
                        val len = d.getDistance()
                        val limit = radius * 0.55f
                        knob = if (len > limit) d * (limit / len) else d
                    }

                    down.consume()
                    update(down.position)
                    var pressed = true
                    while (pressed) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null || !change.pressed) {
                            pressed = false
                        } else {
                            update(change.position)
                            change.consume()
                        }
                    }
                    knob = Offset.Zero
                    apply(false, false, false, false)
                }
            }
    ) {
        Box(
            Modifier
                .offset { IntOffset(knob.x.roundToInt(), knob.y.roundToInt()) }
                .align(Alignment.Center)
                .size(56.dp)
                .clip(CircleShape)
                .background(FillPressed)
        )
    }
}
