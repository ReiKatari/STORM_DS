package me.magnum.melonds.impl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class PlatformFolderDiscoveryAndSgwRefreshTest {

    @Test
    fun findMissingReadablePlatformUriStrings_mergesOnlyDsAndDsiFoldersWhenUserDirsNonEmpty() {
        val tempRoot = createTempDirectory("storm_ds_platforms").toFile()
        try {
            val specs = FileSystemRomsRepository.PLATFORM_FOLDER_SPECS
            assertEquals(2, specs.size)
            specs.forEach { spec ->
                File(tempRoot, spec.relativePath).mkdirs()
            }

            // Existing non-empty user list containing one custom dir and Nintendo DS (via file://)
            val existing = listOf(
                "content://com.android.externalstorage.documents/tree/primary%3ACustomRoms",
                "file:///storage/emulated/0/GAMES/HANDHELDS/Nintendo DS",
            )

            val missing = FileSystemRomsRepository.findMissingReadablePlatformUriStrings(
                existingDirectoryUris = existing,
                storageRoots = listOf(tempRoot),
            )

            assertEquals(
                listOf(
                    "content://com.android.externalstorage.documents/tree/primary%3AGAMES%2FHANDHELDS%2FNintendo%20DSi",
                ),
                missing,
            )
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun detectPlatformFolderKind_classifiesDsAndDsiOnly() {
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
        assertNull(
            FileSystemRomsRepository.detectPlatformFolderKind(
                "content://com.android.externalstorage.documents/tree/primary%3AGAMES%2FHANDHELDS%2FNintendo%20DSi%20Enhanced",
            ),
        )
        assertNull(
            FileSystemRomsRepository.detectPlatformFolderKind(
                "content://com.android.externalstorage.documents/tree/primary%3AGAMES%2FHANDHELDS%2FNintendo%20DSiWare",
            ),
        )
        assertNull(
            FileSystemRomsRepository.detectPlatformFolderKind(
                "file:///storage/emulated/0/GAMES/WEARABLES/Nintendo%20Pokewalker/HeartGold_RU.nds",
            ),
        )
    }
}
