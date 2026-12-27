package me.magnum.melonds.ui.emulator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StormWalkthroughRepositoryTest {
    @Test
    fun cleanRomTitleStripsExtensionsAndRegionTags() {
        assertEquals("Battletoads", StormWalkthroughRepository.cleanRomTitle("Battletoads (USA) [!].nes"))
        assertEquals("Super Mario Bros 3", StormWalkthroughRepository.cleanRomTitle("Super_Mario_Bros_3_(Europe)_[T+Rus].zip"))
        assertEquals("Contra", StormWalkthroughRepository.cleanRomTitle("Contra (J) (Rev 1).fds"))
    }

    @Test
    fun parseWalkthroughJsonExtractsAllSectionsAndEnrichesModsAndMaps() {
        val wt = """
            {
              "success": true,
              "sourceLabel": "StrategyWiki RU",
              "summary": "Classic beat-em-up.",
              "tips": ["Watch the turbo tunnel"],
              "chapters": [
                {"id": "c1", "stage": "1", "title": "Ragnarok Canyon", "content": "Run right", "bossTip": "Throw rocks", "wikiPage": "Stage_1", "loaded": true},
                {"id": "c2", "stage": "2", "title": "Wookie Hole", "content": "", "wikiPage": "Stage_2", "loaded": false}
              ],
              "bosses": [{"name": "Big Blag", "stage": "8", "weakness": "Jump kick", "tactics": "Stay mobile"}],
              "secrets": [{"id": "s1", "title": "Warp 1", "location": "Stage 1", "condition": "Hit 2nd enemy", "reward": "Skip to Stage 3", "difficulty": "Easy"}],
              "codes": [{"title": "Extra Lives", "code": "GXIUIA", "effect": "Start with 5 lives", "type": "Game Genie"}],
              "manuals": [{"title": "NES Manual", "url": "https://stormgamesworld.ru/m/1", "language": "en"}]
            }
        """.trimIndent()
        val games = """
            {
              "data": [{
                "title": "Battletoads",
                "retroachievementsUrl": "https://retroachievements.org/game/123",
                "mods": [{"title": "RUS Translation", "author": "STORM TEAM", "description": "Full Russian", "url": "https://stormgamesworld.ru/mod/1"}],
                "manuals": [{"title": "NES Manual", "url": "https://stormgamesworld.ru/m/1", "language": "en"}]
              }]
            }
        """.trimIndent()
        val ai = """
            {"maps": [{"stage": "1", "title": "Canyon", "desc": "Start at ledge"}]}
        """.trimIndent()

        val parsed = StormWalkthroughRepository.parseWalkthroughJson(wt, games, ai, "Battletoads (USA).nes")
        assertTrue(parsed.success)
        assertEquals("Battletoads", parsed.cleanTitle)
        assertEquals(2, parsed.chapters.size)
        assertTrue(parsed.chapters[0].loaded)
        assertFalse(parsed.chapters[1].loaded)
        assertEquals(1, parsed.bosses.size)
        assertEquals(1, parsed.secrets.size)
        assertEquals(1, parsed.codes.size)
        assertEquals(1, parsed.mods.size)
        assertEquals(1, parsed.manuals.size) // deduplicated
        assertEquals(1, parsed.maps.size)
        assertEquals("https://retroachievements.org/game/123", parsed.retroachievementsUrl)
    }

    @Test
    fun mergeChapterUpdatesLoadedFlagAndContent() {
        val base = """{"chapters":[{"id":"c2","wikiPage":"Stage_2","content":"","loaded":false}]}"""
        val merged = StormWalkthroughRepository.mergeChapterIntoJson(base, "Stage_2", "Rappel down carefully")
        val parsed = StormWalkthroughRepository.parseWalkthroughJson(merged)
        assertTrue(parsed.chapters.first().loaded)
        assertEquals("Rappel down carefully", parsed.chapters.first().content)
    }

    @Test
    fun parseMalformedJsonReturnsFailureWithoutCrash() {
        val parsed = StormWalkthroughRepository.parseWalkthroughJson("{not-json", fallbackTitle = "Test (USA).nes")
        assertFalse(parsed.success)
        assertEquals("Test", parsed.cleanTitle)
    }
}
