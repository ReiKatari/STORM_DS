package me.magnum.melonds.sgw

import android.net.Uri
import me.magnum.melonds.domain.model.rom.Rom

enum class SgwPlatform(val platformId: Int, val label: String) {
    NDS(184, "Nintendo DS"),
    DSI(185, "Nintendo DSi");

    companion object {
        fun fromPlatformId(id: Int): SgwPlatform = when (id) {
            185 -> DSI
            else -> NDS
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
