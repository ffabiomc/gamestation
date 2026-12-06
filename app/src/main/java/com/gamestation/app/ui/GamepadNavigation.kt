package com.gamestation.app.ui

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent

fun navigationKey(event: KeyEvent): KeyEvent = when (event.keyCode) {
    KeyEvent.KEYCODE_BUTTON_A -> event.withKey(KeyEvent.KEYCODE_DPAD_CENTER)
    KeyEvent.KEYCODE_BUTTON_B -> event.withKey(KeyEvent.KEYCODE_BACK)
    else -> event
}

private fun KeyEvent.withKey(key: Int) = KeyEvent(
    downTime, eventTime, action, key, repeatCount, metaState, deviceId, scanCode, flags, source
)

/** Converts one stick or hat deflection into a focus move until it returns to neutral. */
class GamepadNavigation {
    private val directions = mutableMapOf<Int, Int>()

    fun move(event: MotionEvent, dispatch: (KeyEvent) -> Boolean): Boolean {
        if (!event.isFromSource(InputDevice.SOURCE_JOYSTICK)) return false
        val hatX = event.getAxisValue(MotionEvent.AXIS_HAT_X)
        val hatY = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
        val x = if (hatX != 0f) hatX else event.getAxisValue(MotionEvent.AXIS_X)
        val y = if (hatY != 0f) hatY else event.getAxisValue(MotionEvent.AXIS_Y)
        val direction = when {
            kotlin.math.abs(x) >= kotlin.math.abs(y) && x > 0.58f -> KeyEvent.KEYCODE_DPAD_RIGHT
            kotlin.math.abs(x) >= kotlin.math.abs(y) && x < -0.58f -> KeyEvent.KEYCODE_DPAD_LEFT
            y > 0.58f -> KeyEvent.KEYCODE_DPAD_DOWN
            y < -0.58f -> KeyEvent.KEYCODE_DPAD_UP
            else -> null
        }
        if (direction == null) {
            directions.remove(event.deviceId)
        } else if (directions.put(event.deviceId, direction) != direction) {
            dispatch(KeyEvent(KeyEvent.ACTION_DOWN, direction))
            dispatch(KeyEvent(KeyEvent.ACTION_UP, direction))
        }
        return true
    }
}
