package me.magnum.melonds.sgw

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SgwCatalogDeduplicationAndParsingTest {

    private fun entry(
        id: Int,
        title: String,
        platform: SgwPlatform = SgwPlatform.NDS,
        regions: List<String> = listOf("US"),
        version: String = "1.0",
        hasTranslation: Boolean = false,
        translatorTeam: String? = null,
        translationVersion: String? = null,
        translationReleaseId: Int? = null,
        codeName: String? = null,
    ): SgwGameEntry {
        return SgwGameEntry(
            id = id,
            title = title,
            normalizedTitle = SgwVersionMatcher.normalizeTitle(title),
            platform = platform,
            version = version,
            gameVersion = version,
            releaseYear = 2008,
            fileSizeBytes = 67_108_864L,
            coverUrl = null,
            downloadUrl = "https://stormgamesworld.ru/api/games/$id/download",
            fallbackDownloadUrl = null,
            sourceKind = SgwSourceKind.MAIN_CATALOG,
            hasTranslation = hasTranslation,
            translatorTeam = translatorTeam,
            translationReleaseId = translationReleaseId,
            isStormTeam = translatorTeam?.contains("STORM", ignoreCase = true) == true,
            regions = regions,
            codeName = codeName,
            translationVersion = translationVersion,
        )
    }

    @Test
    fun deduplicateCatalogEntries_collapsesLegacyStubsAndPunctuationDuplicatesPreservingVariants() {
        val raw = listOf(
            // Advance Wars - Dark Conflict (EU): STORM TEAM 1.4 + legacy stub + original
            entry(
                id = 3550,
                title = "Advance Wars - Dark Conflict",
                regions = listOf("EU"),
                hasTranslation = true,
                translatorTeam = "STORM TEAM",
                translationVersion = "1.4",
                translationReleaseId = 1686,
                codeName = "NTR-YW2P-EUR",
            ),
            entry(
                id = 3551,
                title = "Advance Wars - Dark Conflict",
                regions = listOf("EU"),
                hasTranslation = true,
                translatorTeam = null,
                translationVersion = null,
                translationReleaseId = null,
                codeName = "NTR-YW2P-EUR",
            ),
            entry(
                id = 3553,
                title = "Advance Wars - Dark Conflict",
                regions = listOf("EU"),
                hasTranslation = false,
                codeName = "NTR-YW2P-EUR",
            ),
            // Batman: '-' vs ':' punctuation duplicate (US) + separate EU entry
            entry(
                id = 3455,
                title = "Batman - The Brave and the Bold - The Videogame",
                regions = listOf("US"),
                hasTranslation = true,
                codeName = "NTR-B3BE-USA",
            ),
            entry(
                id = 1115,
                title = "Batman: The Brave and the Bold - The Videogame",
                regions = listOf("US"),
                hasTranslation = false,
                codeName = "NTR-B3BE-USA",
            ),
            entry(
                id = 3456,
                title = "Batman: The Brave and the Bold - The Videogame",
                regions = listOf("US"),
                hasTranslation = true,
                translatorTeam = "STORM TEAM",
                translationVersion = "1.4",
                translationReleaseId = 1559,
                codeName = "NTR-B3BE-USA",
            ),
            entry(
                id = 3457,
                title = "Batman: The Brave and the Bold - The Videogame",
                regions = listOf("EU"),
                hasTranslation = false,
                codeName = "NTR-B3BP-EUR",
            ),
            // Exact untranslated duplicate (Dr. Mario Express DSi)
            entry(id = 1202, title = "Dr. Mario Express", platform = SgwPlatform.DSI, regions = listOf("US"), version = "1.1"),
            entry(id = 1207, title = "Dr. Mario Express", platform = SgwPlatform.DSI, regions = listOf("US"), version = "1.1"),
            entry(id = 1900, title = "Dr. Mario Express", platform = SgwPlatform.DSI, regions = listOf("US"), version = "1.1"),
            // Sole legacy translation stub (Ragnarok DS) must survive with default 1.0 version
            entry(id = 1142, title = "Ragnarok DS", regions = listOf("US"), hasTranslation = false, codeName = null),
            entry(id = 3609, title = "Ragnarok DS", regions = listOf("US"), hasTranslation = true, codeName = "NTR-YRBE-USA"),
        )

        val deduped = SgwCatalogRepository.deduplicateCatalogEntries(raw)

        val darkConflict = deduped.filter { it.normalizedTitle == "advance wars dark conflict" }
        assertEquals(2, darkConflict.size)
        assertTrue(darkConflict.any { !it.hasTranslation && it.id == 3553 })
        assertTrue(darkConflict.any { it.hasTranslation && it.translationVersion == "1.4" && it.translatorTeam == "STORM TEAM" })

        val batmanUs = deduped.filter { it.normalizedTitle == "batman the brave and the bold the videogame" && it.regions == listOf("US") }
        assertEquals(2, batmanUs.size)
        assertTrue(batmanUs.any { !it.hasTranslation && it.id == 1115 })
        assertTrue(batmanUs.any { it.hasTranslation && it.id == 3456 && it.translatorTeam == "STORM TEAM" })

        val batmanEu = deduped.filter { it.normalizedTitle == "batman the brave and the bold the videogame" && it.regions == listOf("EU") }
        assertEquals(1, batmanEu.size)

        val drMario = deduped.filter { it.normalizedTitle == "dr mario express" }
        assertEquals(1, drMario.size)
        assertEquals(3, listOf(drMario[0].downloadUrl).plus(drMario[0].fallbackDownloadUrls).distinct().size)

        val ragnarok = deduped.filter { it.normalizedTitle == "ragnarok ds" }
        assertEquals(2, ragnarok.size)
        val ragnarokTrans = ragnarok.first { it.hasTranslation }
        assertEquals("1.0", ragnarokTrans.translationVersion)
    }

    @Test
    fun parseModsAndResolveTranslation_aliensInfestationDefaultsTranslationVersionTo10() {
        val aliensMod = SgwApiClient.parseModsTranslationInfo(
            """[{"id": "0.9886", "name": "RUS - MOD", "description": "TagTeam, Legacy"}]""",
        )
        val resolvedAliens = SgwApiClient.resolveParsedTranslation(
            apiTranslator = null,
            apiTranslationVersion = null,
            explicitHasTranslation = false,
            modTranslation = aliensMod,
            sourceKind = SgwSourceKind.MAIN_CATALOG,
        )
        assertTrue(resolvedAliens.hasTranslation)
        assertEquals("TagTeam, Legacy", resolvedAliens.translator)
        assertEquals("1.0", resolvedAliens.translationVersion)

        val legacyStubMod = SgwApiClient.parseModsTranslationInfo(
            """[{"type": "M.", "lang": "RUS"}]""",
        )
        val resolvedStub = SgwApiClient.resolveParsedTranslation(
            apiTranslator = null,
            apiTranslationVersion = null,
            explicitHasTranslation = false,
            modTranslation = legacyStubMod,
            sourceKind = SgwSourceKind.MAIN_CATALOG,
        )
        assertTrue(resolvedStub.hasTranslation)
        assertNull(resolvedStub.translator)
        assertNull(resolvedStub.translationVersion)
    }

    @Test
    fun parallelRangeDownloader_splitsRangesAndParsesContentRangeSafely() {
        assertEquals(67_108_864L, ParallelRangeDownloader.parseTotalBytesFromContentRange("bytes 0-0/67108864"))
        assertNull(ParallelRangeDownloader.parseTotalBytesFromContentRange("bytes 0-0/*"))

        val total = 67_108_867L
        val ranges = ParallelRangeDownloader.computeChunkRanges(total, maxChunks = 4)
        assertEquals(4, ranges.size)
        assertEquals(0L, ranges.first().start)
        assertEquals(total - 1L, ranges.last().end)
        for (i in 1 until ranges.size) {
            assertEquals(ranges[i - 1].end + 1L, ranges[i].start)
        }
        assertEquals(total, ranges.sumOf { it.length })
    }

    @Test
    fun classifyPlatformAndParseHumanSize_resolvesAllSupportedPlatformsAndSizes() {
        val ds = SgwApiClient.classifyPlatform(
            sourcePlatform = SgwPlatform.NDS,
            editions = emptyList(),
            finalTitle = "Chrono Trigger [US] [ENG] (1.0 - NTR-YQUE-USA) (1G)",
            title = "Chrono Trigger",
            fileName = null,
            codeName = "NTR-YQUE-USA",
            adminComment = null,
        )
        assertEquals(SgwPlatform.NDS, ds.platform)
        assertEquals("Nintendo DS", ds.platform.label)
        assertEquals(64L * 1024L * 1024L, SgwApiClient.parseHumanSizeBytes("64,00 МБ"))

        val dsiEnhanced = SgwApiClient.classifyPlatform(
            sourcePlatform = SgwPlatform.NDS,
            editions = listOf("DSi Enchanced"),
            finalTitle = "Prince of Persia - The Forgotten Sands [DSi Enchanced] [US] [ENG] (1.0) (1G)",
            title = "Prince of Persia: The Forgotten Sands",
            fileName = null,
            codeName = null,
            adminComment = null,
        )
        assertEquals(SgwPlatform.DSI_ENHANCED, dsiEnhanced.platform)
        assertEquals("Nintendo DSi Enhanced", dsiEnhanced.platform.label)
        assertTrue(dsiEnhanced.isDsiEnhanced)
        assertEquals(32L * 1024L * 1024L, SgwApiClient.parseHumanSizeBytes("32,00 МБ"))

        val heartGold = SgwApiClient.classifyPlatform(
            sourcePlatform = SgwPlatform.NDS,
            editions = emptyList(),
            finalTitle = "Pokemon HeartGold Version [US] [ENG] (1.0 - NTR-IPKE-USA) (1G)",
            title = "Pokemon HeartGold Version",
            fileName = null,
            codeName = "NTR-IPKE-USA",
            adminComment = null,
        )
        assertEquals(SgwPlatform.NDS, heartGold.platform)
        assertTrue(heartGold.isPokewalker)
        assertEquals(128L * 1024L * 1024L, SgwApiClient.parseHumanSizeBytes("128,00 МБ"))

        val dsiWare = SgwApiClient.classifyPlatform(
            sourcePlatform = SgwPlatform.DSI,
            editions = emptyList(),
            finalTitle = "18th Gate [US] [ENG] (1.0) (1G)",
            title = "18th Gate",
            fileName = null,
            codeName = null,
            adminComment = null,
        )
        assertEquals(SgwPlatform.DSIWARE, dsiWare.platform)
        assertEquals("Nintendo DSiWare", dsiWare.platform.label)
        assertTrue(dsiWare.isDsiWare)
        assertTrue(SgwApiClient.parseHumanSizeBytes("9,45 МБ") > 9_000_000L)

        val dsiExclusive = SgwApiClient.classifyPlatform(
            sourcePlatform = SgwPlatform.DSI,
            editions = emptyList(),
            finalTitle = "System Flaw [US] [ENG] (1.0) (1G)",
            title = "System Flaw",
            fileName = null,
            codeName = null,
            adminComment = null,
        )
        assertEquals(SgwPlatform.DSI, dsiExclusive.platform)
        assertEquals("Nintendo DSi", dsiExclusive.platform.label)

        val pokewalker = SgwApiClient.classifyPlatform(
            sourcePlatform = SgwPlatform.POKEWALKER,
            editions = emptyList(),
            finalTitle = "Nintendo Pokewalker Utility [WW] [ENG] (1.0)",
            title = "Nintendo Pokewalker Utility",
            fileName = null,
            codeName = null,
            adminComment = null,
        )
        assertEquals(SgwPlatform.POKEWALKER, pokewalker.platform)
        assertEquals("Nintendo Pokewalker", pokewalker.platform.label)
        assertTrue(pokewalker.isPokewalker)
    }

    @Test
    fun platformFromPlatformIdOrName_resolvesAllOfficialNamesAndTypos() {
        assertEquals(SgwPlatform.NDS, SgwPlatform.fromPlatformIdOrName(184, "Nintendo DS"))
        assertEquals(SgwPlatform.DSI, SgwPlatform.fromPlatformIdOrName(185, "Nintendo DSi"))
        assertEquals(SgwPlatform.DSI_ENHANCED, SgwPlatform.fromPlatformIdOrName(0, "Nintendo DSi Enhanced"))
        assertEquals(SgwPlatform.DSI_ENHANCED, SgwPlatform.fromPlatformIdOrName(0, "DSi Enchanced"))
        assertEquals(SgwPlatform.DSIWARE, SgwPlatform.fromPlatformIdOrName(0, "Nintendo DSiWare"))
        assertEquals(SgwPlatform.POKEWALKER, SgwPlatform.fromPlatformIdOrName(815, "Nintendo Pokewalker"))
        assertEquals(SgwPlatform.POKEWALKER, SgwPlatform.fromPlatformIdOrName(0, "Nintendo Pokéwalker"))
    }
}
