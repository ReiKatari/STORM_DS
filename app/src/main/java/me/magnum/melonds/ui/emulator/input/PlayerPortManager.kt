package me.magnum.melonds.ui.emulator.input

import android.content.Context
import android.os.Build
import android.view.InputDevice
import android.view.KeyEvent
import androidx.preference.PreferenceManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ConnectedGamepadInfo(
    val deviceId: Int,
    val name: String,
    val descriptor: String,
    val isBluetoothOrWireless: Boolean,
    val port: Int, // 1 = Player 1, 2 = Player 2
)

object PlayerPortManager {
    private const val PREF_SWAPPED = "input_p1_p2_swapped"
    private const val PREF_P1_DESCRIPTOR = "input_p1_device_descriptor"
    private const val PREF_P2_DESCRIPTOR = "input_p2_device_descriptor"

    private val _connectedGamepads = MutableStateFlow<List<ConnectedGamepadInfo>>(emptyList())
    val connectedGamepads: StateFlow<List<ConnectedGamepadInfo>> = _connectedGamepads.asStateFlow()

    private val _portsSwapped = MutableStateFlow(false)
    val portsSwapped: StateFlow<Boolean> = _portsSwapped.asStateFlow()

    private val _activeControlPort = MutableStateFlow(1)
    val activeControlPort: StateFlow<Int> = _activeControlPort.asStateFlow()

    fun refresh(context: Context) {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val swapped = prefs.getBoolean(PREF_SWAPPED, false)
        _portsSwapped.value = swapped
        val savedP1 = prefs.getString(PREF_P1_DESCRIPTOR, null)
        val savedP2 = prefs.getString(PREF_P2_DESCRIPTOR, null)

        val rawDevices = InputDevice.getDeviceIds()
            .toList()
            .mapNotNull { InputDevice.getDevice(it) }
            .filter { isPhysicalController(it) }
            .distinctBy { it.id }

        val assigned = rawDevices.mapIndexed { idx, dev ->
            val desc = dev.descriptor ?: dev.name ?: "dev_${dev.id}"
            val basePort = when {
                savedP1 != null && desc == savedP1 -> 1
                savedP2 != null && desc == savedP2 -> 2
                idx == 0 -> 1
                idx == 1 -> 2
                else -> (idx % 2) + 1
            }
            val effectivePort = if (swapped) {
                if (basePort == 1) 2 else 1
            } else {
                basePort
            }
            val nameLower = (dev.name ?: "").lowercase()
            val isWireless = "bluetooth" in nameLower || "wireless" in nameLower || "xbox" in nameLower || "dualsense" in nameLower || "dualshock" in nameLower || "pro controller" in nameLower
            ConnectedGamepadInfo(
                deviceId = dev.id,
                name = dev.name ?: "Controller ${idx + 1}",
                descriptor = desc,
                isBluetoothOrWireless = isWireless,
                port = effectivePort,
            )
        }.sortedBy { it.port }

        _connectedGamepads.value = assigned
    }

    fun swapPorts(context: Context) {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val next = !prefs.getBoolean(PREF_SWAPPED, false)
        prefs.edit().putBoolean(PREF_SWAPPED, next).apply()
        _portsSwapped.value = next
        _activeControlPort.value = if (next) 2 else 1
        refresh(context)
    }

    fun swapPlayer1And2(context: Context) = swapPorts(context)

    fun getPlayer2Gamepad(): ConnectedGamepadInfo? =
        _connectedGamepads.value.firstOrNull { it.port == 2 }

    fun assignDevicePort(context: Context, descriptor: String, targetPort: Int) {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val editor = prefs.edit()
        editor.putBoolean(PREF_SWAPPED, false)
        if (targetPort == 1) {
            val prevP1 = prefs.getString(PREF_P1_DESCRIPTOR, null)
            editor.putString(PREF_P1_DESCRIPTOR, descriptor)
            if (prevP1 != null && prevP1 != descriptor) {
                editor.putString(PREF_P2_DESCRIPTOR, prevP1)
            }
        } else {
            val prevP2 = prefs.getString(PREF_P2_DESCRIPTOR, null)
            editor.putString(PREF_P2_DESCRIPTOR, descriptor)
            if (prevP2 != null && prevP2 != descriptor) {
                editor.putString(PREF_P1_DESCRIPTOR, prevP2)
            }
        }
        editor.apply()
        refresh(context)
    }

    fun setActiveControlPort(port: Int) {
        _activeControlPort.value = if (port == 2) 2 else 1
    }

    fun isPhysicalController(device: InputDevice): Boolean {
        val isEnabled = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) device.isEnabled else true
        val sources = device.sources
        val hasGamepadSource = (sources and (InputDevice.SOURCE_GAMEPAD or InputDevice.SOURCE_JOYSTICK)) != 0 ||
            device.supportsSource(InputDevice.SOURCE_GAMEPAD) ||
            device.supportsSource(InputDevice.SOURCE_JOYSTICK)
        val hasFaceButtons = device.hasKeys(
            KeyEvent.KEYCODE_BUTTON_A,
            KeyEvent.KEYCODE_BUTTON_B,
            KeyEvent.KEYCODE_BUTTON_X,
            KeyEvent.KEYCODE_BUTTON_Y,
            KeyEvent.KEYCODE_BUTTON_START,
            KeyEvent.KEYCODE_DPAD_CENTER,
        ).any { it } || (sources and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
        return isEnabled && !device.isVirtual && hasGamepadSource && hasFaceButtons
    }
}
