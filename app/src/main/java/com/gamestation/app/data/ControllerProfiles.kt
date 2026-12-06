package com.gamestation.app.data

import android.content.Context
import android.view.InputDevice
import android.view.KeyEvent

class ControllerProfiles(context: Context) {
    private val settings = context.getSharedPreferences("controller-profiles", Context.MODE_PRIVATE)

    fun player(device: InputDevice): Int? =
        (0..1).firstOrNull { settings.getString("player:$it", null) == identity(device) }

    fun assigned(port: Int): InputDevice? {
        val assigned = settings.getString("player:$port", null) ?: return null
        return InputDevice.getDeviceIds().asSequence().mapNotNull(InputDevice::getDevice)
            .firstOrNull { isController(it) && identity(it) == assigned }
    }

    fun assign(port: Int, device: InputDevice) {
        val id = identity(device)
        val edit = settings.edit()
        for (other in 0..1) {
            if (settings.getString("player:$other", null) == id) edit.remove("player:$other")
        }
        edit.putString("player:$port", id).apply()
    }

    fun clearPlayers() = settings.edit().remove("player:0").remove("player:1").apply()

    fun mapping(device: InputDevice?, console: GameConsole, physicalKey: Int): Int? {
        if (device == null) return null
        return settings.getInt("${prefix(device, console)}key:$physicalKey", -1).takeIf { it != -1 }
    }

    fun boundKey(device: InputDevice, console: GameConsole, action: Int): Int? {
        val prefix = "${prefix(device, console)}key:"
        return settings.all.entries.firstOrNull { it.key.startsWith(prefix) && it.value == action }
            ?.key?.removePrefix(prefix)?.toIntOrNull()
    }

    fun bind(device: InputDevice, console: GameConsole, physicalKey: Int, action: Int) {
        val prefix = prefix(device, console)
        val edit = settings.edit()
        for ((key, value) in settings.all) {
            if (key.startsWith("${prefix}key:") && value == action) edit.remove(key)
        }
        edit.putInt("${prefix}key:$physicalKey", action).apply()
    }

    fun deadZone(device: InputDevice?, console: GameConsole): Float =
        if (device == null) 0.20f else settings.getFloat("${prefix(device, console)}dead-zone", 0.20f)

    fun setDeadZone(device: InputDevice, console: GameConsole, value: Float) {
        settings.edit().putFloat("${prefix(device, console)}dead-zone", value).apply()
    }

    fun reset(device: InputDevice, console: GameConsole) {
        val prefix = prefix(device, console)
        val edit = settings.edit()
        settings.all.keys.filter { it.startsWith(prefix) }.forEach { edit.remove(it) }
        edit.apply()
    }

    private fun prefix(device: InputDevice, console: GameConsole) = "profile:${identity(device)}:${console.name}:"

    private fun identity(device: InputDevice): String {
        val twins = InputDevice.getDeviceIds().asSequence().mapNotNull(InputDevice::getDevice)
            .count { isController(it) && it.descriptor == device.descriptor }
        return if (twins > 1) "${device.descriptor}/${device.controllerNumber}" else device.descriptor
    }

    companion object {
        const val PAUSE = -2

        fun isController(device: InputDevice?): Boolean = device != null &&
            (device.supportsSource(InputDevice.SOURCE_GAMEPAD) ||
                device.supportsSource(InputDevice.SOURCE_JOYSTICK) || device.controllerNumber > 0)

        fun buttonName(keyCode: Int): String = KeyEvent.keyCodeToString(keyCode).removePrefix("KEYCODE_")
    }
}
