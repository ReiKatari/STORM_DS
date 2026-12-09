package me.magnum.melonds.domain.model.layout

import me.magnum.melonds.domain.model.Input

enum class LayoutComponent(val matchingInputs: List<Input>) {
    TOP_SCREEN(emptyList()),
    BOTTOM_SCREEN(emptyList()),
    HYBRID_SCREEN(emptyList()),
    DPAD(listOf(Input.UP, Input.DOWN, Input.LEFT, Input.RIGHT)),
    BUTTONS(listOf(Input.A, Input.B, Input.X, Input.Y)),
    BUTTON_START(listOf(Input.START)),
    BUTTON_SELECT(listOf(Input.SELECT)),
    BUTTON_L(listOf(Input.L)),
    BUTTON_R(listOf(Input.R)),
    BUTTON_HINGE(listOf(Input.HINGE)),
    BUTTON_FAST_FORWARD_TOGGLE(listOf(Input.FAST_FORWARD)),
    BUTTON_TOGGLE_SOFT_INPUT(listOf(Input.TOGGLE_SOFT_INPUT)),
    BUTTON_RESET(listOf(Input.RESET)),
    BUTTON_PAUSE(listOf(Input.PAUSE)),
    BUTTON_SWAP_SCREENS(listOf(Input.SWAP_SCREENS)),
    BUTTON_QUICK_SAVE(listOf(Input.QUICK_SAVE)),
    BUTTON_QUICK_LOAD(listOf(Input.QUICK_LOAD)),
    BUTTON_REWIND(listOf(Input.REWIND)),
    BUTTON_SCREENSHOT(listOf(Input.TAKE_SCREENSHOT)),
    BUTTON_MICROPHONE_TOGGLE(listOf(Input.MICROPHONE)),
    BUTTON_TRANSLATE(listOf(Input.TRANSLATE)),
    BUTTON_TOGGLE_EXTRA_BUTTONS(listOf(Input.TOGGLE_EXTRA_BUTTONS)),
    BUTTON_LOCK_ROTATION(listOf(Input.LOCK_ROTATION)),
    BUTTON_TOGGLE_ANALOG_STICK(listOf(Input.TOGGLE_ANALOG_STICK)),
    BUTTON_A(listOf(Input.A)),
    BUTTON_B(listOf(Input.B)),
    BUTTON_X(listOf(Input.X)),
    BUTTON_Y(listOf(Input.Y)),
    SLOT2_ANALOG(emptyList()),
    RIGHT_STICK(emptyList()),
    BUTTON_POKEWALKER(listOf(Input.TOGGLE_POKEWALKER));

    fun isScreen(): Boolean {
        return this == TOP_SCREEN || this == BOTTOM_SCREEN || this == HYBRID_SCREEN
    }

    fun isHotkeyButton(): Boolean {
        return this == BUTTON_HINGE ||
            this == BUTTON_FAST_FORWARD_TOGGLE ||
            this == BUTTON_TOGGLE_SOFT_INPUT ||
            this == BUTTON_RESET ||
            this == BUTTON_PAUSE ||
            this == BUTTON_SWAP_SCREENS ||
            this == BUTTON_QUICK_SAVE ||
            this == BUTTON_QUICK_LOAD ||
            this == BUTTON_REWIND ||
            this == BUTTON_SCREENSHOT ||
            this == BUTTON_MICROPHONE_TOGGLE ||
            this == BUTTON_TRANSLATE ||
            this == BUTTON_TOGGLE_EXTRA_BUTTONS ||
            this == BUTTON_LOCK_ROTATION ||
            this == BUTTON_TOGGLE_ANALOG_STICK ||
            this == BUTTON_POKEWALKER
    }

    fun supportsButtonMode(): Boolean {
        return this == BUTTON_A || this == BUTTON_B || this == BUTTON_X || this == BUTTON_Y
    }

    fun supportsRightStickMode(): Boolean {
        return this == RIGHT_STICK
    }
}
