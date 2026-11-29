package me.magnum.melonds.domain.model

import android.content.pm.ActivityInfo

enum class AppOrientation(
    val prefValue: String,
    val systemOrientation: Int,
) {
    AUTO("auto", ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED),
    PORTRAIT("portrait", ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT),
    LANDSCAPE("landscape", ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);

    companion object {
        fun fromPrefValue(value: String?): AppOrientation {
            return when (value?.trim()?.lowercase()) {
                PORTRAIT.prefValue -> PORTRAIT
                LANDSCAPE.prefValue -> LANDSCAPE
                else -> AUTO
            }
        }
    }
}
