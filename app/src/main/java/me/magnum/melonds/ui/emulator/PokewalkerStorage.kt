package me.magnum.melonds.ui.emulator

import android.content.Context
import me.magnum.melonds.MelonEmulator
import java.io.File

object PokewalkerStorage {
    private const val EEPROM_SIZE = 65536
    private const val DIR_NAME = "pokewalker"
    private const val FILE_NAME = "pokewalker.eeprom"

    private fun eepromFile(context: Context): File {
        val dir = File(context.applicationContext.filesDir, DIR_NAME)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return File(dir, FILE_NAME)
    }

    fun loadIntoCore(context: Context): Boolean {
        return runCatching {
            val file = eepromFile(context)
            if (!file.isFile || file.length() < EEPROM_SIZE) {
                return false
            }
            val bytes = file.readBytes()
            if (bytes.size < EEPROM_SIZE) {
                false
            } else {
                MelonEmulator.loadPokewalkerEeprom(bytes)
            }
        }.getOrDefault(false)
    }

    fun saveFromCore(context: Context): Boolean {
        return runCatching {
            val bytes = MelonEmulator.savePokewalkerEeprom() ?: return false
            if (bytes.size < EEPROM_SIZE) {
                return false
            }
            val file = eepromFile(context)
            file.writeBytes(bytes)
            true
        }.getOrDefault(false)
    }

    fun deleteEeprom(context: Context) {
        runCatching {
            val file = eepromFile(context)
            if (file.exists()) {
                file.delete()
            }
        }
    }
}
