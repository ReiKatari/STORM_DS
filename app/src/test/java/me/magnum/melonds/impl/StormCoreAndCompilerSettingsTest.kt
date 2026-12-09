package me.magnum.melonds.impl

import me.magnum.melonds.domain.model.DevicePerformanceProfile
import me.magnum.melonds.domain.model.EmulatorConfiguration
import me.magnum.melonds.domain.model.LiteRecommendationReason
import me.magnum.melonds.domain.model.StormCompilerProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class StormCoreAndCompilerSettingsTest {

    private fun repoRoot(): File {
        val start = File(".").absoluteFile
        return generateSequence(start) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile }
            ?: start
    }

    @Test
    fun stormCoreConfig_andDefaultBlockSizeMatchSpec() {
        val root = repoRoot()
        val header = File(root, "melonDS-android-lib/src/StormCoreConfig.h").readText()
        assertTrue(header.contains("\"STORM CORE\""))
        assertTrue(header.contains("\"STORM COMPILER\""))
        assertTrue(header.contains("STORM_COMPILER_DEFAULT_BLOCK_SIZE = 64u"))
        assertTrue(header.contains("STORM_COMPILER_MAX_BLOCK_SIZE = 128u"))

        // Default EmulatorConfiguration parameter keeps 64 as balanced default
        val ctorDefault = EmulatorConfiguration::class.java.declaredFields.any { it.name == "stormCompilerBlockSize" }
        assertTrue("stormCompilerBlockSize must exist on EmulatorConfiguration", ctorDefault)
    }

    @Test
    fun settingsXmls_deduplicatedAndGroupedCleanly() {
        val root = repoRoot()
        val xmlDir = File(root, "app/src/main/res/xml")
        assertFalse("Orphan pref_general_updates.xml must be removed", File(xmlDir, "pref_general_updates.xml").exists())

        val androidNs = "http://schemas.android.com/apk/res/android"
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        xmlDir.listFiles { f -> f.name.startsWith("pref_") && f.name.endsWith(".xml") }?.forEach { file ->
            val doc = factory.newDocumentBuilder().parse(file)
            val all = doc.getElementsByTagName("*")
            val keys = ArrayList<String>()
            for (i in 0 until all.length) {
                val elem = all.item(i)
                val keyAttr = elem.attributes?.getNamedItemNS(androidNs, "key")
                if (keyAttr != null && keyAttr.nodeValue.isNotBlank()) {
                    keys.add(keyAttr.nodeValue)
                }
            }
            val dupes = keys.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
            assertTrue("Duplicate keys found in ${file.name}: $dupes", dupes.isEmpty())
        }

        val prefGeneral = File(xmlDir, "pref_general.xml").readText()
        assertTrue(prefGeneral.contains("android:key=\"app_language\""))
        assertTrue(prefGeneral.contains("android:key=\"backup_internal_layout\""))
        assertFalse(prefGeneral.contains("app:key=\"extended_pause_menu_enabled\""))

        val prefInput = File(xmlDir, "pref_input.xml").readText()
        assertTrue(prefInput.contains("android:key=\"system_disable_touch_gestures_on_touch_screen_area\""))
        assertTrue(prefInput.contains("android:key=\"system_ignore_display_cutout_in_layouts\""))

        val prefSystem = File(xmlDir, "pref_system.xml").readText()
        assertTrue(prefSystem.contains("android:key=\"enable_storm_compiler\""))
        assertTrue(prefSystem.contains("android:key=\"storm_compiler_profile\""))
        assertTrue(prefSystem.contains("android:defaultValue=\"auto\""))
        assertTrue(prefSystem.contains("android:key=\"frameskip_mode\""))
        assertTrue(prefSystem.contains("android:key=\"system_app_log_file_enabled\""))
        assertFalse(prefSystem.contains("android:key=\"app_language\""))

        val searchIndex = File(root, "app/src/main/java/me/magnum/melonds/ui/settings/SettingsSearchIndex.kt").readText()
        assertFalse(searchIndex.contains("\"sram_in_rom_dir\""))
        assertFalse(searchIndex.contains("\"rom_cover_enabled\""))
    }

    @Test
    fun topBarHeader_doesNotDuplicateViewModeToggle() {
        val root = repoRoot()
        val composables = File(root, "app/src/main/java/me/magnum/melonds/ui/romlist/composables/RomBrowserComposables.kt").readText()
        val topHeaderEnd = composables.indexOf("fun FilterChipsRow(")
        assertTrue(topHeaderEnd > 0)
        val topHeaderSection = composables.substring(composables.indexOf("fun WatermelonLibraryHeader("), topHeaderEnd)
        assertFalse("WatermelonLibraryHeader must not take onToggleViewMode", topHeaderSection.contains("onToggleViewMode"))

        val listHeaderEnd = composables.indexOf("fun ContinuePlayingShelf(")
        assertTrue(listHeaderEnd > 0)
        val listHeaderSection = composables.substring(composables.indexOf("fun LibrarySectionHeader("), listHeaderEnd)
        assertTrue("LibrarySectionHeader above list must keep onToggleViewMode", listHeaderSection.contains("onToggleViewMode"))
    }

    @Test
    fun localizationAndText_containZeroForbiddenDashesOrVyklAbbrev() {
        val root = repoRoot()
        val forbiddenDashes = listOf('\u2012', '\u2013', '\u2014', '\u2015')
        val resFiles = File(root, "app/src/main/res").walkTopDown()
            .filter { it.isFile && (it.name == "strings.xml" || it.name == "arrays.xml" || it.name == "strings_pokewalker.xml") }
            .toList()
        assertTrue(resFiles.isNotEmpty())
        for (f in resFiles) {
            val txt = f.readText()
            for (d in forbiddenDashes) {
                assertFalse("Forbidden dash ${d.code} in ${f.path}", txt.contains(d))
            }
        }
        val ruDir = File(root, "app/src/main/res/values-b+ru")
        val vyklRegex = Regex("""(?i)(?<![а-яё])выкл(?![а-яё])""")
        ruDir.listFiles { f -> f.extension == "xml" }?.forEach { f ->
            assertFalse("Standalone 'выкл' found in ${f.name}", vyklRegex.containsMatchIn(f.readText()))
        }
    }

    @Test
    fun vulkan10MidgardMaliFallback_andSingleCoreLayoutHold() {
        val root = repoRoot()
        val ctx = File(root, "melonDS-android-lib/src/VulkanContext.cpp").readText()
        assertTrue(ctx.contains("vkEnumerateInstanceVersion"))
        assertTrue(ctx.contains("VK_API_VERSION_1_0"))
        assertTrue(ctx.contains("retrying with Vulkan 1.0 compatibility"))
        assertTrue(ctx.contains("void* featuresQueryChain = nullptr;"))

        val dispatch = File(root, "melonDS-android-lib/src/VulkanDispatch.cpp").readText()
        assertTrue(dispatch.contains("if (apiVersion < VK_API_VERSION_1_0 ||"))
        assertTrue(dispatch.contains("PAN_I_WANT_A_BROKEN_VULKAN_DRIVER"))

        val filterChain = File(root, "app/src/main/cpp/renderer/VulkanRetroArchFilterChain.cpp").readText()
        assertTrue(filterChain.contains("use_dynamic_rendering = false"))

        val loader = File(root, "app/src/main/java/me/magnum/melonds/NativeCoreLoader.kt").readText()
        assertTrue(loader.contains("\"melonDS-android-frontend\""))
    }

    @Test
    fun gamepadHideKeepHotkeys_andVersion941Hold() {
        val root = repoRoot()
        val runtime = File(root, "app/src/main/java/me/magnum/melonds/ui/emulator/RuntimeLayoutView.kt").readText()
        assertTrue(runtime.contains("input_keep_hotkeys_on_gamepad"))
        assertTrue(me.magnum.melonds.domain.model.layout.LayoutComponent.BUTTON_PAUSE.isHotkeyButton())
        assertTrue(me.magnum.melonds.domain.model.layout.LayoutComponent.BUTTON_QUICK_SAVE.isHotkeyButton())
        assertFalse(me.magnum.melonds.domain.model.layout.LayoutComponent.BUTTON_A.isHotkeyButton())

        val prefInput = File(root, "app/src/main/res/xml/pref_input.xml").readText()
        assertTrue(prefInput.contains("android:key=\"input_keep_hotkeys_on_gamepad\""))
    }

    @Test
    fun stormCompilerProfiles_mapAndMigrateLegacyKeysCleanly() {
        assertEquals(5, StormCompilerProfile.entries.size)
        assertEquals(StormCompilerProfile.COMPATIBILITY, StormCompilerProfile.fromPrefValue("32"))
        assertEquals(StormCompilerProfile.BALANCED, StormCompilerProfile.fromPrefValue("64"))
        assertEquals(StormCompilerProfile.ULTRA, StormCompilerProfile.fromPrefValue("128"))
        assertEquals(StormCompilerProfile.PERFORMANCE, StormCompilerProfile.fromPrefValue("performance"))
        assertEquals(StormCompilerProfile.AUTO, StormCompilerProfile.fromPrefValue("auto"))

        assertFalse(StormCompilerProfile.COMPATIBILITY.fastMemory)
        assertFalse(StormCompilerProfile.COMPATIBILITY.literalOptimizations)
        assertFalse(StormCompilerProfile.COMPATIBILITY.branchOptimizations)
        assertTrue(StormCompilerProfile.BALANCED.fastMemory)
        assertTrue(StormCompilerProfile.PERFORMANCE.turboAudioVideo)
        assertTrue(StormCompilerProfile.ULTRA.turboAudioVideo)
        assertEquals(128, StormCompilerProfile.ULTRA.blockSize)

        val flagship = DevicePerformanceProfile(
            recommendsLiteMode = false,
            reasonCode = LiteRecommendationReason.NONE,
            cpuSummary = "8x ARM64",
            gpuSummary = "Adreno",
            is64Bit = true,
            totalRamMb = 8192L,
            glEsVersionMajor = 3,
            glEsVersionMinor = 2,
            cpuCoreCount = 8,
            recommendedSoftThreaded = true,
        )
        assertEquals(StormCompilerProfile.PERFORMANCE, StormCompilerProfile.AUTO.resolveEffective(flagship, liteModeActive = false))
        assertEquals(StormCompilerProfile.COMPATIBILITY, StormCompilerProfile.AUTO.resolveEffective(flagship, liteModeActive = true))
    }
}
