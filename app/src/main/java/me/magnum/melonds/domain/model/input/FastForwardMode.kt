package me.magnum.melonds.domain.model.input

enum class FastForwardMode(val prefValue: String) {
    TOGGLE("toggle"),
    HOLD("hold"),
    ;

    companion object {
        fun fromPreferenceValue(value: String?): FastForwardMode {
            return if (value.equals(HOLD.prefValue, ignoreCase = true)) HOLD else TOGGLE
        }
    }
}
