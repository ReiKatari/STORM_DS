package me.magnum.melonds.impl

import me.magnum.melonds.domain.model.PokewalkerRomDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class PlatformFolderDiscoveryAndSgwRefreshTest {

    @Test
    fun findMissingReadablePlatformUriStrings_mergesAllFiveReadableFoldersWhenUserDirsNonEmpty() {
        val tempRoot = createTempDirectory("storm_ds_platforms").toFile()
        try {
            val specs = FileSystemRomsRepository.PLATFORM_FOLDER_SPECS
            assertEquals(5, specs.size)
            specs.forEach { spec ->
                File(tempRoot, spec.relativePath).mkdirs()
            }

            // Existing non-empty user list containing one custom dir and two of the 5 folders (one via file://, one via SAF)
            val existing = listOf(
                "content://com.android.externalstorage.documents/tree/primary%3ACustomRoms",
                "file:///storage/emulated/0/GAMES/HANDHELDS/Nintendo DS",
                "content://com.android.externalstorage.documents/tree/primary%3AGAMES%2FHANDHELDS%2FNintendo%20DSiWare",
            )

            val missing = FileSystemRomsRepository.findMissingReadablePlatformUriStrings(
                existingDirectoryUris = existing,
                storageRoots = listOf(tempRoot),
            )

            assertEquals(
                listOf(
                    "content://com.android.externalstorage.documents/tree/primary%3AGAMES%2FHANDHELDS%2FNintendo%20DSi",
                    "content://com.android.externalstorage.documents/tree/primary%3AGAMES%2FHANDHELDS%2FNintendo%20DSi%20Enhanced",
                    "content://com.android.externalstorage.documents/tree/primary%3AGAMES%2FWEARABLES%2FNintendo%20Pokewalker",
                ),
                missing,
            )
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun detectPlatformFolderKind_andPokewalkerFolderPath_classifyAllFiveFoldersAccurately() {
        assertEquals(
            FileSystemRomsRepository.Companion.PlatformFolderKind.DS,
            FileSystemRomsRepository.detectPlatformFolderKind(
                "content://com.android.externalstorage.documents/tree/primary%3AGAMES%2FHANDHELDS%2FNintendo%20DS",
            ),
        )
        assertEquals(
            FileSystemRomsRepository.Companion.PlatformFolderKind.DSI,
            FileSystemRomsRepository.detectPlatformFolderKind(
                "content://com.android.externalstorage.documents/tree/primary%3AGAMES%2FHANDHELDS%2FNintendo%20DSi",
            ),
        )
        assertEquals(
            FileSystemRomsRepository.Companion.PlatformFolderKind.DSI_ENHANCED,
            FileSystemRomsRepository.detectPlatformFolderKind(
                "content://com.android.externalstorage.documents/tree/primary%3AGAMES%2FHANDHELDS%2FNintendo%20DSi%20Enhanced",
            ),
        )
        assertEquals(
            FileSystemRomsRepository.Companion.PlatformFolderKind.DSIWARE,
            FileSystemRomsRepository.detectPlatformFolderKind(
                "content://com.android.externalstorage.documents/tree/primary%3AGAMES%2FHANDHELDS%2FNintendo%20DSiWare",
            ),
        )
        assertEquals(
            FileSystemRomsRepository.Companion.PlatformFolderKind.POKEWALKER,
            FileSystemRomsRepository.detectPlatformFolderKind(
                "file:///storage/emulated/0/GAMES/WEARABLES/Nintendo%20Pokewalker/HeartGold_RU.nds",
            ),
        )
        assertTrue(
            PokewalkerRomDetector.isPokewalkerFolderPath(
                "content://com.android.externalstorage.documents/tree/primary%3AGAMES%2FWEARABLES%2FNintendo%20Pokewalker",
            ),
        )
        assertFalse(
            PokewalkerRomDetector.isPokewalkerFolderPath(
                "content://com.android.externalstorage.documents/tree/primary%3AGAMES%2FHANDHELDS%2FNintendo%20DSi",
            ),
        )
    }
}
