package me.magnum.melonds.domain.model.rom

import me.magnum.melonds.domain.model.RomModFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RomModTagExtractorTest {

    @Test
    fun `extracts standard and reversed MOD tags with version stripping and M spacing`() {
        assertEquals(
            listOf("MOD - M. RUS"),
            RomModTagExtractor.extractModTags("Chrono Trigger (2008) [JP] [MOD - M. RUS] (1.0).nds"),
        )
        assertEquals(
            listOf("MOD - RUS"),
            RomModTagExtractor.extractModTags("Advance Wars - Dual Strike [EU] [MOD - RUS 1.4].nds"),
        )
        assertEquals(
            listOf("MOD - M. RUS"),
            RomModTagExtractor.extractModTags("Chrono Trigger [MOD - M. RUS v1.4].nds"),
        )
        assertEquals(
            listOf("MOD - RUS"),
            RomModTagExtractor.extractModTags("Aliens Infestation [US] [RUS - MOD].nds"),
        )
        assertEquals(
            listOf("MOD - M. RUS"),
            RomModTagExtractor.extractModTags("Phoenix Wright [M. RUS - MOD].nds"),
        )
        assertEquals(
            listOf("MOD - M. RUS"),
            RomModTagExtractor.extractModTags("Contra - Dual Spirits [MOD-M.RUS].nds"),
        )
        assertEquals(
            listOf("MOD - RUS"),
            RomModTagExtractor.extractModTags("Mario Kart DS [MOD \u2014 RUS].nds"),
        )
    }

    @Test
    fun `preserves non-version tokens and mixed-case labels in other MOD tags`() {
        assertEquals(
            listOf("MOD - D-Pad Controls"),
            RomModTagExtractor.extractModTags("The Legend of Zelda - Phantom Hourglass (USA) [MOD - D-Pad Controls].nds"),
        )
        assertEquals(
            listOf("MOD - 60FPS"),
            RomModTagExtractor.extractModTags("Super Mario 64 DS (USA) [MOD - 60FPS].nds"),
        )
        assertEquals(
            listOf("MOD - Widescreen 16:9"),
            RomModTagExtractor.extractModTags("Metroid Prime Hunters (USA) [MOD - Widescreen 16:9].nds"),
        )
        assertEquals(
            listOf("MOD - UNDUB"),
            RomModTagExtractor.extractModTags("Castlevania (USA) (MOD - UNDUB).nds"),
        )
        assertEquals(
            listOf("MOD"),
            RomModTagExtractor.extractModTags("Pokemon Platinum [MOD].nds"),
        )
    }

    @Test
    fun `extracts multiple distinct tags and deduplicates case-insensitively`() {
        val tags = RomModTagExtractor.extractModTags(
            "Pokemon (USA) [MOD - M. RUS] [MOD - 60FPS].nds",
            "Pokemon [MOD - m. rus]",
        )
        assertEquals(listOf("MOD - M. RUS", "MOD - 60FPS"), tags)
    }

    @Test
    fun `never produces false positives on normal titles or Modern words`() {
        assertTrue(RomModTagExtractor.extractModTags("Advance Wars [US] [ENG] (1.0) (1G).nds").isEmpty())
        assertTrue(RomModTagExtractor.extractModTags("Call of Duty - Modern Warfare (USA).nds").isEmpty())
        assertTrue(RomModTagExtractor.extractModTags("Racing Game (Modern Mode) (USA).nds").isEmpty())
        assertTrue(RomModTagExtractor.extractModTags("ModNation Racers (USA) (1.0).nds").isEmpty())
    }

    @Test
    fun `detects Russian MOD tags accurately`() {
        assertTrue(RomModTagExtractor.isRussianModTag("MOD - M. RUS"))
        assertTrue(RomModTagExtractor.isRussianModTag("MOD - RUS"))
        assertTrue(RomModTagExtractor.isRussianModTag("MOD - RU TEXT"))
        assertFalse(RomModTagExtractor.isRussianModTag("MOD - 60FPS"))
        assertFalse(RomModTagExtractor.isRussianModTag("MOD - D-Pad Controls"))
        assertFalse(RomModTagExtractor.isRussianModTag("MOD"))
    }

    @Test
    fun `sorts MOD filter options prioritizing M RUS then RUS then other RUS then other MODs`() {
        val sorted = RomModTagExtractor.sortModFilterOptions(
            mapOf(
                "MOD - 60FPS" to 10,
                "MOD - UNDUB" to 2,
                "MOD - RUS" to 3,
                "MOD - M. RUS" to 1,
                "MOD - RU VOICE" to 4,
            ),
        )
        assertEquals(
            listOf(
                "MOD - M. RUS",
                "MOD - RUS",
                "MOD - RU VOICE",
                "MOD - 60FPS",
                "MOD - UNDUB",
            ),
            sorted.map { it.tag },
        )
    }

    @Test
    fun `matches NONE ANY_MOD and SPECIFIC filters case-insensitively`() {
        val modTags = listOf("MOD - M. RUS", "MOD - 60FPS")
        val emptyTags = emptyList<String>()

        assertTrue(RomModTagExtractor.matchesModFilter(modTags, RomModFilter.NONE))
        assertTrue(RomModTagExtractor.matchesModFilter(emptyTags, RomModFilter.NONE))

        assertTrue(RomModTagExtractor.matchesModFilter(modTags, RomModFilter.ANY_MOD))
        assertFalse(RomModTagExtractor.matchesModFilter(emptyTags, RomModFilter.ANY_MOD))

        assertTrue(RomModTagExtractor.matchesModFilter(modTags, RomModFilter.SPECIFIC("MOD - m. rus")))
        assertFalse(RomModTagExtractor.matchesModFilter(modTags, RomModFilter.SPECIFIC("MOD - RUS")))
        assertFalse(RomModTagExtractor.matchesModFilter(emptyTags, RomModFilter.SPECIFIC("MOD - M. RUS")))
    }

    @Test
    fun `primaryModTag prefers Russian MOD when multiple MOD tags exist`() {
        val tags = RomModTagExtractor.extractModTags("Game [MOD - 60FPS] [MOD - RUS].nds")
        assertEquals(listOf("MOD - 60FPS", "MOD - RUS"), tags)
        val primary = tags.firstOrNull { RomModTagExtractor.isRussianModTag(it) } ?: tags.firstOrNull()
        assertEquals("MOD - RUS", primary)
        assertNull(RomModTagExtractor.extractModTags("Clean Game (USA).nds").firstOrNull())
    }
}
