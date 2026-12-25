package me.magnum.melonds.ui.emulator.ui

import android.content.SharedPreferences

/**
 * Canonical STORM DS virtual directional control style.
 * Persists using the existing STORM DS key ("left_control_mode") and mirrors
 * canonical ("dpad_style") plus legacy boolean ("pref_touch_dpad_stick_mode")
 * so zero user preferences are lost across upgrades.
 */
enum class DpadStyle(
    val prefValue: String,
    val legacyLeftControlMode: String,
) {
    CROSS("cross", "dpad"),
    STICK("stick", "virtual_stick"),
    FLOATING("floating", "floating_stick");

    companion object {
        const val PREF_DPAD_STYLE = "dpad_style"
        const val PREF_LEFT_CONTROL_MODE = "left_control_mode"
        const val PREF_LEGACY_STICK_BOOL = "pref_touch_dpad_stick_mode"

        fun fromRaw(raw: String?): DpadStyle {
            return when (raw?.trim()?.lowercase()) {
                "stick", "virtual_stick", "analog" -> STICK
                "floating", "floating_stick" -> FLOATING
                else -> CROSS
            }
        }

        fun read(prefs: SharedPreferences): DpadStyle {
            val leftMode = prefs.getString(PREF_LEFT_CONTROL_MODE, null)
            if (!leftMode.isNullOrBlank()) {
                return fromRaw(leftMode)
            }
            val canonical = prefs.getString(PREF_DPAD_STYLE, null)
            if (!canonical.isNullOrBlank()) {
                return fromRaw(canonical)
            }
            return if (prefs.getBoolean(PREF_LEGACY_STICK_BOOL, false)) STICK else CROSS
        }

        fun write(prefs: SharedPreferences, style: DpadStyle) {
            prefs.edit()
                .putString(PREF_LEFT_CONTROL_MODE, style.legacyLeftControlMode)
                .putString(PREF_DPAD_STYLE, style.prefValue)
                .putBoolean(PREF_LEGACY_STICK_BOOL, style == STICK)
                .apply()
        }

        fun next(current: DpadStyle): DpadStyle = when (current) {
            CROSS -> STICK
            STICK -> FLOATING
            FLOATING -> CROSS
        }
    }
}
