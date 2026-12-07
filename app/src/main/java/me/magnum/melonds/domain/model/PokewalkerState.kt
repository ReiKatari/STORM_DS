package me.magnum.melonds.domain.model

enum class PokewalkerSkinVariant(val key: String, val consoleSkinKey: String, val buttonThemeKey: String) {
    CLASSIC("pokewalker_classic", "pokewalker_classic", "pokewalker_classic"),
    HEARTGOLD("pokewalker_heartgold", "pokewalker_heartgold", "pokewalker_johto"),
    SOULSILVER("pokewalker_soulsilver", "pokewalker_soulsilver", "pokewalker_johto");

    companion object {
        fun fromKey(key: String?): PokewalkerSkinVariant {
            return when (key?.lowercase()?.trim()) {
                "pokewalker_heartgold", "heartgold" -> HEARTGOLD
                "pokewalker_soulsilver", "soulsilver" -> SOULSILVER
                else -> CLASSIC
            }
        }
    }
}

enum class PokewalkerIrLinkState(val code: Int) {
    OFF(0),
    IDLE(1),
    ADVERTISING(2),
    CONNECTED(3),
    SYNCED(4);

    companion object {
        fun fromCode(code: Int): PokewalkerIrLinkState {
            return entries.firstOrNull { it.code == code } ?: IDLE
        }
    }
}

enum class PokewalkerScreenMode(val code: Int) {
    HOME(0),
    POKERADAR(1),
    DOWSING(2),
    CONNECT(3),
    TRAINER(4);

    companion object {
        fun fromCode(code: Int): PokewalkerScreenMode {
            return entries.firstOrNull { it.code == code } ?: HOME
        }
    }
}

data class PokewalkerSnapshot(
    val enabled: Boolean = true,
    val irLinkState: PokewalkerIrLinkState = PokewalkerIrLinkState.IDLE,
    val steps: Int = 0,
    val watts: Int = 0,
    val screenMode: PokewalkerScreenMode = PokewalkerScreenMode.HOME,
    val menuIndex: Int = 0,
    val caughtCount: Int = 0,
    val itemsFound: Int = 0,
    val strollActive: Boolean = false,
    val routeId: Int = 1,
    val speciesId: Int = 25,
    val packetCount: Int = 0,
    val lastIrCmd: Int = 0,
) {
    companion object {
        fun fromNativeArray(arr: IntArray?): PokewalkerSnapshot {
            if (arr == null || arr.size < 13) return PokewalkerSnapshot()
            return PokewalkerSnapshot(
                enabled = arr[0] != 0,
                irLinkState = PokewalkerIrLinkState.fromCode(arr[1]),
                steps = arr[2].coerceAtLeast(0),
                watts = arr[3].coerceAtLeast(0),
                screenMode = PokewalkerScreenMode.fromCode(arr[4]),
                menuIndex = arr[5].coerceAtLeast(0),
                caughtCount = arr[6].coerceAtLeast(0),
                itemsFound = arr[7].coerceAtLeast(0),
                strollActive = arr[8] != 0,
                routeId = arr[9].coerceAtLeast(0),
                speciesId = arr[10].coerceAtLeast(0),
                packetCount = arr[11].coerceAtLeast(0),
                lastIrCmd = arr[12].coerceAtLeast(0),
            )
        }
    }
}

object PokewalkerRomDetector {
    fun isPokewalkerFolderPath(vararg rawPaths: String?): Boolean {
        return rawPaths.any { raw ->
            if (raw.isNullOrBlank()) return@any false
            val decoded = runCatching {
                java.net.URLDecoder.decode(raw.replace("+", "%2B"), "UTF-8")
            }.getOrDefault(raw)
            val segments = decoded
                .replace('\\', '/')
                .replace(':', '/')
                .split('/')
                .map { it.trim().lowercase() }
                .filter { it.isNotEmpty() }
            segments.any { it == "nintendo pokewalker" }
        }
    }

    fun isPokewalkerRom(rom: me.magnum.melonds.domain.model.rom.Rom): Boolean {
        return isPokewalkerRom(rom.gameCode, rom.name, rom.fileName) ||
            isPokewalkerFolderPath(rom.parentTreeUri?.toString(), rom.uri.toString())
    }

    fun isPokewalkerRom(
        gameCode: String?,
        title: String? = null,
        fileName: String? = null,
    ): Boolean {
        val rawCode = gameCode?.trim()?.uppercase()
        val code = rawCode
            ?.removePrefix("NTR-")
            ?.removePrefix("TWL-")
            ?.removePrefix("USG-")
        if (!code.isNullOrBlank() && (code.startsWith("IPK") || code.startsWith("IPG"))) {
            return true
        }
        val combined = listOfNotNull(title, fileName)
            .joinToString(" ")
            .trim()
            .lowercase()
            .replace('é', 'e')
        if (combined.isBlank()) return false
        return combined.contains("pokewalker") ||
            (combined.contains("pokemon") && (
                combined.contains("heartgold") ||
                    combined.contains("heart gold") ||
                    combined.contains("soulsilver") ||
                    combined.contains("soul silver")
                ))
    }

    fun isIrCartridgeRom(gameCode: String?): Boolean {
        val code = gameCode?.trim()?.uppercase()
            ?.removePrefix("NTR-")
            ?.removePrefix("TWL-")
            ?.removePrefix("USG-")
            ?: return false
        return code.startsWith("I")
    }
}
