package me.magnum.melonds.sgw

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SgwVersionMatcherTest {

    private fun fakeDesc(
        name: String,
        fileName: String,
        platform: SgwPlatform = SgwPlatform.NDS,
        gameCode: String = "",
        hash: String = "",
        installedMeta: SgwInstalledMeta? = null,
    ) = SgwVersionMatcher.LocalRomDescriptor(
        id = fileName,
        name = name,
        fileName = fileName,
        platform = platform,
        gameCode = gameCode,
        hash = hash,
        installedMeta = installedMeta,
    )

    private fun fakeEntry(
        id: Int,
        title: String,
        version: String,
        kind: SgwSourceKind = SgwSourceKind.MAIN_CATALOG,
        platform: SgwPlatform = SgwPlatform.NDS,
        regions: List<String> = emptyList(),
        hasTranslation: Boolean = kind == SgwSourceKind.TRANSLATION,
        translationVersion: String? = null,
        translationReleaseId: Int? = null,
        codeName: String? = null,
        md5: String? = null,
        crc: String? = null,
    ): SgwGameEntry = SgwGameEntry(
        id = id,
        title = title,
        normalizedTitle = SgwVersionMatcher.normalizeTitle(title),
        platform = platform,
        version = version,
        releaseYear = 2009,
        fileSizeBytes = 1024L,
        coverUrl = null,
        downloadUrl = "https://stormgamesworld.ru/api/games/$id/download",
        fallbackDownloadUrl = null,
        sourceKind = kind,
        hasTranslation = hasTranslation,
        translatorTeam = if (hasTranslation) "STORM TEAM" else null,
        translationReleaseId = translationReleaseId,
        regions = regions,
        codeName = codeName,
        translationVersion = translationVersion,
        md5 = md5,
        crc = crc,
    )

    @Test
    fun normalizeTitle_stripsRegionVersionAndExtension_preservesSequelNumbers() {
        assertEquals(
            "pokemon platinum",
            SgwVersionMatcher.normalizeTitle("Pokemon - Platinum (USA) [RUS v1.2].nds")
        )
        assertEquals(
            "new super mario bros",
            SgwVersionMatcher.normalizeTitle("New Super Mario Bros. (Europe) (Rev 2).zip")
        )
        assertEquals(
            "pokemon black 2",
            SgwVersionMatcher.normalizeTitle("Pokemon Black 2 (USA).nds")
        )
        assertEquals(
            "cooking mama 2",
            SgwVersionMatcher.normalizeTitle("Cooking Mama 2 (Europe) v1.0.nds")
        )
        assertEquals(
            "fifa 08",
            SgwVersionMatcher.normalizeTitle("FIFA 08 (USA).nds")
        )
        assertEquals(
            "super mario 64 ds",
            SgwVersionMatcher.normalizeTitle("Super Mario 64 DS (USA)_v1.2.nds")
        )
        assertEquals(
            "999",
            SgwVersionMatcher.normalizeTitle("999 (USA) build 3.nds")
        )
    }

    @Test
    fun extractVersion_handlesExplicitPrefixesAndAvoidsTitleRNumbers() {
        assertEquals("1.2", SgwVersionMatcher.extractVersion("Chrono_Trigger_v1.2.nds"))
        assertEquals("1.0", SgwVersionMatcher.extractVersion("Chrono Trigger [RUS v1.0].nds"))
        assertEquals("2", SgwVersionMatcher.extractVersion("New Super Mario Bros (Rev 2).nds"))
        assertEquals("1.4.2", SgwVersionMatcher.extractVersion("Game ver 1.4.2.nds"))
        assertEquals("1.4", SgwVersionMatcher.extractVersion("Chrono Trigger [US] (1.0 - NTR-YQUJ-USA - 5951554A) [RUS 1.4].nds"))
        assertEquals("1.4", SgwVersionMatcher.extractVersion("Chrono Trigger RUS v1.4.nds"))
        assertEquals("1.4", SgwVersionMatcher.extractVersion("Chrono Trigger [RUS] (1.4).nds"))
        assertEquals("1.0", SgwVersionMatcher.extractVersion("Chrono Trigger [US] (1.0 - NTR-YQUJ-USA - 5951554A).nds"))
        assertNull(SgwVersionMatcher.extractVersion("R4 Revolution.nds"))
        assertNull(SgwVersionMatcher.extractVersion("R-Type Command (USA).nds"))
        assertNull(SgwVersionMatcher.extractVersion("Pokemon Black 2 (USA).nds"))
    }

    @Test
    fun compareVersions_ordersSemanticVersionsProperly() {
        assertTrue(SgwVersionMatcher.isRemoteNewer("1.0", "1.2"))
        assertTrue(SgwVersionMatcher.isRemoteNewer("1.9", "1.10"))
        assertFalse(SgwVersionMatcher.isRemoteNewer(null, "1.0"))
        assertFalse(SgwVersionMatcher.isRemoteNewer(null, "1.0.0"))
        assertFalse(SgwVersionMatcher.isRemoteNewer(null, ""))
        assertTrue(SgwVersionMatcher.isRemoteNewer(null, "1.1"))
        assertFalse(SgwVersionMatcher.isRemoteNewer("2.0", "1.5"))
        assertFalse(SgwVersionMatcher.isRemoteNewer("1.2.0", "1.2"))
        assertFalse(SgwVersionMatcher.isRemoteNewer("1.0", ""))
    }

    @Test
    fun hasTranslationMarker_avoidsFalsePositivesAndDetectsRuAndCyrillic() {
        assertFalse(SgwVersionMatcher.hasTranslationMarker("Crusader of Centy.nds"))
        assertFalse(SgwVersionMatcher.hasTranslationMarker("Virus Shooter XX.nds"))
        assertFalse(SgwVersionMatcher.hasTranslationMarker("Kid Icarus (USA).nds"))
        assertFalse(SgwVersionMatcher.hasTranslationMarker("Rugrats (USA).nds"))

        assertTrue(SgwVersionMatcher.hasTranslationMarker("Chrono Trigger (RU).nds"))
        assertTrue(SgwVersionMatcher.hasTranslationMarker("Chrono Trigger [RUS].nds"))
        assertTrue(SgwVersionMatcher.hasTranslationMarker("Chrono_Trigger_ru_v1.0.nds"))
        assertTrue(SgwVersionMatcher.hasTranslationMarker("Хроно Триггер.nds"))
        assertTrue(SgwVersionMatcher.hasTranslationMarker("Chrono Trigger (STORM TEAM).nds"))
    }

    @Test
    fun extractRegionsFromRom_parsesBracketsAndGameCode4thChar() {
        assertEquals(setOf("US"), SgwVersionMatcher.extractRegionsFromRom("YQUE", "Chrono Trigger (USA).nds", "Chrono Trigger"))
        assertEquals(setOf("EU"), SgwVersionMatcher.extractRegionsFromRom("YQUP", "Chrono Trigger [EU].nds", "Chrono Trigger"))
        assertEquals(setOf("JP"), SgwVersionMatcher.extractRegionsFromRom("NTR-YQUJ-JPN", "Game.nds", "Game"))
        assertEquals(setOf("US", "EU"), SgwVersionMatcher.extractRegionsFromRom("", "Game (USA, Europe).nds", "Game"))
    }

    @Test
    fun findUpdates_doesNotTriggerFalseUpdateForUnversionedRomAt10() {
        val desc = fakeDesc("Chrono Trigger (RU)", "Chrono Trigger (RU).nds")
        val trans = fakeEntry(22, "Chrono Trigger", "1.0", SgwSourceKind.TRANSLATION)

        val updates = SgwVersionMatcher.findUpdatesForDescriptors(listOf(desc), emptyList(), listOf(trans))
        assertTrue(updates.isEmpty())
    }

    @Test
    fun findUpdates_isolatesNdsAndDsiPlatforms() {
        val dsiDesc = fakeDesc("Shantae", "Shantae (USA).dsi", platform = SgwPlatform.DSI)
        val ndsEntry = fakeEntry(99, "Shantae", "2.0", SgwSourceKind.MAIN_CATALOG, platform = SgwPlatform.NDS)
        val dsiEntry = fakeEntry(100, "Shantae", "1.2", SgwSourceKind.MAIN_CATALOG, platform = SgwPlatform.DSI)

        val mismatch = SgwVersionMatcher.findUpdatesForDescriptors(listOf(dsiDesc), listOf(ndsEntry), emptyList())
        assertTrue(mismatch.isEmpty())

        val match = SgwVersionMatcher.findUpdatesForDescriptors(listOf(dsiDesc), listOf(ndsEntry, dsiEntry), emptyList())
        assertEquals(1, match.size)
        assertEquals(SgwPlatform.DSI, match.first().remoteEntry.platform)

        val dsiWareDesc = fakeDesc("18th Gate", "18th Gate.dsi", platform = SgwPlatform.DSI)
        val dsiWareRemote = fakeEntry(1240, "18th Gate", "1.2", SgwSourceKind.MAIN_CATALOG, platform = SgwPlatform.DSI)
        val dsiEnhancedDesc = fakeDesc("Prince of Persia", "Prince of Persia.nds", platform = SgwPlatform.DSI_ENHANCED)
        val dsiEnhancedRemote = fakeEntry(1222, "Prince of Persia", "1.1", SgwSourceKind.MAIN_CATALOG, platform = SgwPlatform.DSI_ENHANCED)

        val dsiWareMatch = SgwVersionMatcher.findUpdatesForDescriptors(listOf(dsiWareDesc), listOf(dsiWareRemote, ndsEntry), emptyList())
        assertEquals(1, dsiWareMatch.size)
        assertEquals(SgwPlatform.DSI, dsiWareMatch.first().remoteEntry.platform)

        val enhMatch = SgwVersionMatcher.findUpdatesForDescriptors(listOf(dsiEnhancedDesc), listOf(dsiEnhancedRemote, dsiEntry), emptyList())
        assertEquals(1, enhMatch.size)
        assertEquals(SgwPlatform.DSI_ENHANCED, enhMatch.first().remoteEntry.platform)
    }

    @Test
    fun findUpdates_detectsNewerMainVersion() {
        val desc = fakeDesc("Mario Kart DS", "Mario Kart DS v1.0.nds")
        val entry = fakeEntry(10, "Mario Kart DS", "1.1", SgwSourceKind.MAIN_CATALOG)

        val updates = SgwVersionMatcher.findUpdatesForDescriptors(listOf(desc), listOf(entry), emptyList())
        assertEquals(1, updates.size)
        assertEquals(SgwUpdateReason.NEWER_VERSION, updates.first().reason)
        assertEquals("1.1", updates.first().remoteEntry.version)
    }

    @Test
    fun findUpdates_doesNotSuggestTranslationUpdateForUntranslated10Rom() {
        val desc = fakeDesc("Chrono Trigger", "Chrono Trigger (USA).nds")
        val trans = fakeEntry(
            id = 22,
            title = "Chrono Trigger",
            version = "1.0",
            kind = SgwSourceKind.TRANSLATION,
            hasTranslation = true,
            translationVersion = "1.4",
            translationReleaseId = 104,
        )

        val updates = SgwVersionMatcher.findUpdatesForDescriptors(listOf(desc), emptyList(), listOf(trans))
        assertTrue(updates.isEmpty())
    }

    @Test
    fun findUpdates_andEvaluateStatus_untranslated10DoesNotUpdateToEnrichedMainWithTranslation14() {
        val desc = fakeDesc("Chrono Trigger", "Chrono Trigger (USA).nds", gameCode = "YQUE")
        val enrichedMain = SgwGameEntry(
            id = 22,
            title = "Chrono Trigger",
            normalizedTitle = "chrono trigger",
            platform = SgwPlatform.NDS,
            version = "1.0",
            gameVersion = "1.0",
            releaseYear = 2008,
            fileSizeBytes = 64_000_000L,
            coverUrl = null,
            downloadUrl = "https://stormgamesworld.ru/dl/104",
            fallbackDownloadUrl = null,
            sourceKind = SgwSourceKind.MAIN_CATALOG,
            hasTranslation = true,
            translatorTeam = "STORM TEAM",
            translationReleaseId = 104,
            isStormTeam = true,
            regions = listOf("US"),
            translationVersion = "1.4",
        )
        val trans14 = fakeEntry(
            id = 22,
            title = "Chrono Trigger",
            version = "1.0",
            kind = SgwSourceKind.TRANSLATION,
            regions = listOf("US"),
            hasTranslation = true,
            translationVersion = "1.4",
            translationReleaseId = 104,
        )

        val originalMain = enrichedMain.copy(
            id = 23,
            hasTranslation = false,
            translatorTeam = null,
            translationReleaseId = null,
            isStormTeam = false,
            translationVersion = null,
        )

        val updates = SgwVersionMatcher.findUpdatesForDescriptors(
            descriptors = listOf(desc),
            mainEntries = listOf(originalMain, enrichedMain),
            translationEntries = listOf(trans14),
        )
        assertTrue(updates.isEmpty())

        val (origStatus, origCand) = SgwVersionMatcher.evaluateEntryStatusForDescriptors(originalMain, listOf(desc), updates)
        assertEquals(SgwEntryInstallStatus.INSTALLED, origStatus)
        assertNull(origCand)

        val (mainStatus, mainCand) = SgwVersionMatcher.evaluateEntryStatusForDescriptors(enrichedMain, listOf(desc), updates)
        assertEquals(SgwEntryInstallStatus.NOT_INSTALLED, mainStatus)
        assertNull(mainCand)

        val (transStatus, transCand) = SgwVersionMatcher.evaluateEntryStatusForDescriptors(trans14, listOf(desc), updates)
        assertEquals(SgwEntryInstallStatus.NOT_INSTALLED, transStatus)
        assertNull(transCand)
    }

    @Test
    fun evaluateEntryStatus_advanceWarsDaysOfRuinOriginalUsOnlyMarksOriginalInstalled() {
        val desc = fakeDesc(
            name = "Advance Wars - Days of Ruin",
            fileName = "Advance Wars - Days of Ruin (USA).nds",
            gameCode = "YW2E",
        )
        val original = SgwGameEntry(
            id = 3554,
            title = "Advance Wars - Days of Ruin",
            normalizedTitle = "advance wars days of ruin",
            platform = SgwPlatform.NDS,
            version = "1.0",
            gameVersion = "1.0",
            releaseYear = 2008,
            fileSizeBytes = 67_108_864L,
            coverUrl = null,
            downloadUrl = "https://stormgamesworld.ru/api/games/3554/download",
            fallbackDownloadUrl = null,
            sourceKind = SgwSourceKind.MAIN_CATALOG,
            hasTranslation = false,
            regions = listOf("US"),
            codeName = "NTR-YW2E-USA",
        )
        val stormTranslated = original.copy(
            id = 1113,
            downloadUrl = "https://stormgamesworld.ru/dl/1685",
            hasTranslation = true,
            translatorTeam = "STORM TEAM",
            translationReleaseId = 1685,
            isStormTeam = true,
            translationVersion = "1.4",
        )

        val updates = SgwVersionMatcher.findUpdatesForDescriptors(
            descriptors = listOf(desc),
            mainEntries = listOf(original, stormTranslated),
            translationEntries = emptyList(),
        )
        assertTrue(updates.isEmpty())

        assertEquals(
            SgwEntryInstallStatus.INSTALLED,
            SgwVersionMatcher.evaluateEntryStatusForDescriptors(original, listOf(desc), updates).first,
        )
        assertEquals(
            SgwEntryInstallStatus.NOT_INSTALLED,
            SgwVersionMatcher.evaluateEntryStatusForDescriptors(stormTranslated, listOf(desc), updates).first,
        )
    }

    @Test
    fun findUpdates_translatedLocalRomOffersUpdateOnTranslatedCardNotOriginal() {
        val desc = fakeDesc(
            name = "Advance Wars - Dual Strike [EU] [MOD - RUS 1.4]",
            fileName = "Advance Wars - Dual Strike (EU) [MOD - M. RUS] (1.4).nds",
            gameCode = "AWRP",
        )
        val original = fakeEntry(
            id = 1114,
            title = "Advance Wars - Dual Strike",
            version = "1.0",
            kind = SgwSourceKind.MAIN_CATALOG,
            regions = listOf("EU"),
        )
        val translated15Main = fakeEntry(
            id = 3537,
            title = "Advance Wars - Dual Strike",
            version = "1.0",
            kind = SgwSourceKind.MAIN_CATALOG,
            regions = listOf("EU"),
            hasTranslation = true,
            translationVersion = "1.5",
            translationReleaseId = 1684,
        )
        val translated15Trans = translated15Main.copy(sourceKind = SgwSourceKind.TRANSLATION)

        val updates = SgwVersionMatcher.findUpdatesForDescriptors(
            descriptors = listOf(desc),
            mainEntries = listOf(original, translated15Main),
            translationEntries = listOf(translated15Trans),
        )
        assertEquals(1, updates.size)
        assertEquals(SgwUpdateReason.TRANSLATION_UPDATE, updates.first().reason)

        assertEquals(
            SgwEntryInstallStatus.NOT_INSTALLED,
            SgwVersionMatcher.evaluateEntryStatusForDescriptors(original, listOf(desc), updates).first,
        )
        assertEquals(
            SgwEntryInstallStatus.UPDATE_AVAILABLE,
            SgwVersionMatcher.evaluateEntryStatusForDescriptors(translated15Main, listOf(desc), updates).first,
        )
        assertEquals(
            SgwEntryInstallStatus.UPDATE_AVAILABLE,
            SgwVersionMatcher.evaluateEntryStatusForDescriptors(translated15Trans, listOf(desc), updates).first,
        )
    }

    @Test
    fun findUpdates_detectsNewerTranslationRelease() {
        val desc = fakeDesc("Chrono Trigger [RUS]", "Chrono Trigger [RUS v1.0].nds")
        val older = fakeEntry(22, "Chrono Trigger", "1.0", SgwSourceKind.TRANSLATION)
        val newer = fakeEntry(22, "Chrono Trigger", "1.3", SgwSourceKind.TRANSLATION)

        val updates = SgwVersionMatcher.findUpdatesForDescriptors(listOf(desc), emptyList(), listOf(older, newer))
        assertEquals(1, updates.size)
        assertEquals(SgwUpdateReason.TRANSLATION_UPDATE, updates.first().reason)
        assertEquals("1.3", updates.first().remoteEntry.version)
    }

    @Test
    fun findUpdates_andEvaluateStatus_detects14To15TranslationUpdate() {
        val installedMeta = SgwInstalledMeta(
            romUri = "content://roms/chrono_14.nds",
            fileName = "Chrono Trigger [US] [RUS 1.4].nds",
            gameId = 22,
            releaseId = 104,
            platform = SgwPlatform.NDS,
            version = "1.0",
            translationVersion = "1.4",
            regions = listOf("US"),
            isTranslated = true,
            md5 = null,
            crc = null,
        )
        val desc = fakeDesc(
            name = "Chrono Trigger [US] (1.0 - NTR-YQUJ-USA - 5951554A) [RUS 1.4]",
            fileName = "Chrono Trigger [US] [RUS 1.4].nds",
            gameCode = "YQUE",
            installedMeta = installedMeta,
        )
        val trans15 = fakeEntry(
            id = 22,
            title = "Chrono Trigger",
            version = "1.0",
            kind = SgwSourceKind.TRANSLATION,
            regions = listOf("US"),
            hasTranslation = true,
            translationVersion = "1.5",
            translationReleaseId = 105,
        )

        val updates = SgwVersionMatcher.findUpdatesForDescriptors(listOf(desc), emptyList(), listOf(trans15))
        assertEquals(1, updates.size)
        assertEquals(SgwUpdateReason.TRANSLATION_UPDATE, updates.first().reason)
        assertEquals("1.4", updates.first().localVersion)
        assertEquals("1.5", SgwVersionMatcher.effectiveVersion(updates.first().remoteEntry))

        val (status, cand) = SgwVersionMatcher.evaluateEntryStatusForDescriptors(trans15, listOf(desc), updates)
        assertEquals(SgwEntryInstallStatus.UPDATE_AVAILABLE, status)
        assertNotNull(cand)
    }

    @Test
    fun findUpdates_andEvaluateStatus_exact14Equals14IsInstalledWithoutUpdate() {
        val desc = fakeDesc(
            name = "Chrono Trigger [US] (1.0 - NTR-YQUJ-USA - 5951554A) [RUS 1.4]",
            fileName = "Chrono Trigger [US] (1.0 - NTR-YQUJ-USA - 5951554A) [RUS 1.4].nds",
            gameCode = "YQUE",
        )
        val trans14 = fakeEntry(
            id = 22,
            title = "Chrono Trigger",
            version = "1.0",
            kind = SgwSourceKind.TRANSLATION,
            regions = listOf("US"),
            hasTranslation = true,
            translationVersion = "1.4",
            translationReleaseId = 104,
        )

        val updates = SgwVersionMatcher.findUpdatesForDescriptors(listOf(desc), emptyList(), listOf(trans14))
        assertTrue(updates.isEmpty())

        val (status, cand) = SgwVersionMatcher.evaluateEntryStatusForDescriptors(trans14, listOf(desc), updates)
        assertEquals(SgwEntryInstallStatus.INSTALLED, status)
        assertNull(cand)
    }

    @Test
    fun evaluateEntryStatus_threeCatalogVersionsVsOneInstalledUs10Rom() {
        val localUs10 = fakeDesc(
            name = "Chrono Trigger",
            fileName = "Chrono Trigger (USA).nds",
            gameCode = "YQUE",
        )
        val eu10 = fakeEntry(
            id = 101,
            title = "Chrono Trigger",
            version = "1.0",
            kind = SgwSourceKind.MAIN_CATALOG,
            regions = listOf("EU"),
            hasTranslation = false,
        )
        val us10 = fakeEntry(
            id = 102,
            title = "Chrono Trigger",
            version = "1.0",
            kind = SgwSourceKind.MAIN_CATALOG,
            regions = listOf("US"),
            hasTranslation = false,
        )
        val usRus14 = fakeEntry(
            id = 103,
            title = "Chrono Trigger",
            version = "1.0",
            kind = SgwSourceKind.TRANSLATION,
            regions = listOf("US"),
            hasTranslation = true,
            translationVersion = "1.4",
            translationReleaseId = 204,
        )

        val descriptors = listOf(localUs10)
        val updates = SgwVersionMatcher.findUpdatesForDescriptors(
            descriptors = descriptors,
            mainEntries = listOf(eu10, us10),
            translationEntries = listOf(usRus14),
        )

        val (euStatus, euCand) = SgwVersionMatcher.evaluateEntryStatusForDescriptors(eu10, descriptors, updates)
        val (usStatus, usCand) = SgwVersionMatcher.evaluateEntryStatusForDescriptors(us10, descriptors, updates)
        val (rusStatus, rusCand) = SgwVersionMatcher.evaluateEntryStatusForDescriptors(usRus14, descriptors, updates)

        assertEquals(SgwEntryInstallStatus.NOT_INSTALLED, euStatus)
        assertNull(euCand)

        assertEquals(SgwEntryInstallStatus.INSTALLED, usStatus)
        assertNull(usCand)

        assertEquals(SgwEntryInstallStatus.NOT_INSTALLED, rusStatus)
        assertNull(rusCand)
    }

    @Test
    fun parseModsTranslationInfo_extractsStormTeamDateAndParenVersion() {
        val json = """[{"name":"[MOD - RUS]","description":"Перевод: STORM TEAM - 27.11.2026 (1.3)"}]"""
        val parsed = SgwApiClient.parseModsTranslationInfo(json)
        assertEquals("STORM TEAM", parsed.translator)
        assertEquals("1.3", parsed.version)
        assertEquals("Перевод: STORM TEAM - 27.11.2026 (1.3)", parsed.rawInfo)
    }

    @Test
    fun parseModsTranslationInfo_stripsVoiceoverPrefixOzvuchka() {
        val json = """[{"name":"[MOD - RUS]","description":"Озвучка: STORM TEAM - 28.11.2026 (1.5)"}]"""
        val parsed = SgwApiClient.parseModsTranslationInfo(json)
        assertEquals("STORM TEAM", parsed.translator)
        assertEquals("1.5", parsed.version)
        assertEquals("Озвучка: STORM TEAM - 28.11.2026 (1.5)", parsed.rawInfo)
    }

    @Test
    fun parseModsTranslationInfo_extractsHyphenatedTranslatorAndStripsVPrefix() {
        val json = """[{"name":"RUS","description":"перевод: Chief-Net - v1.2"}]"""
        val parsed = SgwApiClient.parseModsTranslationInfo(json)
        assertEquals("Chief-Net", parsed.translator)
        assertEquals("1.2", parsed.version)
    }

    @Test
    fun parseModsTranslationInfo_handlesParenWithoutDashAndPlainTranslator() {
        val parenParsed = SgwApiClient.parseModsTranslationInfo(
            """[{"name":"[MOD]","description":"COREline (v1.0)"}]"""
        )
        assertEquals("COREline", parenParsed.translator)
        assertEquals("1.0", parenParsed.version)

        val plainParsed = SgwApiClient.parseModsTranslationInfo(
            """[{"name":"Перевод","description":"Перевод: RGR Studio"}]"""
        )
        assertEquals("RGR Studio", plainParsed.translator)
        assertNull(plainParsed.version)
    }

    @Test
    fun parseModsTranslationInfo_ignoresGameplayModAndHandlesLegacyStubGracefully() {
        val emptyParsed = SgwApiClient.parseModsTranslationInfo(
            """[{"name":"D-Pad Controls","description":""}]"""
        )
        assertNull(emptyParsed.translator)
        assertNull(emptyParsed.version)
        assertNull(emptyParsed.rawInfo)

        val stubParsed = SgwApiClient.parseModsTranslationInfo(
            """[{"name":"D-Pad Controls","description":""},{"type":"M.","lang":"RUS"}]"""
        )
        assertNull(stubParsed.translator)
        assertNull(stubParsed.version)
        assertEquals("M. RUS", stubParsed.rawInfo)

        val nullArrayParsed = SgwApiClient.parseModsTranslationInfo(null as JSONArray?)
        assertNull(nullArrayParsed.translator)
        assertNull(nullArrayParsed.version)
        assertNull(nullArrayParsed.rawInfo)
    }

    @Test
    fun extractCodeNameAndSerialId_parsesFinalTitleFallback() {
        val (code, serial) = SgwApiClient.extractCodeNameAndSerialId(
            "Chrono Trigger [US] (1.0 - NTR-YQUJ-USA - 5951554A)"
        )
        assertEquals("NTR-YQUJ-USA", code)
        assertEquals("5951554A", serial)
    }

    @Test
    fun findUpdates_deduplicatesTwoLocalCopiesMatchingSameRemoteAlphaBounceEntry() {
        val dsCopy = fakeDesc(
            name = "AlphaBounce",
            fileName = "Nintendo DS/AlphaBounce (USA) (v1.2).dsi",
            platform = SgwPlatform.DSI,
        ).copy(
            id = "ds_copy",
            uriString = "file:///GAMES/HANDHELDS/Nintendo%20DS/AlphaBounce.dsi",
        )
        val dsiCopy = fakeDesc(
            name = "AlphaBounce",
            fileName = "Nintendo DSi/AlphaBounce (USA) (v1.2).dsi",
            platform = SgwPlatform.DSI,
        ).copy(
            id = "dsi_copy",
            uriString = "file:///GAMES/HANDHELDS/Nintendo%20DSi/AlphaBounce.dsi",
        )
        val remoteAlphaBounce = fakeEntry(
            id = 5120,
            title = "AlphaBounce",
            version = "1.3",
            kind = SgwSourceKind.MAIN_CATALOG,
            platform = SgwPlatform.DSI,
            regions = listOf("US"),
        )

        val updates = SgwVersionMatcher.findUpdatesForDescriptors(
            descriptors = listOf(dsCopy, dsiCopy),
            mainEntries = listOf(remoteAlphaBounce),
            translationEntries = emptyList(),
        )
        assertEquals(1, updates.size)
        assertEquals(5120, updates.first().remoteEntry.id)
        assertEquals(SgwUpdateReason.NEWER_VERSION, updates.first().reason)
        assertEquals(
            SgwEntryInstallStatus.UPDATE_AVAILABLE,
            SgwVersionMatcher.evaluateEntryStatusForDescriptors(remoteAlphaBounce, listOf(dsCopy, dsiCopy), updates).first,
        )
    }

    @Test
    fun findUpdates_suppressesUpdateWhenOneLocalCopyIsAlreadyUpToDate() {
        val outdatedCopy = fakeDesc(
            name = "AlphaBounce",
            fileName = "Nintendo DS/AlphaBounce (USA) (v1.2).dsi",
            platform = SgwPlatform.DSI,
        ).copy(
            id = "ds_old",
            uriString = "file:///GAMES/HANDHELDS/Nintendo%20DS/AlphaBounce_v1.2.dsi",
        )
        val currentCopy = fakeDesc(
            name = "AlphaBounce",
            fileName = "Nintendo DSi/AlphaBounce (USA) (v1.3).dsi",
            platform = SgwPlatform.DSI,
        ).copy(
            id = "dsi_new",
            uriString = "file:///GAMES/HANDHELDS/Nintendo%20DSi/AlphaBounce_v1.3.dsi",
        )
        val remoteAlphaBounce = fakeEntry(
            id = 5120,
            title = "AlphaBounce",
            version = "1.3",
            kind = SgwSourceKind.MAIN_CATALOG,
            platform = SgwPlatform.DSI,
            regions = listOf("US"),
        )

        val updates = SgwVersionMatcher.findUpdatesForDescriptors(
            descriptors = listOf(outdatedCopy, currentCopy),
            mainEntries = listOf(remoteAlphaBounce),
            translationEntries = emptyList(),
        )
        assertTrue(updates.isEmpty())
        assertEquals(
            SgwEntryInstallStatus.INSTALLED,
            SgwVersionMatcher.evaluateEntryStatusForDescriptors(remoteAlphaBounce, listOf(outdatedCopy, currentCopy), updates).first,
        )
    }

    @Test
    fun evaluateEntryStatus_transitionsToNotInstalledWhenLocalDescriptorRemoved() {
        val localCopy = fakeDesc(
            name = "AlphaBounce",
            fileName = "AlphaBounce (USA) (v1.3).dsi",
            platform = SgwPlatform.DSI,
        )
        val remoteAlphaBounce = fakeEntry(
            id = 5120,
            title = "AlphaBounce",
            version = "1.3",
            kind = SgwSourceKind.MAIN_CATALOG,
            platform = SgwPlatform.DSI,
            regions = listOf("US"),
        )

        val initialUpdates = SgwVersionMatcher.findUpdatesForDescriptors(
            descriptors = listOf(localCopy),
            mainEntries = listOf(remoteAlphaBounce),
            translationEntries = emptyList(),
        )
        assertTrue(initialUpdates.isEmpty())
        assertEquals(
            SgwEntryInstallStatus.INSTALLED,
            SgwVersionMatcher.evaluateEntryStatusForDescriptors(remoteAlphaBounce, listOf(localCopy), initialUpdates).first,
        )

        val afterDeleteDescriptors = emptyList<SgwVersionMatcher.LocalRomDescriptor>()
        val afterDeleteUpdates = SgwVersionMatcher.findUpdatesForDescriptors(
            descriptors = afterDeleteDescriptors,
            mainEntries = listOf(remoteAlphaBounce),
            translationEntries = emptyList(),
        )
        assertTrue(afterDeleteUpdates.isEmpty())
        assertEquals(
            SgwEntryInstallStatus.NOT_INSTALLED,
            SgwVersionMatcher.evaluateEntryStatusForDescriptors(remoteAlphaBounce, afterDeleteDescriptors, afterDeleteUpdates).first,
        )
    }
}
