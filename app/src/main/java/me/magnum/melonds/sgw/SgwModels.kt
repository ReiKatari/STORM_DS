package me.magnum.melonds.sgw

import android.net.Uri
import me.magnum.melonds.domain.model.rom.Rom

enum class SgwPlatformFamily {
    NDS,
    DSI,
}

enum class SgwPlatform(
    val platformId: Int,
    val label: String,
    val matchFamily: SgwPlatformFamily,
) {
    NDS(184, "Nintendo DS", SgwPlatformFamily.NDS),
    DSI(185, "Nintendo DSi", SgwPlatformFamily.DSI),
    DSI_ENHANCED(0, "Nintendo DSi Enhanced", SgwPlatformFamily.NDS),
    DSIWARE(0, "Nintendo DSiWare", SgwPlatformFamily.DSI),
    POKEWALKER(815, "Nintendo Pokewalker", SgwPlatformFamily.NDS);

    val isDsiFamily: Boolean
        get() = matchFamily == SgwPlatformFamily.DSI

    companion object {
        fun fromPlatformId(id: Int): SgwPlatform = when (id) {
            185 -> DSI
            815 -> POKEWALKER
            else -> NDS
        }

        fun fromPlatformIdOrName(id: Int, name: String?): SgwPlatform? {
            val normalized = name.orEmpty()
                .trim()
                .lowercase()
                .replace('é', 'e')
                .replace(Regex("""[\s_\-]+"""), " ")
                .trim()
            return when {
                id == 815 || "pokewalker" in normalized -> POKEWALKER
                "dsi enhanced" in normalized || "dsi enchanced" in normalized -> DSI_ENHANCED
                "dsiware" in normalized || "dsi ware" in normalized -> DSIWARE
                id == 185 || normalized == "nintendo dsi" || normalized == "dsi" -> DSI
                id == 184 || normalized == "nintendo ds" || normalized == "nds" || normalized == "ds" -> NDS
                else -> null
            }
        }

        fun fromStoredNameOrId(storedName: String?, platformId: Int): SgwPlatform {
            if (!storedName.isNullOrBlank()) {
                entries.firstOrNull { it.name == storedName.trim() }?.let { return it }
            }
            return fromPlatformId(platformId)
        }
    }
}

enum class SgwSourceKind {
    MAIN_CATALOG,
    TRANSLATION,
}

enum class SgwEntryInstallStatus {
    NOT_INSTALLED,
    INSTALLED,
    UPDATE_AVAILABLE,
}

data class SgwTranslationRelease(
    val id: Int,
    val gameId: Int,
    val version: String,
    val translatorTeam: String,
    val notes: String,
    val fileUrl: String,
    val fileSizeBytes: Long,
    val updatedAt: String,
    val translationType: String? = null,
    val progress: Int? = null,
    val fileName: String? = null,
    val md5: String? = null,
    val crc: String? = null,
)

data class SgwGameEntry(
    val id: Int,
    val title: String,
    val normalizedTitle: String,
    val platform: SgwPlatform,
    val version: String,
    val releaseYear: Int?,
    val fileSizeBytes: Long,
    val coverUrl: String?,
    val downloadUrl: String,
    val fallbackDownloadUrl: String?,
    val sourceKind: SgwSourceKind,
    val hasTranslation: Boolean = false,
    val translatorTeam: String? = null,
    val translationReleaseId: Int? = null,
    val isStormTeam: Boolean = false,
    val regions: List<String> = emptyList(),
    val codeName: String? = null,
    val serialId: String? = null,
    val translationVersion: String? = null,
    val translationType: String? = null,
    val translationProgress: Int? = null,
    val translationNotes: String? = null,
    val fallbackDownloadUrls: List<String> = emptyList(),
    val md5: String? = null,
    val crc: String? = null,
    val fileName: String? = null,
    val gameVersion: String? = null,
    val isDsiEnhanced: Boolean = false,
    val isDsiWare: Boolean = false,
    val isPokewalker: Boolean = false,
    val editions: List<String> = emptyList(),
)

data class SgwInstalledMeta(
    val romUri: String,
    val fileName: String,
    val gameId: Int,
    val releaseId: Int,
    val platform: SgwPlatform,
    val version: String,
    val translationVersion: String?,
    val regions: List<String>,
    val isTranslated: Boolean,
    val md5: String?,
    val crc: String?,
)

data class SgwUpdateCandidate(
    val localRom: Rom,
    val localVersion: String?,
    val remoteEntry: SgwGameEntry,
    val updateReason: SgwUpdateReason,
)

enum class SgwUpdateReason {
    NEWER_VERSION,
    RUSSIAN_TRANSLATION_AVAILABLE,
    TRANSLATION_UPDATE,
}

data class SgwCatalogSnapshot(
    val ndsGames: List<SgwGameEntry> = emptyList(),
    val dsiGames: List<SgwGameEntry> = emptyList(),
    val dsiEnhancedGames: List<SgwGameEntry> = emptyList(),
    val dsiWareGames: List<SgwGameEntry> = emptyList(),
    val pokewalkerGames: List<SgwGameEntry> = emptyList(),
    val allCatalogGames: List<SgwGameEntry> = emptyList(),
    val translations: List<SgwGameEntry> = emptyList(),
    val updates: List<SgwUpdateCandidate> = emptyList(),
    val fetchedAtEpochMs: Long = 0L,
    val errorMessage: String? = null,
)

data class SgwDownloadProgress(
    val entryId: Int,
    val title: String,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val statusText: String,
    val isCompleted: Boolean = false,
    val isError: Boolean = false,
)

data class SgwReplaceResult(
    val success: Boolean,
    val newRomUri: Uri? = null,
    val newFileName: String? = null,
    val migratedSavesCount: Int = 0,
    val migratedStatesCount: Int = 0,
    val errorMessage: String? = null,
    val httpStatusCode: Int? = null,
)
