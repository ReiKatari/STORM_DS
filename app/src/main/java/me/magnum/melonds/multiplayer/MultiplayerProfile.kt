package me.magnum.melonds.multiplayer

import android.content.Context
import androidx.preference.PreferenceManager
import me.magnum.melonds.domain.model.MacAddress
import me.magnum.melonds.impl.SharedPreferencesSettingsRepository
import org.json.JSONObject

data class MultiplayerProfile(
    val nickname: String,
    val message: String,
    val colour: Int,
    val symbol: String,
    val birthdayDay: Int,
    val birthdayMonth: Int,
    val firmwareLanguage: Int = 1,
    val randomizeMacAddress: Boolean = false,
    val macAddress: String = "",
) {
    fun toJson(): JSONObject = JSONObject()
        .put("name", nickname)
        .put("message", message)
        .put("colour", colour)
        .put("symbol", symbol)

    companion object {
        const val NICKNAME_LENGTH = 10
        const val MESSAGE_LENGTH = 26
        val SYMBOLS = listOf("", "star", "heart", "note", "bolt", "moon", "crown", "smile", "flower", "leaf", "diamond", "pad")

        fun generateRandomDsMac(): String = MacAddress.randomDsAddress().toString()

        fun isValidMacAddress(mac: String): Boolean {
            val parts = mac.split(":", "-")
            if (parts.size != 6) return false
            return parts.all { it.length == 2 && it.toIntOrNull(16) != null }
        }

        fun formatMacAddress(mac: String): String {
            return mac.split(":", "-").joinToString(":") { it.uppercase() }
        }

        fun load(context: Context): MultiplayerProfile {
            val appContext = context.applicationContext
            val preferences = PreferenceManager.getDefaultSharedPreferences(appContext)
            val birthday = preferences.getString("firmware_settings_birthday", "01/01").orEmpty().split("/")
            val configuredLang = preferences.getString("firmware_settings_language", null)?.toIntOrNull()
                ?.takeIf { it in 0..5 }
                ?: SharedPreferencesSettingsRepository.resolveDefaultFirmwareLanguage(preferences)
            val randomizeMac = preferences.getBoolean("internal_randomize_mac_address", false)
            val storedMac = preferences.getString("internal_mac_address", null)
            val mac = if (!storedMac.isNullOrBlank() && isValidMacAddress(storedMac)) {
                formatMacAddress(storedMac)
            } else {
                generateRandomDsMac().also { generated ->
                    preferences.edit().putString("internal_mac_address", generated).apply()
                }
            }
            return MultiplayerProfile(
                nickname = preferences.getString("firmware_settings_nickname", "Player").orEmpty().take(NICKNAME_LENGTH),
                message = preferences.getString("firmware_settings_message", "Hello!").orEmpty().take(MESSAGE_LENGTH),
                colour = preferences.getInt("firmware_settings_colour", 0).coerceIn(0, 15),
                symbol = appContext.getSharedPreferences("watermelon_multiplayer", Context.MODE_PRIVATE)
                    .getString("symbol", "star").takeIf { it in SYMBOLS }.orEmpty(),
                birthdayDay = birthday.getOrNull(0)?.toIntOrNull()?.coerceIn(1, 31) ?: 1,
                birthdayMonth = birthday.getOrNull(1)?.toIntOrNull()?.coerceIn(1, 12) ?: 1,
                firmwareLanguage = configuredLang,
                randomizeMacAddress = randomizeMac,
                macAddress = mac,
            )
        }

        fun save(context: Context, profile: MultiplayerProfile): Boolean {
            val nickname = profile.nickname.trim().take(NICKNAME_LENGTH)
            if (nickname.isEmpty()) return false
            val appContext = context.applicationContext
            val preferences = PreferenceManager.getDefaultSharedPreferences(appContext)
            val editor = preferences.edit()
                .putString("firmware_settings_nickname", nickname)
                .putString("firmware_settings_message", profile.message.take(MESSAGE_LENGTH))
                .putInt("firmware_settings_colour", profile.colour.coerceIn(0, 15))
                .putString("firmware_settings_birthday", "%02d/%02d".format(profile.birthdayDay, profile.birthdayMonth))
                .putString("firmware_settings_language", profile.firmwareLanguage.coerceIn(0, 5).toString())
                .putBoolean("internal_randomize_mac_address", profile.randomizeMacAddress)
            val candidateMac = profile.macAddress.trim()
            if (isValidMacAddress(candidateMac)) {
                editor.putString("internal_mac_address", formatMacAddress(candidateMac))
            }
            val saved = editor.commit()
            return saved && appContext.getSharedPreferences("watermelon_multiplayer", Context.MODE_PRIVATE)
                .edit().putString("symbol", profile.symbol.takeIf { it in SYMBOLS }.orEmpty()).commit()
        }

        fun fromJson(value: JSONObject): MultiplayerProfile = MultiplayerProfile(
            nickname = value.optString("name").take(NICKNAME_LENGTH),
            message = value.optString("message").take(MESSAGE_LENGTH),
            colour = value.optInt("colour").coerceIn(0, 15),
            symbol = value.optString("symbol").takeIf { it in SYMBOLS }.orEmpty(),
            birthdayDay = 1,
            birthdayMonth = 1,
        )
    }
}
