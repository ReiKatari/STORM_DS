package me.magnum.melonds.ui.emulator.input

import android.hardware.input.InputManager
import android.os.Build
import android.view.InputDevice
import android.view.KeyEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.magnum.melonds.domain.model.ControllerConfiguration
import me.magnum.melonds.domain.model.Input
import me.magnum.melonds.domain.model.InputConfig
import me.magnum.melonds.extensions.removeFirst
import me.magnum.melonds.ui.emulator.model.ConnectedControllersState

class ConnectedControllerManager : InputManager.InputDeviceListener {

    private var coroutineScope: CoroutineScope? = null
    private val currentControllerConfiguration = MutableStateFlow<ControllerConfiguration?>(null)

    private var _managedControllers = MutableStateFlow<List<InputDevice>>(emptyList())
    val managedControllers = _managedControllers.asStateFlow()

    private val _hasPhysicalGamepad = MutableStateFlow(false)
    val hasPhysicalGamepad: StateFlow<Boolean> = _hasPhysicalGamepad.asStateFlow()

    private val _controllerState = MutableStateFlow<ConnectedControllersState>(ConnectedControllersState.NoControllers)
    val controllersState: StateFlow<ConnectedControllersState> = _controllerState.asStateFlow()

    private var appContext: android.content.Context? = null

    fun setContext(context: android.content.Context) {
        appContext = context.applicationContext
        PlayerPortManager.refresh(context)
    }

    fun startTrackingControllers() {
        coroutineScope?.cancel()
        coroutineScope = CoroutineScope(Dispatchers.Main.immediate).also {
            it.launch {
                observeConnectedControllersState()
            }
            it.launch {
                _managedControllers.map { it.isNotEmpty() }.collect {
                    _hasPhysicalGamepad.value = it
                }
            }
        }
        initializeManagedInputControllers()
        appContext?.let { PlayerPortManager.refresh(it) }
    }

    fun stopTrackingControllers() {
        coroutineScope?.cancel()
        coroutineScope = null
        _managedControllers.value = emptyList()
        _hasPhysicalGamepad.value = false
    }

    fun setCurrentControllerConfiguration(controllerConfiguration: ControllerConfiguration) {
        currentControllerConfiguration.value = controllerConfiguration
    }

    override fun onInputDeviceAdded(deviceId: Int) {
        InputDevice.getDevice(deviceId)?.let { device ->
            if (isValidController(device)) {
                _managedControllers.update {
                    it.toMutableList().apply {
                        if (none { existing -> existing.id == device.id }) {
                            add(device)
                        }
                    }
                }
                appContext?.let { PlayerPortManager.refresh(it) }
            }
        }
    }

    override fun onInputDeviceRemoved(deviceId: Int) {
        _managedControllers.update {
            val deviceIndex = it.indexOfFirst { d -> d.id == deviceId }
            if (deviceIndex >= 0) {
                it.toMutableList().apply {
                    removeAt(deviceIndex)
                }
            } else {
                it
            }
        }
        appContext?.let { PlayerPortManager.refresh(it) }
    }

    override fun onInputDeviceChanged(deviceId: Int) {
        _managedControllers.update {
            val mutableList = it.toMutableList()
            mutableList.removeFirst { d -> d.id == deviceId }
            InputDevice.getDevice(deviceId)?.let { device ->
                if (isValidController(device)) {
                    mutableList.add(device)
                }
            }
            mutableList
        }
        appContext?.let { PlayerPortManager.refresh(it) }
    }

    private suspend fun observeConnectedControllersState() {
        combine(_managedControllers, currentControllerConfiguration) { managedControllers, controllerConfiguration ->
            if (managedControllers.isEmpty() || controllerConfiguration == null) {
                ConnectedControllersState.NoControllers
            } else {
                if (areSystemButtonsHandledByConnectedControllers(managedControllers, controllerConfiguration)) {
                    val assignedInputs = controllerConfiguration.inputMapper.filter {
                        val controllerAssignments = listOfNotNull(
                            it.assignment.takeUnless { a -> a == InputConfig.Assignment.None },
                            it.altAssignment.takeUnless { a -> a == InputConfig.Assignment.None },
                        )
                        controllerAssignments.any { assignment ->
                            when (assignment) {
                                is InputConfig.Assignment.Axis -> managedControllers.any { d -> d.getMotionRange(assignment.axisCode) != null }
                                is InputConfig.Assignment.Key -> managedControllers.any { d -> d.hasKeys(assignment.keyCode)[0] }
                                is InputConfig.Assignment.Chord -> managedControllers.any { d -> d.hasKeys(assignment.modifierKeyCode)[0] && d.hasKeys(assignment.triggerKeyCode)[0] }
                                InputConfig.Assignment.None -> false
                            }
                        }
                    }.map { it.input }
                    ConnectedControllersState.ControllersConnected(assignedInputs)
                } else {
                    ConnectedControllersState.NoControllers
                }
            }
        }.collect(_controllerState)
    }

    private fun initializeManagedInputControllers() {
        _managedControllers.update {
            val deviceList = mutableListOf<InputDevice>()
            InputDevice.getDeviceIds().forEach {
                InputDevice.getDevice(it)?.let { device ->
                    if (isValidController(device)) {
                        deviceList.add(device)
                    }
                }
            }
            deviceList
        }
        _hasPhysicalGamepad.value = _managedControllers.value.isNotEmpty()
    }

    private fun isValidController(device: InputDevice): Boolean {
        val isEnabled = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            device.isEnabled
        } else {
            true
        }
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

    private fun areSystemButtonsHandledByConnectedControllers(controllers: List<InputDevice>, controllerConfiguration: ControllerConfiguration): Boolean {
        return Input.SYSTEM_BUTTONS.all {
            val controllerSupportsAssignment = controllerConfiguration.getInputAssignments(it)?.any { assignment ->
                controllers.any { device ->
                    when (assignment) {
                        is InputConfig.Assignment.Axis -> device.getMotionRange(assignment.axisCode) != null
                        is InputConfig.Assignment.Key -> device.hasKeys(assignment.keyCode)[0]
                        is InputConfig.Assignment.Chord -> device.hasKeys(assignment.modifierKeyCode)[0] && device.hasKeys(assignment.triggerKeyCode)[0]
                        InputConfig.Assignment.None -> false
                    }
                }
            }

            controllerSupportsAssignment == true
        }
    }
}
