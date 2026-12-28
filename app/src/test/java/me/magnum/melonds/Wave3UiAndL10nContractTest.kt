package me.magnum.melonds

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Wave3UiAndL10nContractTest {

    private fun resolveRepoRoot(): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".")
        while (dir != null) {
            if (File(dir, "app/src/main/res/values/strings.xml").exists()) {
                return dir
            }
            dir = dir.parentFile
        }
        return File("F:/STORM DS")
    }

    @Test
    fun `hotkey overlay uses SpeedHotkeyGestureController, speed badge, top-bottom hairlines, and a11y`() {
        val root = resolveRepoRoot()
        val overlaySrc = File(root, "app/src/main/java/me/magnum/melonds/ui/emulator/ui/StormComposeGamepadOverlay.kt").readText()
        val rendererSrc = File(root, "app/src/main/java/me/magnum/melonds/ui/emulator/ui/GamepadButtonRenderer.kt").readText()
        val walkthroughSrc = File(root, "app/src/main/java/me/magnum/melonds/ui/emulator/StormWalkthroughOverlay.kt").readText()

        assertTrue("StormComposeGamepadOverlay must route speed hotkeys through SpeedHotkeyTouchBox", "SpeedHotkeyTouchBox" in overlaySrc)
        assertTrue("StormComposeGamepadOverlay must set immediateHold = isRewind for Rewind", "immediateHold = isRewind" in overlaySrc)
        assertTrue("StormComposeGamepadOverlay must render speedBadgeText", "speedBadgeText" in overlaySrc && "speedBadgeText" in rendererSrc)
        assertTrue("StormComposeGamepadOverlay must draw top+bottom hairlines via drawBehind", "drawBehind" in overlaySrc)
        assertTrue("StormComposeGamepadOverlay must wire localized contentDescription", "hotkeyContentDescResFor" in overlaySrc)
        assertTrue("StormWalkthroughHudHost pill must align TopCenter away from TopEnd wing", "Alignment.TopCenter" in walkthroughSrc)
        assertFalse("StormWalkthroughHudHost must not keep TopEnd collision", ".align(Alignment.TopEnd)\n                    .padding(top = 8.dp" in walkthroughSrc)
    }

    @Test
    fun `single-screen ds blocks 2-cutout 3d skin and pokewalker manifests enforce 3to2`() {
        val root = resolveRepoRoot()
        val skinSrc = File(root, "app/src/main/java/me/magnum/melonds/ui/emulator/skin/ConsoleSkinOverlayView.kt").readText()
        assertTrue("Single-screen must block dual-cutout 3D photo skin", "allowPhotoForScreenCount = isDualScreen || photo3dSpec?.dual == false" in skinSrc)

        val skinsJson = JsonParser.parseString(File(root, "app/src/main/assets/skins3d/skins3d_manifest.json").readText()).asJsonObject
        val skinsArr = skinsJson.getAsJsonArray("skins")
        for (el in skinsArr) {
            val obj = el.asJsonObject
            assertTrue("assetFile must point to landscape asset", obj.get("assetFile").asString.endsWith("_landscape.webp"))
            assertEquals(1600, obj.get("width").asInt)
            assertEquals(900, obj.get("height").asInt)
            if (obj.get("platform").asString == "pokewalker") {
                assertFalse(obj.get("dual").asBoolean)
                val cut = obj.getAsJsonArray("cutouts").get(0).asJsonObject
                val w = (cut.get("right").asDouble - cut.get("left").asDouble) * 720.0
                val h = (cut.get("bottom").asDouble - cut.get("top").asDouble) * 1600.0
                assertEquals("Pokewalker portrait cutout must match 3:2", 1.5, w / h, 0.04)
            }
        }

        val bezelsJson = JsonParser.parseString(File(root, "app/src/main/assets/bezels/bezel_manifest.json").readText()).asJsonObject
        val bezelsArr = bezelsJson.getAsJsonArray("bezels")
        for (el in bezelsArr) {
            val obj = el.asJsonObject
            val plat = obj.get("platform")?.takeIf { !it.isJsonNull }?.asString ?: ""
            if (plat == "pokewalker") {
                val lw = (obj.get("cutoutRight").asDouble - obj.get("cutoutLeft").asDouble) * 1600.0
                val lh = (obj.get("cutoutBottom").asDouble - obj.get("cutoutTop").asDouble) * 900.0
                assertEquals("Pokewalker landscape bezel cutout must match 3:2", 1.5, lw / lh, 0.04)
            }
        }
    }

    @Test
    fun `speed 0_5x to max, lock-free audio, xor rewind, back buttons, sysbars, and hygiene hold`() {
        val root = resolveRepoRoot()
        val arraysXml = File(root, "app/src/main/res/values/arrays.xml").readText()
        for (v in listOf("-1", "0.5", "1", "2", "3", "4", "5", "6")) {
            assertTrue("fast_forward_speed_multiplier_values missing $v", "<item>$v</item>" in arraysXml)
        }

        val oboeSrc = File(root, "app/src/main/cpp/OboeCallback.cpp").readText()
        assertTrue("OboeCallback must allow audio up to 6.5x", "fastForwardSpeed > 6.5f" in oboeSrc)
        val audioSrc = File(root, "app/src/main/cpp/MelonDSAudio.cpp").readText()
        assertTrue("MelonDSAudio must implement applyPendingOutputBufferSize", "applyPendingOutputBufferSize" in audioSrc)
        val spuSrc = File(root, "melonDS-android-lib/src/SPU.cpp").readText()
        assertTrue("SPU ReadOutput/Adaptivo must use Mutex_TryLock", "Mutex_TryLock(AudioLock)" in spuSrc)
        val rewindSrc = File(root, "app/src/main/cpp/RewindManager.cpp").readText()
        assertTrue("RewindManager must commit XOR-delta compressed entries", "CommitCurrentRewindState" in rewindSrc && "diff_segment_64(" in rewindSrc)

        val modalSrc = File(root, "app/src/main/java/me/magnum/melonds/ui/common/StormModalDialog.kt").readText()
        assertTrue("StormModalDialog must render UnifiedBackButton and ApplyImmersiveDialogWindow", "UnifiedBackButton" in modalSrc && "ApplyImmersiveDialogWindow" in modalSrc)

        val backSrc = File(root, "app/src/main/java/me/magnum/melonds/ui/common/WatermelonComponents.kt").readText()
        assertTrue("UnifiedBackButton must apply stormTvFocusRing", "stormTvFocusRing" in backSrc)

        val locales = listOf(
            "values", "values-b+ru", "values-b+es", "values-b+fr", "values-de", "values-b+it",
            "values-b+pt+BR", "values-b+id", "values-ja", "values-ko", "values-b+zh+Hans", "values-b+hi",
        )
        for (loc in locales) {
            val s = File(root, "app/src/main/res/$loc/strings.xml").readText()
            assertTrue("$loc missing a11y_hotkey_menu", "a11y_hotkey_menu" in s)
            assertTrue("$loc missing speed_max", "speed_max" in s)
        }

        assertFalse("Assembling/ must be removed from root", File(root, "Assembling").exists())
        assertFalse("jadx/ must be removed from root", File(root, "jadx").exists())
        assertTrue("Root must have zero replay_pid logs", root.listFiles { _, n -> n.startsWith("replay_pid") }.orEmpty().isEmpty())
    }
}
