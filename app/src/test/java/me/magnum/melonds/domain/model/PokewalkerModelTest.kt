package me.magnum.melonds.domain.model

import me.magnum.melonds.ui.common.views.ButtonColorStyle
import me.magnum.melonds.ui.emulator.skin.ConsoleSkinTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PokewalkerModelTest {

    @Test
    fun romDetector_recognizesOfficialPokewalkerAndIrCarts() {
        assertTrue(PokewalkerRomDetector.isPokewalkerRom("IPKE"))
        assertTrue(PokewalkerRomDetector.isPokewalkerRom("NTR-IPKE-USA"))
        assertTrue(PokewalkerRomDetector.isPokewalkerRom("NTR-IPGE-USA"))
        assertTrue(PokewalkerRomDetector.isPokewalkerRom("ipgj"))
        assertTrue(PokewalkerRomDetector.isPokewalkerRom("IPKP"))
        assertTrue(PokewalkerRomDetector.isPokewalkerRom(null, "Pokemon HeartGold Version (USA)", null))
        assertTrue(PokewalkerRomDetector.isPokewalkerRom(null, "Pokémon HeartGold", null))
        assertTrue(PokewalkerRomDetector.isPokewalkerRom("", null, "Pokemon_SoulSilver_RUS.nds"))
        assertTrue(PokewalkerRomDetector.isPokewalkerRom(null, "Nintendo Pokewalker Utility", null))
        assertTrue(PokewalkerRomDetector.isPokewalkerRom(null, "Nintendo Pokéwalker", null))
        assertFalse(PokewalkerRomDetector.isPokewalkerRom("AWRP", "Advance Wars - Dual Strike", "Advance_Wars.nds"))
        assertFalse(PokewalkerRomDetector.isPokewalkerRom("IRAO"))
        assertTrue(PokewalkerRomDetector.isIrCartridgeRom("IRAO"))
        assertFalse(PokewalkerRomDetector.isPokewalkerRom("AWRP"))
        assertFalse(PokewalkerRomDetector.isPokewalkerRom(null))
        assertTrue(RomFilter.entries.contains(RomFilter.POKEWALKER))
    }

    @Test
    fun snapshot_parsesNativeArraySafely() {
        val raw = intArrayOf(1, 3, 2400, 120, 1, 2, 4, 3, 1, 5, 155, 19, 0xFA)
        val snap = PokewalkerSnapshot.fromNativeArray(raw)
        assertTrue(snap.enabled)
        assertEquals(PokewalkerIrLinkState.CONNECTED, snap.irLinkState)
        assertEquals(2400, snap.steps)
        assertEquals(120, snap.watts)
        assertEquals(PokewalkerScreenMode.POKERADAR, snap.screenMode)
        assertEquals(2, snap.menuIndex)
        assertEquals(4, snap.caughtCount)
        assertEquals(3, snap.itemsFound)
        assertTrue(snap.strollActive)
        assertEquals(5, snap.routeId)
        assertEquals(155, snap.speciesId)
        assertEquals(19, snap.packetCount)
        assertEquals(0xFA, snap.lastIrCmd)

        val empty = PokewalkerSnapshot.fromNativeArray(intArrayOf(1, 2))
        assertEquals(0, empty.steps)
        assertEquals(PokewalkerScreenMode.HOME, empty.screenMode)
    }

    @Test
    fun skinAndButtonMappings_resolveOfficialPokewalkerEditions() {
        assertEquals(ConsoleSkinTheme.POKEWALKER_CLASSIC, ConsoleSkinTheme.fromKey("pokewalker_classic"))
        assertEquals(ConsoleSkinTheme.POKEWALKER_HEARTGOLD, ConsoleSkinTheme.fromKey("pokewalker_heartgold"))
        assertEquals(ConsoleSkinTheme.POKEWALKER_SOULSILVER, ConsoleSkinTheme.fromKey("pokewalker_soulsilver"))

        assertEquals(PokewalkerSkinVariant.CLASSIC, PokewalkerSkinVariant.fromKey(null))
        assertEquals(PokewalkerSkinVariant.HEARTGOLD, PokewalkerSkinVariant.fromKey("pokewalker_heartgold"))
        assertEquals(PokewalkerSkinVariant.SOULSILVER, PokewalkerSkinVariant.fromKey("pokewalker_soulsilver"))

        assertTrue(ButtonColorStyle.entries.contains(ButtonColorStyle.POKEWALKER_CLASSIC))
        assertTrue(ButtonColorStyle.entries.contains(ButtonColorStyle.POKEWALKER_JOHTO))
    }
}
