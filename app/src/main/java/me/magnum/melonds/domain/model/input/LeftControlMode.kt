package me.magnum.melonds.domain.model.input

enum class LeftControlMode(val prefValue: String) {
    DPAD("dpad"),
    VIRTUAL_STICK("virtual_stick"),
    FLOATING_STICK("floating_stick");

    companion object {
        fun fromPrefValue(value: String?): LeftControlMode {
            return entries.firstOrNull { it.prefValue.equals(value, ignoreCase = true) } ?: DPAD
        }
    }
}
