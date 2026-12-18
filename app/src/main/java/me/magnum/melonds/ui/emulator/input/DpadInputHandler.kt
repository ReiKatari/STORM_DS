package me.magnum.melonds.ui.emulator.input

import me.magnum.melonds.common.vibration.TouchVibrator
import me.magnum.melonds.domain.model.Input

class DpadInputHandler(
    inputListener: IInputListener,
    enableHapticFeedback: Boolean,
    touchVibrator: TouchVibrator
) : MultiButtonInputHandler(inputListener, enableHapticFeedback, touchVibrator) {

    override val isRadialDpad: Boolean = true

    override fun isFloatingStickMode(view: android.view.View): Boolean {
        return androidx.preference.PreferenceManager.getDefaultSharedPreferences(view.context)
            .getString("left_control_mode", null) == "floating_stick"
    }

    override fun getTopInput() = Input.UP
    override fun getLeftInput() = Input.LEFT
    override fun getBottomInput() = Input.DOWN
    override fun getRightInput() = Input.RIGHT
}