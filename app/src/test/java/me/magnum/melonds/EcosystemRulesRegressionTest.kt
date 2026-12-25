package me.magnum.melonds

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class EcosystemRulesRegressionTest {

    private fun repoRoot(): File {
        val start = File(".").absoluteFile
        return generateSequence(start) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile }
            ?: start
    }

    @Test
    fun version980SyncedAcrossAndroidWindowsAndDocs() {
        val root = repoRoot()
        val appConfig = File(root, "buildSrc/src/main/kotlin/AppConfig.kt").readText()
        assertTrue(appConfig.contains("versionName = \"9.8.10\""))
        assertTrue(appConfig.contains("versionCode = 933"))

        val cargoToml = File(root, "windows/Cargo.toml").readText()
        assertTrue(cargoToml.contains("version = \"9.8.10\""))

        val progCs = File(root, "windows/installer/Program.cs").readText()
        assertTrue(progCs.contains("AppVersion = \"9.8.10\""))
        assertFalse("Stale 9.7.0 must not remain in Program.cs", progCs.contains("9.7.0"))

        val ps1 = File(root, "windows/Build_Installer.ps1").readText()
        assertTrue(ps1.contains("Cargo.toml"))

        val readme = File(root, "README.md").readText()
        assertTrue(readme.contains("STORM DS"))
        assertTrue(readme.contains("Rust-Native_Desktop"))
        assertTrue(File(root, "RELEASE_NOTES_9.8.6.md").isFile)
    }

    @Test
    fun nanoBananaBezelsAndIconsDeployedOnAndroidAndWindows() {
        val root = repoRoot()
        val styles = listOf(
            "hardware_art",
            "classic_cartridge",
            "super_border",
            "cyber_arcade",
            "museum_dark",
            "retro_magazine",
        )
        val androidBezelDir = File(root, "app/src/main/assets/bezels")
        val winBezelDir = File(root, "windows/assets/bezels")

        for (style in styles) {
            assertTrue(File(androidBezelDir, "$style.webp").isFile)
            assertTrue(File(androidBezelDir, "${style}_portrait.webp").isFile)
            assertTrue(File(winBezelDir, "$style.webp").isFile)
            assertTrue(File(winBezelDir, "${style}_portrait.webp").isFile)
        }

        for (manifestName in listOf("bezels_catalog.json", "bezel_manifest.json")) {
            val aText = File(androidBezelDir, manifestName).readText()
            val wText = File(winBezelDir, manifestName).readText()
            for (txt in listOf(aText, wText)) {
                assertFalse(txt.contains("RetroArch", ignoreCase = true))
                assertFalse(txt.contains("Bezel Project", ignoreCase = true))
                assertFalse(txt.contains("Duimon", ignoreCase = true))
                assertFalse(txt.contains("Mega Bezel", ignoreCase = true))
            }
        }

        val icons = listOf(
            "ic_cat_achievements.png",
            "ic_cat_all_games.png",
            "ic_cat_favorites.png",
            "ic_cat_recent.png",
            "ic_cat_saves.png",
            "ic_cat_translations.png",
            "ic_cat_unplayed.png",
            "ic_plat_all.png",
            "ic_plat_nds.png",
            "ic_plat_ndsi.png",
            "ic_plat_ndsi_enhanced.png",
            "ic_plat_ndsiware.png",
        )
        val androidIconDir = File(root, "app/src/main/res/drawable-nodpi")
        for (icon in icons) {
            assertTrue("Missing Android icon $icon", File(androidIconDir, icon).isFile)
        }
        assertTrue("Missing Windows icon.png", File(root, "windows/assets/icon.png").isFile)
        assertTrue("Missing Windows tv_card_indian_head.png", File(root, "windows/assets/tv_card_indian_head.png").isFile)
        assertTrue("Missing Windows skins3d_manifest.json", File(root, "windows/assets/skins3d/skins3d_manifest.json").isFile)
    }

    @Test
    fun ecosystemRules1to20InvariantsHoldAcrossAndroidAndWindows() {
        val root = repoRoot()

        // Rule 9: STORM DRIVER 13.0.0 + malisx2 + Vulkan intact
        val driverRepo = File(root, "app/src/main/java/me/magnum/melonds/impl/vulkandriver/OnlineVulkanDriverRepository.kt").readText()
        assertTrue(driverRepo.contains("13.0.0"))
        assertTrue(driverRepo.contains("malisx2"))

        // Rule 6 + Rule 15 + Rule 16: Android back, P1/P2 ports, 3 left control modes, radial wheels
        val emuAct = File(root, "app/src/main/java/me/magnum/melonds/ui/emulator/EmulatorActivity.kt").readText()
        assertTrue(emuAct.contains("OnBackPressedCallback(true)"))
        assertTrue(emuAct.contains("StormRewindRadialMenu"))
        assertTrue(emuAct.contains("StormFastForwardRadialMenu"))

        assertTrue(File(root, "app/src/main/java/me/magnum/melonds/domain/model/input/LeftControlMode.kt").isFile)
        assertTrue(File(root, "app/src/main/java/me/magnum/melonds/ui/emulator/input/PlayerPortManager.kt").isFile)
        assertTrue(File(root, "app/src/main/java/me/magnum/melonds/ui/emulator/ui/StormRadialSpeedMenus.kt").isFile)

        // Rule 7: Bilateral axis & hotkey analog trigger isolation
        val inputProc = File(root, "app/src/main/java/me/magnum/melonds/ui/emulator/input/InputProcessor.kt").readText()
        assertTrue(inputProc.contains("isBilateralAxis"))
        assertTrue(inputProc.contains("isAxisBoundToHotkey"))

        // Rule 12 & 14: Delete game + opt-in SGW Direct Play
        val romModel = File(root, "app/src/main/java/me/magnum/melonds/domain/model/rom/Rom.kt").readText()
        assertTrue(romModel.contains("isCloudSgw"))
        val romRepo = File(root, "app/src/main/java/me/magnum/melonds/impl/FileSystemRomsRepository.kt").readText()
        assertTrue(romRepo.contains("deleteRom"))

        // Rule 18: Dropdown icon selectors & Rust desktop SVG icons
        assertTrue(File(root, "app/src/main/java/me/magnum/melonds/ui/common/StormPlatformIconDropdown.kt").isFile)
        val winIndexHtml = File(root, "windows/ui/index.html").readText()
        assertTrue(winIndexHtml.contains("data-nav=\"sgw\""))
        val winAppJs = File(root, "windows/ui/app.js").readText()
        assertTrue(winAppJs.contains("const ICON ="))
        assertTrue(winAppJs.contains("sgwPlatform"))

        // Rule 20: Shaders & mipmap safety & Windows Rust WebGL2 shaders + bezels API
        val androidLcd = File(root, "app/src/main/assets/shaders/handheld/shaders/lcd-cgwg/lcd-grid-v2.slang").readText()
        assertTrue(androidLcd.contains("1.0);"))
        val fq = File(root, "app/src/main/cpp/renderer/FrameQueue.cpp").readText()
        assertTrue(fq.contains("GL_TEXTURE_MAX_LEVEL"))
        val winShadersJs = File(root, "windows/ui/shaders.js").readText()
        assertTrue(winShadersJs.contains("FRAG_PROGRAMS"))
        assertTrue(winShadersJs.contains("lcd_grid"))
        val winWebRs = File(root, "windows/src/web.rs").readText()
        assertTrue(winWebRs.contains("api_bezels_manifest"))

        // Rules 15, 16, 12, 14 on Windows Rust host
        val winInputRs = File(root, "windows/src/input.rs").readText()
        assertTrue(winInputRs.contains("pub fn poll_all_ports("))
        assertTrue(winInputRs.contains("HKEY_A"))
        val winViewportJs = File(root, "windows/ui/viewport.js").readText()
        assertTrue(winViewportJs.contains("bezelsManifest"))
        assertTrue(winViewportJs.contains("FLAG_DUAL_STACKED"))
        assertTrue(winViewportJs.contains("setDualLayout("))

        // Rule 4 & 16 in Russian Android strings
        val ruStrings = File(root, "app/src/main/res/values-b+ru/strings.xml").readText()
        assertTrue(ruStrings.contains("Бейджи RetroAchievements"))
        assertFalse(ruStrings.contains("Обложки RetroAchievements"))
        assertEquals(false, ruStrings.contains(">Rewind<"))

        // Rules 21-24: Compact landscape/portrait back button, landscape full-height Pause Menu,
        // single-player touch (no 1P/2P port swapper in Pause Menu), and gamepad auto-hide default true
        val components = File(root, "app/src/main/java/me/magnum/melonds/ui/common/WatermelonComponents.kt").readText()
        assertTrue(components.contains("38.dp"))
        assertTrue(components.contains("42.dp"))
        val pauseMenu = File(root, "app/src/main/java/me/magnum/melonds/ui/emulator/ui/PauseMenuOverlay.kt").readText()
        assertFalse("Pause Menu must not contain virtual touch 1P/2P switcher", pauseMenu.contains("activeControlPort"))
        assertTrue("Missing Windows pauseOverlay", winIndexHtml.contains("id=\"pauseOverlay\""))
        assertFalse("Windows Pause overlay must not contain 1P/2P switcher", winAppJs.contains("SwapPortsBtn"))
        val prefInput = File(root, "app/src/main/res/xml/pref_input.xml").readText()
        assertTrue(prefInput.contains("input_hide_touch_on_gamepad"))
        assertTrue(prefInput.contains("android:defaultValue=\"true\""))
    }
}
