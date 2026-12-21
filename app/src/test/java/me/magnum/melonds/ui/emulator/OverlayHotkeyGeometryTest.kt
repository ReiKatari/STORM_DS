package me.magnum.melonds.ui.emulator

import me.magnum.melonds.domain.model.Rect
import me.magnum.melonds.domain.model.layout.Insets
import me.magnum.melonds.impl.layout.DefaultLayoutProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayHotkeyGeometryTest {

    private fun rectsOverlap(a: Rect, b: Rect): Boolean {
        return a.x < b.right && a.right > b.x && a.y < b.bottom && a.bottom > b.y
    }

    @Test
    fun bezelInvariantRail_remainsStableAndZeroOverlapAcrossCanonicalViewports() {
        val viewports = listOf(
            Triple(915, 412, 1.0f),
            Triple(800, 360, 1.0f),
            Triple(1024, 768, 1.0f),
            Triple(2400, 1080, 3.0f),
            Triple(1600, 720, 2.0f),
        )
        for ((w, h, density) in viewports) {
            val dpFn: (Float) -> Int = { (it * density).toInt() }
            val mNoCutout = DefaultLayoutProvider.computeLandscapeRailMetrics(
                width = w,
                height = h,
                insets = Insets(0, 0, 0, 0),
                reserveRails = true,
                reserveTopHotkeys = true,
                dpFn = dpFn,
            )
            val mWithCutout = DefaultLayoutProvider.computeLandscapeRailMetrics(
                width = w,
                height = h,
                insets = Insets(left = dpFn(24f), top = 0, right = 0, bottom = 0),
                reserveRails = true,
                reserveTopHotkeys = true,
                dpFn = dpFn,
            )
            assertEquals("bezelInvariantRail leftRail must stay invariant under cutout for ${w}x$h", mNoCutout.leftRail, mWithCutout.leftRail)
            assertEquals("bezelInvariantRail rightRail must stay invariant under cutout for ${w}x$h", mNoCutout.rightRail, mWithCutout.rightRail)

            val (top, bottom) = DefaultLayoutProvider.computeLandscapeDualScreenRects(
                width = w,
                height = h,
                insets = Insets(0, 0, 0, 0),
                reserveRails = true,
                reserveTopHotkeys = true,
                dpFn = dpFn,
            )
            val dpadSize = dpFn(if (h / density < 400f) 120f else 132f)
            val selectH = dpFn(28f)
            val dpadRect = Rect(mNoCutout.safeLeft, h - mNoCutout.safeBottom - selectH - dpFn(8f) - dpadSize, dpadSize, dpadSize)
            val selectRect = Rect(mNoCutout.safeLeft, h - mNoCutout.safeBottom - selectH, dpadSize, selectH)
            val abxyRect = Rect(w - mNoCutout.safeRight - dpadSize, h - mNoCutout.safeBottom - selectH - dpFn(8f) - dpadSize, dpadSize, dpadSize)
            val startRect = Rect(w - mNoCutout.safeRight - dpadSize, h - mNoCutout.safeBottom - selectH, dpadSize, selectH)

            assertFalse("D-Pad must not overlap Select on ${w}x$h", rectsOverlap(dpadRect, selectRect))
            assertFalse("ABXY must not overlap Start on ${w}x$h", rectsOverlap(abxyRect, startRect))
            assertFalse("D-Pad must not overlap TOP_SCREEN on ${w}x$h", rectsOverlap(dpadRect, top))
            assertFalse("ABXY must not overlap BOTTOM_SCREEN on ${w}x$h", rectsOverlap(abxyRect, bottom))
        }
    }

    @Test
    fun hotkeyStrips_remainWithinBoundsAndNonOverlapping() {
        val configs = listOf(
            Triple(915, 412, 1.0f),
            Triple(800, 360, 1.0f),
            Triple(1024, 768, 1.0f),
        )
        for ((w, h, density) in configs) {
            val dpFn: (Float) -> Int = { (it * density).toInt() }
            val lrW = dpFn(56f)
            val betweenLR = (w - 2 * (lrW + dpFn(8f))).coerceAtLeast(dpFn(120f))
            val strips = DefaultLayoutProvider.buildTopHotkeyStrips(
                centerX = w / 2,
                topY = 0,
                betweenWidth = betweenLR,
                rowHeightForCentering = dpFn(38f),
                dpFn = dpFn,
            )
            assertTrue("Hotkeys must be present on ${w}x$h", strips.isNotEmpty())
            for (i in strips.indices) {
                val r = strips[i].rect
                assertTrue("Hotkey left >= 0 on ${w}x$h", r.x >= 0)
                assertTrue("Hotkey right <= $w on ${w}x$h", r.right <= w)
                assertTrue("Hotkey bottom <= $h on ${w}x$h", r.bottom <= h)
                for (j in i + 1 until strips.size) {
                    assertFalse("Hotkeys ${strips[i].component} and ${strips[j].component} overlap on ${w}x$h", rectsOverlap(r, strips[j].rect))
                }
            }
        }
    }
}
