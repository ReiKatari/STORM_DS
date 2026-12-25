package me.magnum.melonds

import me.magnum.melonds.sgw.SgwVersionMatcher
import me.magnum.melonds.ui.common.sgwRegionIconName
import me.magnum.melonds.ui.common.sgwSourceTeamIconName
import me.magnum.melonds.ui.emulator.input.SpeedHotkeyGestureController
import me.magnum.melonds.ui.emulator.input.SpeedHotkeyMutualExclusionCoordinator
import me.magnum.melonds.ui.settings.dialogs.StormShaderGalleryItem
import me.magnum.melonds.ui.settings.dialogs.deduplicateGalleryItems
import me.magnum.melonds.ui.settings.dialogs.findInitialSelectedItem
import me.magnum.melonds.ui.settings.dialogs.normalizeShaderPath
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Rules25to27Test {

    private fun repoRoot(): File {
        val start = File(".").absoluteFile
        return generateSequence(start) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile }
            ?: start
    }

    // ---- Rule 25: SGW Region & Source/Team Icons ----

    @Test
    fun rule25_all11IconsExistAndMapCorrectly() {
        val root = repoRoot()
        val expectedIcons = listOf(
            "ic_reg_all.png",
            "ic_reg_usa.png",
            "ic_reg_eur.png",
            "ic_reg_jpn.png",
            "ic_reg_ww.png",
            "ic_reg_bra.png",
            "ic_reg_kor.png",
            "ic_src_all.png",
            "ic_src_storm_team.png",
            "ic_src_installed.png",
            "ic_src_other_team.png",
            "ic_cat_translations.png",
        )
        val androidDir = File(root, "app/src/main/res/drawable-nodpi")
        for (icon in expectedIcons) {
            assertTrue("Missing Android icon $icon", File(androidDir, icon).isFile)
        }
        assertTrue(File(root, "windows/assets/guide/04_sgw.png").isFile)
        val winSgwRs = File(root, "windows/src/sgw.rs").readText()
        assertTrue(winSgwRs.contains("pub async fn fetch_platforms"))
        assertTrue(winSgwRs.contains("pub async fn fetch_games"))
        assertTrue(winSgwRs.contains("onlyTranslated=true"))

        assertEquals("ic_reg_all", sgwRegionIconName("ALL"))
        assertEquals("ic_reg_usa", sgwRegionIconName("USA"))
        assertEquals("ic_reg_eur", sgwRegionIconName("EUR"))
        assertEquals("ic_reg_jpn", sgwRegionIconName("JPN"))
        assertEquals("ic_reg_ww", sgwRegionIconName("WW"))
        assertEquals("ic_reg_bra", sgwRegionIconName("BRA"))
        assertEquals("ic_reg_kor", sgwRegionIconName("KOR"))
        assertEquals("ic_reg_ww", sgwRegionIconName("UNKNOWN_REGION"))

        assertEquals("BR", SgwVersionMatcher.normalizeRegionTag("BRA"))
        assertEquals("KR", SgwVersionMatcher.normalizeRegionTag("KOR"))

        assertEquals("ic_src_all", sgwSourceTeamIconName("ALL"))
        assertEquals("ic_src_storm_team", sgwSourceTeamIconName("STORM TEAM"))
        assertEquals("ic_cat_translations", sgwSourceTeamIconName("TRANSLATIONS"))
        assertEquals("ic_src_installed", sgwSourceTeamIconName("INSTALLED"))
        assertEquals("ic_src_other_team", sgwSourceTeamIconName("Legacy Team"))

        val androidScreen = File(root, "app/src/main/java/me/magnum/melonds/ui/sgw/StormGamesWorldScreen.kt").readText()
        assertTrue(androidScreen.contains("sgwRegionIconRes"))
        assertTrue(androidScreen.contains("sgwSourceTeamIconRes"))
        assertTrue(androidScreen.contains("SgwRegionFilter.BRA"))
        assertTrue(androidScreen.contains("SgwRegionFilter.KOR"))

        val winAppJs = File(root, "windows/ui/app.js").readText()
        assertTrue(winAppJs.contains("sgwPlatform"))
        assertTrue(winAppJs.contains("sgwLang"))
        assertTrue(winAppJs.contains("is_translated"))
        val winI18nJs = File(root, "windows/ui/i18n.js").readText()
        assertTrue(winI18nJs.contains("nav_sgw"))
        assertTrue(winI18nJs.contains("filter_translated"))
    }

    // ---- Rule 26: Shader Gallery Deduplication & Strict Single-Row Selection ----

    @Test
    fun rule26_shaderCatalogsDeduplicatedAndSelectionStrictlySingleRow() {
        val root = repoRoot()
        val catalogs = listOf(
            File(root, "app/src/main/assets/shaders/shaders_catalog.json"),
        )
        for (catFile in catalogs) {
            val arr = JsonParser.parseString(catFile.readText()).asJsonArray
            val seenIds = HashSet<String>()
            val seenPaths = HashSet<String>()
            for (el in arr) {
                val obj = el.asJsonObject
                val id = obj.get("id")?.asString ?: ""
                val fb = obj.get("slangpFallback")?.asString ?: ""
                val pp = obj.get("presetPath")?.asString ?: ""
                val eff = normalizeShaderPath(fb.ifBlank { pp })
                assertTrue("Duplicate shader id $id in ${catFile.path}", seenIds.add(id))
                if (eff.isNotEmpty()) {
                    assertTrue("Duplicate shader path $eff in ${catFile.path}", seenPaths.add(eff))
                }
            }
        }

        val items = deduplicateGalleryItems(
            listOf(
                StormShaderGalleryItem("builtin_none", "None", "pixel", "none", null, isBuiltin = true),
                StormShaderGalleryItem("builtin_fsr1", "FSR 1", "upscale_aa", "fsr1", null, isBuiltin = true),
                StormShaderGalleryItem("cat_dot_glsl", "Dot GLSL", "handheld", "retroarch", "handheld/dot.slangp"),
                StormShaderGalleryItem("cat_dot_slang", "Dot Slang", "handheld", "retroarch", "./handheld/dot.slangp"),
                StormShaderGalleryItem("cat_fsr1", "AMD FSR 1", "upscale_aa", "retroarch", "fsr1-easu-rcas.slangp"),
            )
        )
        assertEquals(4, items.size)

        val selectedFsr = findInitialSelectedItem(items, "retroarch", "fsr1-easu-rcas.slangp")
        assertNotNull(selectedFsr)
        assertEquals("cat_fsr1", selectedFsr?.id)
        assertEquals(1, items.count { it.id == selectedFsr?.id })

        val selectedBuiltin = findInitialSelectedItem(items, "fsr1", "fsr1-easu-rcas.slangp")
        assertNotNull(selectedBuiltin)
        assertEquals("builtin_fsr1", selectedBuiltin?.id)
        assertEquals(1, items.count { it.id == selectedBuiltin?.id })

        val winShadersJs = File(root, "windows/ui/shaders.js").readText()
        assertTrue(winShadersJs.contains("FRAG_PROGRAMS"))
        assertTrue(winShadersJs.contains("sharp_bilinear"))
        val winAppJs = File(root, "windows/ui/app.js").readText()
        assertTrue(winAppJs.contains("data-shader"))
        val winModelsRs = File(root, "windows/src/models.rs").readText()
        assertTrue(winModelsRs.contains("default_video_shader"))
    }

    // ---- Rule 27: Unified Fast-Forward & Rewind Gestures ----

    @Test
    fun rule27_tapToggles_holdIsMomentary_doubleTapRestoresAndOpensWheel_mutuallyExclusive() {
        var now = 0L
        val scheduled = mutableListOf<Pair<Boolean, () -> Unit>>()
        var active = false
        var wheelOpenCount = 0

        val controller = SpeedHotkeyGestureController(
            holdThresholdMs = 260L,
            doubleTapWindowMs = 450L,
            nowMs = { now },
            scheduleDelayed = { _, action ->
                var cancelled = false
                val wrapper: () -> Unit = { if (!cancelled) action() }
                scheduled.add(false to wrapper)
                SpeedHotkeyGestureController.CancellableHandle { cancelled = true }
            },
            isActive = { active },
            onSetActive = { active = it },
            onOpenRadialWheel = { wheelOpenCount++ },
        )

        // 1. Short tap (< 260ms) toggles ON then OFF
        controller.onPointerDown()
        now = 90L
        controller.onPointerUp()
        assertTrue(active)
        assertEquals(0, wheelOpenCount)

        now = 600L
        controller.onPointerDown()
        now = 680L
        controller.onPointerUp()
        assertFalse(active)
        assertEquals(0, wheelOpenCount)

        // 2. Hold (>= 260ms) activates momentarily and turns OFF on release without opening wheel
        now = 1200L
        controller.onPointerDown()
        now = 1460L
        scheduled.last().second.invoke()
        assertTrue(active)
        assertEquals(0, wheelOpenCount)
        now = 1800L
        controller.onPointerUp()
        assertFalse(active)
        assertEquals(0, wheelOpenCount)

        // 3. Fast double-tap (<= 280ms) from OFF restores OFF and opens wheel
        now = 2400L
        controller.onPointerDown()
        now = 2470L
        controller.onPointerUp()
        assertTrue(active) // 1st tap toggled ON
        now = 2590L
        controller.onPointerDown() // within 280ms of up1
        assertFalse(active) // pre-tap state (OFF) restored cleanly
        assertEquals(1, wheelOpenCount)
        now = 2650L
        controller.onPointerUp()
        assertFalse(active)

        // 4. Fast double-tap (<= 280ms) from ON restores ON and opens wheel
        active = true
        now = 3200L
        controller.onPointerDown()
        now = 3260L
        controller.onPointerUp()
        assertFalse(active) // 1st tap toggled OFF
        now = 3350L
        controller.onPointerDown()
        assertTrue(active) // pre-tap state (ON) restored cleanly
        assertEquals(2, wheelOpenCount)
        now = 3410L
        controller.onPointerUp()
        assertTrue(active)

        // 5. Mutual exclusion between FF and Rewind
        var ff = false
        var rw = false
        val mutex = SpeedHotkeyMutualExclusionCoordinator(
            setFastForwardActive = { ff = it },
            setRewindActive = { rw = it },
        )
        mutex.setFastForward(true)
        assertTrue(ff)
        assertFalse(rw)
        mutex.setRewind(true)
        assertFalse(ff)
        assertTrue(rw)
        mutex.setFastForward(true)
        assertTrue(ff)
        assertFalse(rw)
    }
}
