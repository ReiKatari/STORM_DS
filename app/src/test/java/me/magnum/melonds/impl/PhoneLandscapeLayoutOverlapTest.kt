package me.magnum.melonds.impl

import me.magnum.melonds.domain.model.Rect
import me.magnum.melonds.domain.model.RomFilter
import me.magnum.melonds.domain.model.StormCompilerProfile
import me.magnum.melonds.domain.model.consoleAspectRatio
import me.magnum.melonds.domain.model.layout.Insets
import me.magnum.melonds.domain.model.layout.LayoutComponent
import me.magnum.melonds.impl.layout.DefaultLayoutProvider
import me.magnum.melonds.ui.emulator.skin.ConsoleSkinPlatform
import me.magnum.melonds.ui.emulator.skin.ConsoleSkinTheme
import me.magnum.melonds.ui.emulator.ui.PokewalkerOverlayGeometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class PhoneLandscapeLayoutOverlapTest {

    private fun rectsOverlap(a: Rect, b: Rect): Boolean {
        return a.x < b.right && a.right > b.x && a.y < b.bottom && a.bottom > b.y
    }

    private fun assertWithinViewport(rect: Rect, width: Int, height: Int, label: String) {
        assertTrue("$label left (${rect.x}) must be >= 0", rect.x >= 0)
        assertTrue("$label top (${rect.y}) must be >= 0", rect.y >= 0)
        assertTrue("$label right (${rect.right}) must be <= $width", rect.right <= width)
        assertTrue("$label bottom (${rect.bottom}) must be <= $height", rect.bottom <= height)
        assertTrue("$label width (${rect.width}) must be > 0", rect.width > 0)
        assertTrue("$label height (${rect.height}) must be > 0", rect.height > 0)
    }

    @Test
    fun landscapeDualScreens_neverOverlapRailsOrHotkeysAcrossPhoneAspectRatios() {
        val configs = listOf(
            Triple(2400, 1080, 3.0f),
            Triple(2160, 1080, 2.75f),
            Triple(1920, 1080, 3.0f),
            Triple(1600, 720, 2.0f),
        )
        val cutout = Insets(left = 96, top = 0, right = 0, bottom = 0)
        for ((w, h, density) in configs) {
            val dpFn: (Float) -> Int = { (it * density).toInt() }
            val metrics = DefaultLayoutProvider.computeLandscapeRailMetrics(
                width = w,
                height = h,
                insets = cutout,
                reserveRails = true,
                reserveTopHotkeys = true,
                dpFn = dpFn,
            )
            val (top, bottom) = DefaultLayoutProvider.computeLandscapeDualScreenRects(
                width = w,
                height = h,
                insets = cutout,
                reserveRails = true,
                reserveTopHotkeys = true,
                dpFn = dpFn,
            )

            assertWithinViewport(top, w, h, "Landscape TOP_SCREEN ${w}x$h")
            assertWithinViewport(bottom, w, h, "Landscape BOTTOM_SCREEN ${w}x$h")
            assertFalse("Dual screens must not overlap in ${w}x$h", rectsOverlap(top, bottom))
            assertTrue("Landscape default must stack TOP over BOTTOM in ${w}x$h (top=$top, bot=$bottom)", top.bottom <= bottom.y)
            assertEquals("Stacked dual screens must align horizontally in ${w}x$h", top.x, bottom.x)
            assertTrue("Left rail must stay clear of screens for ${w}x$h", top.x >= metrics.safeLeft + metrics.leftRail)
            assertTrue("Right rail must stay clear of screens for ${w}x$h", bottom.right <= w - metrics.safeRight - metrics.rightRail)
            assertTrue("Top hotkeys must stay clear of screens for ${w}x$h", top.y >= metrics.safeTop + metrics.topReserve)
            assertTrue("Bottom Select/Start must stay clear of screens for ${w}x$h", bottom.bottom <= h - metrics.safeBottom - metrics.bottomReserve)

            val dpadRect = Rect(metrics.safeLeft, h - metrics.safeBottom - dpFn(126f), dpFn(126f), dpFn(126f))
            val abxyRect = Rect(w - metrics.safeRight - dpFn(126f), h - metrics.safeBottom - dpFn(126f), dpFn(126f), dpFn(126f))
            val lRect = Rect(metrics.safeLeft, metrics.safeTop, dpFn(56f), dpFn(38f))
            val rRect = Rect(w - metrics.safeRight - dpFn(56f), metrics.safeTop, dpFn(56f), dpFn(38f))

            assertFalse(rectsOverlap(top, dpadRect))
            assertFalse(rectsOverlap(bottom, abxyRect))
            assertFalse(rectsOverlap(top, lRect))
            assertFalse(rectsOverlap(bottom, rRect))

            // Side-rail 2x2 hotkey clusters (used when safeWidth >= 480dp, matching buildLandscapeControls)
            val safeHeight = (h - metrics.safeTop - metrics.safeBottom).coerceAtLeast(dpFn(180f))
            val compactH = safeHeight < dpFn(365f)
            val ctrlDpad = dpFn(if (compactH) 118f else 128f)
            val ctrlLrW = dpFn(60f)
            val ctrlLrH = dpFn(if (compactH) 32f else 36f)
            val ctrlSelH = dpFn(if (compactH) 28f else 32f)
            val hkGap = dpFn(6f)
            val hkClr = dpFn(12f)
            val vertBudget = (h - metrics.safeBottom) - ctrlDpad - ctrlSelH - ctrlLrH - dpFn(12f) - hkClr - metrics.safeTop
            val hkSize = minOf(dpFn(if (compactH) 40f else 44f), ((vertBudget - hkGap) / 2).coerceAtLeast(dpFn(34f)))
            val clusterW = hkSize * 2 + hkGap
            val clusterH = hkSize * 2 + hkGap
            val railW = maxOf(ctrlDpad, clusterW)
            val leftClusterX = metrics.safeLeft + ((railW - clusterW) / 2).coerceAtLeast(0)
            val rightClusterX = w - metrics.safeRight - railW + ((railW - clusterW) / 2).coerceAtLeast(0)
            val shoulderTopY = metrics.safeTop + clusterH + hkClr
            val ctrlLRect = Rect(metrics.safeLeft, shoulderTopY, ctrlLrW, ctrlLrH)
            val ctrlRRect = Rect(w - metrics.safeRight - ctrlLrW, shoulderTopY, ctrlLrW, ctrlLrH)

            for (idx in 0 until 4) {
                val r = idx / 2
                val c = idx % 2
                val lHk = Rect(leftClusterX + c * (hkSize + hkGap), metrics.safeTop + r * (hkSize + hkGap), hkSize, hkSize)
                val rHk = Rect(rightClusterX + c * (hkSize + hkGap), metrics.safeTop + r * (hkSize + hkGap), hkSize, hkSize)
                assertWithinViewport(lHk, w, h, "Left 2x2 hotkey #$idx ${w}x$h")
                assertWithinViewport(rHk, w, h, "Right 2x2 hotkey #$idx ${w}x$h")
                assertFalse("Left 2x2 hotkey #$idx overlaps TOP_SCREEN", rectsOverlap(lHk, top))
                assertFalse("Left 2x2 hotkey #$idx overlaps BOTTOM_SCREEN", rectsOverlap(lHk, bottom))
                assertFalse("Right 2x2 hotkey #$idx overlaps TOP_SCREEN", rectsOverlap(rHk, top))
                assertFalse("Right 2x2 hotkey #$idx overlaps BOTTOM_SCREEN", rectsOverlap(rHk, bottom))
                assertTrue("Left 2x2 hotkey #$idx must clear L by >=12dp", ctrlLRect.y - lHk.bottom >= hkClr)
                assertTrue("Right 2x2 hotkey #$idx must clear R by >=12dp", ctrlRRect.y - rHk.bottom >= hkClr)
            }

            // Fallback top hotkey strips (used only on ultra-narrow non-side-rail layouts) remain bounded & non-overlapping
            val betweenLR = (w - metrics.safeLeft - metrics.safeRight - 2 * (dpFn(56f) + dpFn(8f))).coerceAtLeast(dpFn(120f))
            val hotkeys = DefaultLayoutProvider.buildTopHotkeyStrips(
                centerX = metrics.safeLeft + (w - metrics.safeLeft - metrics.safeRight) / 2,
                topY = metrics.safeTop,
                betweenWidth = betweenLR,
                rowHeightForCentering = dpFn(38f),
                dpFn = dpFn,
            )
            assertEquals(DefaultLayoutProvider.UNIFIED_BASE_HOTKEYS.size, hotkeys.size)
            for (i in hotkeys.indices) {
                val hk = hotkeys[i]
                assertWithinViewport(hk.rect, w, h, "Fallback hotkey ${hk.component} ${w}x$h")
                assertFalse("Fallback hotkey ${hk.component} overlaps L", rectsOverlap(hk.rect, lRect))
                assertFalse("Fallback hotkey ${hk.component} overlaps R", rectsOverlap(hk.rect, rRect))
                for (j in i + 1 until hotkeys.size) {
                    assertFalse("Fallback hotkey ${hk.component} overlaps ${hotkeys[j].component}", rectsOverlap(hk.rect, hotkeys[j].rect))
                }
            }
        }
    }

    @Test
    fun portraitDualScreens_neverOverlapControlsOrHotkeysAcrossPhonesAndConsoleSkins() {
        val portraitConfigs = listOf(
            Triple(1080, 2400, 3.0f) to Insets(0, 80, 0, 48),
            Triple(1080, 2400, 3.0f) to Insets(0, 120, 0, 120),
            Triple(1080, 2160, 3.0f) to Insets(0, 80, 0, 48),
            Triple(1080, 1920, 3.0f) to Insets(0, 72, 0, 48),
        )
        for ((dims, insets) in portraitConfigs) {
            val (w, h, density) = dims
            val dpFn: (Float) -> Int = { (it * density).toInt() }
            for (skinEnabled in listOf(false, true)) {
                val m = DefaultLayoutProvider.computePortraitDualScreenAndControls(
                    width = w,
                    height = h,
                    insets = insets,
                    skinEnabled = skinEnabled,
                    reserveControls = true,
                    dpFn = dpFn,
                )

                assertWithinViewport(m.topScreen, w, h, "Portrait TOP_SCREEN ${w}x$h skin=$skinEnabled")
                assertWithinViewport(m.bottomScreen, w, h, "Portrait BOTTOM_SCREEN ${w}x$h skin=$skinEnabled")
                assertFalse("Portrait screens overlap ${w}x$h skin=$skinEnabled", rectsOverlap(m.topScreen, m.bottomScreen))

                // 4:3 DS aspect ratio check
                val topAspect = m.topScreen.width.toFloat() / m.topScreen.height.toFloat()
                assertTrue("Aspect ratio preserved ($topAspect)", abs(topAspect - consoleAspectRatio) < 0.03f)

                // Check all controls & hotkeys: 0 clipping, 0 overlap with screens, 0 pairwise overlap
                for (i in m.controls.indices) {
                    val a = m.controls[i]
                    assertWithinViewport(a.rect, w, h, "Portrait control ${a.component} ${w}x$h skin=$skinEnabled")
                    assertFalse("${a.component} overlaps TOP_SCREEN (${w}x$h skin=$skinEnabled)", rectsOverlap(a.rect, m.topScreen))
                    assertFalse("${a.component} overlaps BOTTOM_SCREEN (${w}x$h skin=$skinEnabled)", rectsOverlap(a.rect, m.bottomScreen))
                    for (j in i + 1 until m.controls.size) {
                        val b = m.controls[j]
                        assertFalse(
                            "Portrait ${a.component} overlaps ${b.component} (${w}x$h skin=$skinEnabled)",
                            rectsOverlap(a.rect, b.rect),
                        )
                    }
                }
            }
        }
    }

    @Test
    fun allSupportedPlatformsHaveAtLeastTenUnique3dSkins() {
        val allSkins = ConsoleSkinTheme.entries
        assertEquals("Every skin key must be unique", allSkins.size, allSkins.map { it.key }.toSet().size)

        for (platform in ConsoleSkinPlatform.entries) {
            val platformSkins = ConsoleSkinTheme.skinsForPlatform(platform)
            assertTrue(
                "Platform ${platform.label} must have >= 10 unique 3D skins (found ${platformSkins.size})",
                platformSkins.size >= 10,
            )
            for (skin in platformSkins) {
                assertEquals(skin, ConsoleSkinTheme.fromKey(skin.key))
            }
        }
    }

    @Test
    fun pokewalkerWearableOverlay_fitsPortraitAndLandscapeWithoutClipping() {
        val portrait = PokewalkerOverlayGeometry.computeBounds(1080, 2400, 3.0f)
        assertFalse(portrait.isHorizontalCompact)
        assertTrue(portrait.cardWidthDp <= 360)
        assertTrue(portrait.cardMaxHeightDp <= 800)

        val landscape = PokewalkerOverlayGeometry.computeBounds(2400, 1080, 3.0f)
        assertTrue(landscape.isHorizontalCompact)
        assertTrue(landscape.cardWidthDp <= 800)
        assertTrue("Pokewalker landscape card height (${landscape.cardMaxHeightDp}dp) must fit 360dp", landscape.cardMaxHeightDp <= 345)
        assertTrue(landscape.pokeballSizeDp in 136..178)
    }

    @Test
    fun unifiedBaseHotkeySet_containsAllRequiredHotkeysAndScreenshot() {
        val base = DefaultLayoutProvider.UNIFIED_BASE_HOTKEYS
        assertTrue(base.contains(LayoutComponent.BUTTON_PAUSE))
        assertTrue(base.contains(LayoutComponent.BUTTON_QUICK_SAVE))
        assertTrue(base.contains(LayoutComponent.BUTTON_QUICK_LOAD))
        assertTrue(base.contains(LayoutComponent.BUTTON_REWIND))
        assertTrue(base.contains(LayoutComponent.BUTTON_FAST_FORWARD_TOGGLE))
        assertTrue(base.contains(LayoutComponent.BUTTON_SCREENSHOT))
        assertTrue(base.contains(LayoutComponent.BUTTON_TRANSLATE))
        assertTrue(base.contains(LayoutComponent.BUTTON_SWAP_SCREENS))
        assertTrue(base.contains(LayoutComponent.BUTTON_MICROPHONE_TOGGLE))
        assertTrue(base.contains(LayoutComponent.BUTTON_HINGE))
        assertTrue(LayoutComponent.BUTTON_SCREENSHOT.isHotkeyButton())
    }

    @Test
    fun platformFiltersAndStormCompilerProfilesAreComplete() {
        assertTrue(RomFilter.entries.contains(RomFilter.DS_ONLY))
        assertTrue(RomFilter.entries.contains(RomFilter.DSI_ENHANCED_ONLY))
        assertTrue(RomFilter.entries.contains(RomFilter.DSI))
        assertEquals(
            listOf(
                StormCompilerProfile.AUTO,
                StormCompilerProfile.COMPATIBILITY,
                StormCompilerProfile.BALANCED,
                StormCompilerProfile.PERFORMANCE,
                StormCompilerProfile.ULTRA,
            ),
            StormCompilerProfile.entries,
        )
    }
}
