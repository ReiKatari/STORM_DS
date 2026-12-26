package me.magnum.melonds.impl

import android.app.ActivityManager
import android.content.Context
import android.content.SharedPreferences
import android.content.SharedPreferences.OnSharedPreferenceChangeListener
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream
import me.magnum.melonds.MelonEmulator
import me.magnum.melonds.common.retroarch.RetroArchShaderPreset
import me.magnum.melonds.common.retroarch.RetroArchShaderRootResolver
import me.magnum.melonds.domain.model.RetroArchShaderSource
import me.magnum.melonds.impl.vulkan.VulkanCompatibilityDatabase
import me.magnum.melonds.common.uridelegates.UriHandler
import me.magnum.melonds.domain.model.AppOrientation
import me.magnum.melonds.domain.model.AudioBitrate
import me.magnum.melonds.domain.model.AudioInterpolation
import me.magnum.melonds.domain.model.AudioLatency
import me.magnum.melonds.domain.model.ConsoleType
import me.magnum.melonds.domain.model.ControllerConfiguration
import me.magnum.melonds.domain.model.DSiProfile
import me.magnum.melonds.domain.model.DSiProfileSettings
import me.magnum.melonds.domain.model.DevicePerformanceProfile
import me.magnum.melonds.domain.model.DldiSdCardConfiguration
import me.magnum.melonds.domain.model.DualScreenPreset
import me.magnum.melonds.domain.model.EmulatorConfiguration
import me.magnum.melonds.domain.model.PerformanceMode
import me.magnum.melonds.utils.getFloatCompat
import me.magnum.melonds.domain.model.ExternalDisplayMode
import me.magnum.melonds.domain.model.FirmwareConfiguration
import me.magnum.melonds.domain.model.FpsCounterPosition
import me.magnum.melonds.domain.model.FrameskipConfiguration
import me.magnum.melonds.domain.model.FrameskipMode
import me.magnum.melonds.domain.model.MacAddress
import me.magnum.melonds.domain.model.MicSource
import me.magnum.melonds.domain.model.RendererConfiguration
import me.magnum.melonds.domain.model.RetroArchShaderConfiguration
import me.magnum.melonds.domain.model.RetroArchShaderSourceResolution
import me.magnum.melonds.domain.model.RomIconFiltering
import me.magnum.melonds.domain.model.RomViewMode
import me.magnum.melonds.domain.model.SaveStateLocation
import me.magnum.melonds.domain.model.ScreenAlignment
import me.magnum.melonds.domain.model.SizeUnit
import me.magnum.melonds.domain.model.SortingMode
import me.magnum.melonds.domain.model.SortingOrder
import me.magnum.melonds.domain.model.StormCompilerProfile
import me.magnum.melonds.domain.model.VideoFiltering
import me.magnum.melonds.domain.model.VideoRenderer
import me.magnum.melonds.domain.model.VulkanPipelineProfile
import me.magnum.melonds.domain.model.resolveThreadedRendering
import me.magnum.melonds.domain.model.VulkanDriverConfiguration
import me.magnum.melonds.domain.model.VulkanDriverInfo
import me.magnum.melonds.domain.model.VulkanDriverMode
import me.magnum.melonds.domain.model.camera.DSiCameraSourceType
import me.magnum.melonds.domain.model.input.FastForwardMode
import me.magnum.melonds.domain.model.input.SoftInputBehaviour
import me.magnum.melonds.domain.model.layout.LayoutConfiguration
import me.magnum.melonds.domain.model.rom.Rom
import me.magnum.melonds.domain.model.rom.config.RomConfig
import me.magnum.melonds.domain.model.retroachievements.RetroAchievementsOfflineBackend
import me.magnum.melonds.domain.repositories.SettingsRepository
import me.magnum.melonds.impl.compat.GameCompatibilityManager
import me.magnum.melonds.impl.dtos.input.ControllerConfigurationDto
import me.magnum.melonds.impl.input.ControllerConfigurationFactory
import me.magnum.melonds.ui.Theme
import me.magnum.melonds.utils.EnhancementCompatibility
import me.magnum.melonds.utils.enumValueOfIgnoreCase
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import kotlin.math.pow
import kotlin.jvm.Volatile

class SharedPreferencesSettingsRepository(
    private val context: Context,
    private val preferences: SharedPreferences,
    private val controllerConfigurationFactory: ControllerConfigurationFactory,
    private val json: Json,
    private val uriHandler: UriHandler,
    preferencesCoroutineScope: CoroutineScope,
    private val settingsBackupManager: SettingsBackupManager,
    private val retroArchShaderLibraryManager: RetroArchShaderLibraryManager,
) : SettingsRepository, OnSharedPreferenceChangeListener {

    private sealed interface ResolvedShaderRoot {
        data class Saf(val uri: Uri) : ResolvedShaderRoot
        data class Local(val dir: File) : ResolvedShaderRoot
    }

    companion object {
        private const val TAG = "SPSettingsRepository"
        private const val CONTROLLER_CONFIG_FILE = "controller_config.json"
        private const val KEY_EXTERNAL_DISPLAY_MODE = "external_display_mode"
        private const val KEY_DUAL_SCREEN_PRESET = "dual_screen_preset"
        private const val KEY_DUAL_SCREEN_INTEGER_SCALE = "dual_screen_integer_scale"
        private const val KEY_DUAL_SCREEN_INTERNAL_FILL = "dual_screen_internal_fill_height"
        private const val KEY_DUAL_SCREEN_EXTERNAL_FILL = "dual_screen_external_fill_height"
        private const val KEY_DUAL_SCREEN_INTERNAL_FILL_WIDTH = "dual_screen_internal_fill_width"
        private const val KEY_DUAL_SCREEN_EXTERNAL_FILL_WIDTH = "dual_screen_external_fill_width"
        private const val KEY_DUAL_SCREEN_INTERNAL_VERTICAL_ALIGNMENT = "dual_screen_internal_vertical_alignment"
        private const val KEY_DUAL_SCREEN_EXTERNAL_VERTICAL_ALIGNMENT = "dual_screen_external_vertical_alignment"
        private const val GLES_3_2 = 0x30002
        private const val BIOS_INDEX_CACHE_TTL_MS = 10_000L
        private const val KEY_MIGRATION_FRAMESKIP_DEFAULT_OFF_886 = "pref_migration_frameskip_default_off_886"

        internal fun migrateFrameskipDefaultToOffIfNeeded(preferences: SharedPreferences) {
            if (!preferences.getBoolean(KEY_MIGRATION_FRAMESKIP_DEFAULT_OFF_886, false)) {
                val editor = preferences.edit()
                    .putBoolean(KEY_MIGRATION_FRAMESKIP_DEFAULT_OFF_886, true)
                if (preferences.getString("frameskip_mode", null) == FrameskipMode.AUTO.preferenceValue) {
                    editor.putString("frameskip_mode", FrameskipMode.OFF.preferenceValue)
                }
                editor.apply()
            }
        }

        fun resolveDefaultFirmwareLanguage(preferences: SharedPreferences): Int {
            val appLanguage = preferences.getString("app_language", "default") ?: "default"
            val effectiveAppLang = if (appLanguage == "default") {
                java.util.Locale.getDefault().language.lowercase()
            } else {
                appLanguage.lowercase()
            }
            return when {
                effectiveAppLang.startsWith("ja") -> 0
                effectiveAppLang.startsWith("fr") -> 2
                effectiveAppLang.startsWith("de") -> 3
                effectiveAppLang.startsWith("it") -> 4
                effectiveAppLang.startsWith("es") -> 5
                else -> 1
            }
        }
        private val EmptyRetroArchShaderConfiguration = RetroArchShaderConfiguration(
            presetPath = null,
            sourceResolution = RetroArchShaderSourceResolution.VULKAN_IR,
            passCount = 0,
            sourceBytes = 0,
            parameterOverrides = emptyMap(),
            clearHistory = false,
        )
    }

    private inline fun <reified T> getEnumPreference(key: String, default: T): T where T : Enum<T> {
        val value = preferences.getString(key, default.name.lowercase()) ?: return default
        return runCatching { enumValueOfIgnoreCase<T>(value) }
            .onFailure { Log.w(TAG, "Invalid enum preference $key=$value; using ${default.name}") }
            .getOrDefault(default)
    }

    private fun getTreeDocument(uri: Uri?, key: String): DocumentFile? {
        if (uri == null) {
            return null
        }

        return runCatching {
            if (uri.scheme == "file") {
                val path = uri.path ?: return null
                val file = File(path)
                if (file.exists() && file.isDirectory) DocumentFile.fromFile(file) else null
            } else {
                DocumentFile.fromTreeUri(context, uri)
            }
        }.onFailure { Log.w(TAG, "Could not access restored tree preference $key=$uri", it) }
        .getOrNull()
    }

    private fun getFileUri(document: DocumentFile?, fileName: String): Uri? {
        if (document == null) {
            return null
        }

        return runCatching { document.findFile(fileName)?.uri }
            .onFailure { Log.w(TAG, "Could not access restored file $fileName", it) }
            .getOrNull()
    }

    private val biosDirectoryIndexCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, Map<String, Uri>>>()

    private fun getBiosDirectoryFileIndex(dirUri: Uri?, treeDoc: DocumentFile?): Map<String, Uri> {
        val now = android.os.SystemClock.elapsedRealtime()
        val cacheKey = when {
            dirUri != null -> dirUri.toString()
            treeDoc != null -> treeDoc.uri.toString()
            else -> return emptyMap()
        }
        biosDirectoryIndexCache[cacheKey]?.let { (ts, cached) ->
            if (now - ts < BIOS_INDEX_CACHE_TTL_MS) {
                return cached
            }
        }

        val index = LinkedHashMap<String, Uri>()
        if (dirUri != null && (dirUri.scheme == "file" || dirUri.scheme == null)) {
            val path = dirUri.path ?: dirUri.toString().removePrefix("file://")
            val dir = File(path)
            if (dir.exists() && dir.isDirectory) {
                dir.listFiles()?.forEach { f ->
                    if (f.isFile && f.length() > 0) {
                        index.putIfAbsent(f.name.lowercase(), Uri.fromFile(f))
                    }
                }
            }
        } else if (treeDoc != null && treeDoc.isDirectory) {
            runCatching { treeDoc.listFiles() }.getOrNull()?.forEach { doc ->
                val name = doc.name
                if (!name.isNullOrBlank() && doc.isFile) {
                    index.putIfAbsent(name.lowercase(), doc.uri)
                }
            }
        }

        biosDirectoryIndexCache[cacheKey] = now to index
        return index
    }

    private fun lookupBiosInIndex(index: Map<String, Uri>, vararg names: String): Uri? {
        for (name in names) {
            index[name.lowercase()]?.let { return it }
        }
        return null
    }

    private fun getFallbackBiosFilesIndex(): Map<String, Uri> {
        val cacheKey = "__fallback_bios__"
        val now = android.os.SystemClock.elapsedRealtime()
        biosDirectoryIndexCache[cacheKey]?.let { (ts, cached) ->
            if (now - ts < BIOS_INDEX_CACHE_TTL_MS) {
                return cached
            }
        }
        val index = LinkedHashMap<String, Uri>()
        val extStorage = android.os.Environment.getExternalStorageDirectory()
        listOf(
            File(extStorage, "STORM DS/bios/dsi"),
            File(extStorage, "STORM DS/bios/ds"),
            File(extStorage, "STORM DS/bios"),
        ).forEach { dir ->
            if (dir.exists() && dir.isDirectory) {
                dir.listFiles()?.forEach { f ->
                    if (f.isFile && f.length() > 0) {
                        index.putIfAbsent(f.name.lowercase(), Uri.fromFile(f))
                    }
                }
            }
        }
        biosDirectoryIndexCache[cacheKey] = now to index
        return index
    }

    private fun resolveBiosFileUri(dirUri: Uri?, treeDoc: DocumentFile?, vararg names: String): Uri? {
        val primaryIndex = getBiosDirectoryFileIndex(dirUri, treeDoc)
        lookupBiosInIndex(primaryIndex, *names)?.let { return it }

        val fallbackIndex = getFallbackBiosFilesIndex()
        return lookupBiosInIndex(fallbackIndex, *names)
    }

    @OptIn(ExperimentalSerializationApi::class)
    private val controllerConfiguration by lazy {
        val initialConfiguration = try {
            val rootSettingsDir = File(android.os.Environment.getExternalStorageDirectory(), "STORM DS/settings")
            val storageConfig = File(rootSettingsDir, CONTROLLER_CONFIG_FILE)
            val configFile = if (storageConfig.exists() && storageConfig.length() > 0) storageConfig else File(context.filesDir, CONTROLLER_CONFIG_FILE)
            configFile.inputStream().use {
                val loadedConfiguration = json.decodeFromStream<ControllerConfigurationDto>(it)
                loadedConfiguration.toControllerConfiguration()
            }
        } catch (_: Exception) {
            controllerConfigurationFactory.buildDefaultControllerConfiguration()
        }

        MutableStateFlow(initialConfiguration)
    }
    private val preferenceSharedFlows = mutableMapOf<String, MutableSharedFlow<Unit>>()
    private val driverListLock = Any()
    private val renderConfigurationFlow: SharedFlow<RendererConfiguration>
    @Volatile private var cachedRetroArchShaderRoot: String? = null
    @Volatile private var cachedRetroArchShaderImportKey: String? = null
    // Active ROM identity used to resolve per-game Vulkan compatibility profiles (see setActiveRomContext).
    @Volatile private var activeGameCode: String? = null
    @Volatile private var activeRomName: String? = null
    @Volatile private var activeRomFileName: String? = null
    private data class RetroArchPresetReferences(
        val shaders: List<String>,
        val textures: List<String>,
        val references: List<String> = emptyList(),
    )
    private data class CoreRenderConfigurationInputs(
        val renderer: VideoRenderer,
        val filtering: VideoFiltering,
        val threadedRenderingEnabled: Boolean,
        val resolutionScaling: Int,
        val vulkanPipelineProfile: VulkanPipelineProfile,
        val rendererDebugToolsEnabled: Boolean,
        val rendererDebugBgObjEnabled: Boolean,
        val rendererDebugLatchTraceEnabled: Boolean,
    )
    private data class CoverageFixConfigurationInputs(
        val enabled: Boolean,
        val coveragePx: Float,
        val depthBias: Float,
        val applyRepeat: Boolean,
        val applyClamp: Boolean,
        val debugClearMagenta: Boolean,
    )
    private data class RenderConfigurationInputs(
        val core: CoreRenderConfigurationInputs,
        val coverageFix: CoverageFixConfigurationInputs,
    )

    @Volatile
    private var isSyncingDsiProfilePref = false
    @Volatile
    private var isSyncingLiteModePreferences = false

    init {
        migrateFrameskipDefaultToOffIfNeeded(preferences)
        syncLiteModePreferencesIfNeeded()
        preferences.registerOnSharedPreferenceChangeListener(this)
        setDefaultThemeIfRequired()
        setDefaultMacAddressIfRequired()
        migrateDsiProfileIfRequired()
        if (!preferences.contains("enable_storm_compiler") && preferences.contains("enable_jit")) {
            val oldJit = preferences.getBoolean("enable_jit", true)
            preferences.edit().putBoolean("enable_storm_compiler", oldJit).apply()
        }
        if (!preferences.contains("storm_compiler_profile") && preferences.contains("storm_compiler_block_size")) {
            val legacyBlock = preferences.getString("storm_compiler_block_size", null)
            val migrated = StormCompilerProfile.migrateLegacyBlockSize(legacyBlock) ?: StormCompilerProfile.AUTO
            preferences.edit().putString("storm_compiler_profile", migrated.prefValue).apply()
        }

        val coreRenderInputsFlow = combine(
            combine(
                getVideoRenderer(),
                getVideoFiltering(),
                isThreadedRenderingEnabled(),
                getVideoInternalResolutionScaling(),
                isVulkanFastPathEnabled(),
            ) { renderer, filtering, threadedRenderingEnabled, resolutionScaling, vulkanFastPathEnabled ->
                CoreRenderConfigurationInputs(
                    renderer,
                    filtering,
                    threadedRenderingEnabled,
                    resolutionScaling,
                    VulkanPipelineProfile.fromFastPathPreference(vulkanFastPathEnabled),
                    rendererDebugToolsEnabled = false,
                    rendererDebugBgObjEnabled = false,
                    rendererDebugLatchTraceEnabled = false,
                )
            },
            isRendererDebugToolsEnabled(),
        ) { coreInputs, rendererDebugToolsEnabled ->
            coreInputs.copy(rendererDebugToolsEnabled = rendererDebugToolsEnabled)
        }

        val coreWithBgObjFlow = combine(
            coreRenderInputsFlow,
            isRendererDebugBgObjEnabled(),
        ) { coreInputs, rendererDebugBgObjEnabled ->
            coreInputs.copy(rendererDebugBgObjEnabled = rendererDebugBgObjEnabled)
        }

        val fullCoreRenderInputsFlow = combine(
            coreWithBgObjFlow,
            isRendererDebugLatchTraceEnabled(),
        ) { coreInputs, rendererDebugLatchTraceEnabled ->
            coreInputs.copy(rendererDebugLatchTraceEnabled = rendererDebugLatchTraceEnabled)
        }

        val coverageFixInputsFlow = combine(
            combine(
                isConservativeCoverageEnabled(),
                getConservativeCoveragePx(),
                getConservativeCoverageDepthBias(),
                isConservativeCoverageApplyRepeatEnabled(),
                isConservativeCoverageApplyClampEnabled(),
            ) { enabled, coveragePx, depthBias, applyRepeat, applyClamp ->
                CoverageFixConfigurationInputs(
                    enabled,
                    coveragePx,
                    depthBias,
                    applyRepeat,
                    applyClamp,
                    debugClearMagenta = false,
                )
            },
            isDebug3dClearMagentaEnabled(),
        ) { inputs, debugClearMagenta ->
            inputs.copy(debugClearMagenta = debugClearMagenta)
        }

        val renderInputsFlow = combine(fullCoreRenderInputsFlow, coverageFixInputsFlow) { core, coverageFix ->
            RenderConfigurationInputs(core, coverageFix)
        }

        renderConfigurationFlow = combine(
            renderInputsFlow,
            observeRetroArchShaderConfiguration(),
            observeAiUpscaleEnabled(),
            GameCompatibilityManager.profileVersionFlow,
        ) { renderInputs, retroArchShader, aiEnabled, _ ->
            val safeProfile = GameCompatibilityManager.getEffectiveProfile(
                context = context,
                gameCode = activeGameCode,
                romName = activeRomName,
                fileName = activeRomFileName,
            )
            val forcedRenderer = safeProfile?.forcedRenderer?.let { forced ->
                sanitizeVideoRenderer(forced, fallback = resolveSupportedFallbackVideoRenderer())
            }
            val effectiveRenderer = if (forcedRenderer != null) {
                GameCompatibilityManager.pickSaferRenderer(renderInputs.core.renderer, forcedRenderer)
            } else if (renderInputs.core.renderer == VideoRenderer.VULKAN && isVulkanRendererSupported()) {
                VideoRenderer.VULKAN
            } else {
                renderInputs.core.renderer
            }
            val requestedFiltering = when {
                safeProfile?.safeVisuals == true -> VideoFiltering.NONE
                aiEnabled && !preferences.contains("video_filtering") -> VideoFiltering.AI_UPSCALE
                else -> renderInputs.core.filtering
            }
            val effectiveFiltering = when {
                safeProfile?.safeVisuals == true -> VideoFiltering.NONE
                !requestedFiltering.isSupportedByRenderer(effectiveRenderer) -> VideoFiltering.NONE
                requestedFiltering == VideoFiltering.RETROARCH &&
                    retroArchShader.presetPath.isNullOrBlank() -> if (aiEnabled) VideoFiltering.AI_UPSCALE else VideoFiltering.NONE
                else -> requestedFiltering
            }
            val effectiveThreadedRendering = resolveThreadedRendering(
                effectiveRenderer,
                renderInputs.core.threadedRenderingEnabled,
            )
            val effectiveResolutionScaling = if (safeProfile?.safeVisuals == true) 1 else renderInputs.core.resolutionScaling
            val coverageFixEnabled = (effectiveRenderer == VideoRenderer.OPENGL || effectiveRenderer == VideoRenderer.VULKAN) &&
                renderInputs.coverageFix.enabled &&
                safeProfile?.safeVisuals != true
            val resolved = RendererConfiguration(
                effectiveRenderer,
                effectiveFiltering,
                effectiveThreadedRendering,
                if (effectiveRenderer == VideoRenderer.VULKAN) {
                    renderInputs.core.vulkanPipelineProfile
                } else {
                    VulkanPipelineProfile.COMPATIBILITY
                },
                effectiveResolutionScaling,
                renderInputs.core.rendererDebugToolsEnabled,
                renderInputs.core.rendererDebugBgObjEnabled,
                renderInputs.core.rendererDebugLatchTraceEnabled,
                coverageFixEnabled,
                renderInputs.coverageFix.coveragePx,
                renderInputs.coverageFix.depthBias,
                renderInputs.coverageFix.applyRepeat,
                renderInputs.coverageFix.applyClamp,
                renderInputs.coverageFix.debugClearMagenta,
                if (effectiveFiltering == VideoFiltering.RETROARCH) retroArchShader else EmptyRetroArchShaderConfiguration,
            )
            if (isLiteModeActive()) buildLiteRendererConfiguration(resolved) else resolved
        }.conflate().shareIn(preferencesCoroutineScope, SharingStarted.Lazily, replay = 1)
    }

    private fun setDefaultThemeIfRequired() {
        if (preferences.getString("theme", null) != null)
            return

        preferences.edit {
            putString("theme", "dark")
        }
    }

    private fun setDefaultMacAddressIfRequired() {
        if (preferences.getString("internal_mac_address", null) != null) {
            return
        }

        val macAddress = MacAddress.randomDsAddress()
        preferences.edit {
            putString("internal_mac_address", macAddress.toString())
        }
    }

    private fun getWfcDnsServerIp(): String {
        return when (preferences.getString("system_wfc_server", "none")) {
            "wiimmfi" -> "167.235.229.36"
            "altwfc" -> "172.104.88.237"
            "kaeru" -> "178.62.43.212"
            "custom" -> preferences.getString("system_wfc_custom_dns", "178.62.43.212")?.trim() ?: "178.62.43.212"
            else -> ""
        }
    }

    override suspend fun getEmulatorConfiguration(dsiProfile: DSiProfile?): EmulatorConfiguration {
        val consoleType = getDefaultConsoleType()
        val useCustomBios = useCustomBios()
        val dsBiosDirUri = getDsBiosDirectory()
        val dsiBiosDirUri = dsiProfile?.directoryUri?.toUri() ?: getDsiBiosDirectory()

        if ((consoleType == ConsoleType.DS && useCustomBios && dsBiosDirUri == null) || (consoleType == ConsoleType.DSi && (dsBiosDirUri == null || dsiBiosDirUri == null))) {
            Log.w(TAG, "BIOS directory preference is incomplete; load will fail gracefully if custom BIOS is required")
        }

        val dsDirDocument = getTreeDocument(dsBiosDirUri, "bios_dir")
        val dsiDirDocument = getTreeDocument(dsiBiosDirUri, "dsi_bios_dir")

        val stormDsBase = getEmulatorBaseDirectory()
        val stormDsDsDir = File(stormDsBase, "bios/ds")
        val stormDsDsiDir = File(stormDsBase, "bios/dsi")
        val stormDsBiosDir = File(stormDsBase, "bios")

        val dsBios7 = resolveBiosFileUri(dsBiosDirUri, dsDirDocument, "bios7.bin", "ds_bios7.bin", "arm7.bin", "bios7_ds.bin")
            ?: resolveBiosFileUri(dsiBiosDirUri, dsiDirDocument, "bios7.bin", "ds_bios7.bin", "arm7.bin")

        val dsBios9 = resolveBiosFileUri(dsBiosDirUri, dsDirDocument, "bios9.bin", "ds_bios9.bin", "arm9.bin", "bios9_ds.bin")
            ?: resolveBiosFileUri(dsiBiosDirUri, dsiDirDocument, "bios9.bin", "ds_bios9.bin", "arm9.bin")

        val dsFirmware = resolveBiosFileUri(dsBiosDirUri, dsDirDocument, "firmware.bin", "ds_firmware.bin", "firmware_ds.bin")
            ?: resolveBiosFileUri(dsiBiosDirUri, dsiDirDocument, "firmware.bin", "ds_firmware.bin")

        val dsiBios7 = resolveBiosFileUri(dsiBiosDirUri, dsiDirDocument, "bios7i.bin", "dsi_bios7.bin", "bios7.bin", "arm7i.bin", "dsi_arm7.bin")
            ?: resolveBiosFileUri(dsBiosDirUri, dsDirDocument, "bios7i.bin", "dsi_bios7.bin", "bios7.bin", "arm7i.bin")

        val dsiBios9 = resolveBiosFileUri(dsiBiosDirUri, dsiDirDocument, "bios9i.bin", "dsi_bios9.bin", "bios9.bin", "arm9i.bin", "dsi_arm9.bin")
            ?: resolveBiosFileUri(dsBiosDirUri, dsDirDocument, "bios9i.bin", "dsi_bios9.bin", "bios9.bin", "arm9i.bin")

        val dsiFirmware = resolveBiosFileUri(dsiBiosDirUri, dsiDirDocument, "dsi_firmware.bin", "firmware.bin", "firmware_dsi.bin", "dsi_bios.bin")
            ?: resolveBiosFileUri(dsBiosDirUri, dsDirDocument, "dsi_firmware.bin", "firmware.bin", "firmware_dsi.bin")

        val dsiNand = if (dsiProfile != null) {
            val profileDirIndex = getBiosDirectoryFileIndex(dsiBiosDirUri, dsiDirDocument)
            lookupBiosInIndex(profileDirIndex, "dsi_nand.bin", "nand.bin", "nand_dsi.bin")
                ?: resolveBiosFileUri(dsiBiosDirUri, dsiDirDocument, "dsi_nand.bin", "nand.bin", "nand_dsi.bin")
                ?: resolveBiosFileUri(dsBiosDirUri, dsDirDocument, "dsi_nand.bin", "nand.bin", "nand_dsi.bin")
        } else {
            resolveBiosFileUri(dsiBiosDirUri, dsiDirDocument, "dsi_nand.bin", "nand.bin", "nand_dsi.bin")
                ?: resolveBiosFileUri(dsBiosDirUri, dsDirDocument, "dsi_nand.bin", "nand.bin", "nand_dsi.bin")
        }

        val isDsi = consoleType == ConsoleType.DSi
        val sdEnabled = if (isDsi) isDsiSdCardEnabled() else isDldiSdCardEnabled()
        val sdDirectory = if (isDsi) getDsiSdCardDirectory() else getDldiSdCardDirectory()
        val sdSize = if (isDsi) getDsiSdCardImageSize() else getDldiSdCardImageSize()
        val syncFolder = if (isDsi) {
            val dsiSync = File(stormDsBase, "bios/dsi/sync")
            if (dsiSync.parentFile?.exists() == true) dsiSync.apply { mkdirs() } else null
        } else {
            File(stormDsBase, "dldi/sync").apply { mkdirs() }
        }

        val sdCardImage = if (isDsi) {
            listOf(
                File(stormDsBase, "bios/dsi/sd_card.bin"),
                File(stormDsBase, "bios/dsi/sd.bin"),
                File(stormDsBase, "bios/sd_card.bin"),
                File(stormDsBase, "bios/sd.bin"),
                File(stormDsBase, "sd_card.bin"),
                File(stormDsBase, "dldi/dsi_sd.img"),
                File(stormDsBase, "dldi/dldi_sd.img"),
            ).firstOrNull { it.exists() && it.length() >= 512 }?.absolutePath ?: File(stormDsBase, "bios/dsi/sd.bin").absolutePath
        } else {
            listOf(
                File(stormDsBase, "dldi/dldi_sd.img"),
                File(stormDsBase, "bios/ds/sd_card.bin"),
                File(stormDsBase, "bios/ds/sd.bin"),
                File(stormDsBase, "bios/sd_card.bin"),
                File(stormDsBase, "bios/sd.bin"),
                File(stormDsBase, "sd_card.bin"),
            ).firstOrNull { it.exists() && it.length() >= 512 }?.absolutePath ?: File(stormDsBase, "dldi/dldi_sd.img").absolutePath
        }

        applyActiveRomVulkanRuntimeControls()

        val selectedCompilerProfile = getStormCompilerProfile()
        val effectiveCompilerProfile = getEffectiveStormCompilerProfile()
        val baseConfiguration = EmulatorConfiguration(
            useCustomBios = useCustomBios(),
            showBootScreen = showBootScreen(),
            dsBios7Uri = dsBios7,
            dsBios9Uri = dsBios9,
            dsFirmwareUri = dsFirmware,
            dsiBios7Uri = dsiBios7,
            dsiBios9Uri = dsiBios9,
            dsiFirmwareUri = dsiFirmware,
            dsiNandUri = dsiNand,
            internalDirectory = File(stormDsBase, "system").apply { mkdirs() }.absolutePath,
            fastForwardSpeedMultiplier = getFastForwardSpeedMultiplier(),
            frameLimitSpeedMultiplier = getFrameLimitSpeedMultiplier(),
            frameskipMode = getFrameskipConfiguration().mode.nativeValue,
            frameskipManualValue = getFrameskipConfiguration().manualValue,
            vulkanDrsEnabled = isVulkanDrsActive(),
            rewindEnabled = isRewindEnabled(),
            rewindPeriodSeconds = getRewindPeriod(),
            rewindWindowSeconds = getRewindWindow(),
            useJit = isJitEnabled(),
            stormCompilerBlockSize = effectiveCompilerProfile.blockSize,
            hgEngineFixEnabled = false,
            consoleType = consoleType,
            soundEnabled = isSoundEnabled(),
            audioInterpolation = getAudioInterpolation(),
            audioBitrate = getAudioBitrate(),
            volume = getVolume(),
            audioLatency = getAudioLatency(),
            micSource = getMicSource(),
            micGain = getMicGain(),
            firmwareConfiguration = getFirmwareConfiguration(),
            rendererConfiguration = renderConfigurationFlow.first(),
            dldiSdCardConfiguration = DldiSdCardConfiguration(
                enabled = sdEnabled,
                imagePath = sdCardImage,
                imageSize = sdSize,
                folderSync = sdEnabled && sdDirectory != null,
                folderPath = syncFolder?.absolutePath,
            ),
            dsiWareAutoloadTitleId = 0L,
            arm9OverclockMultiplier = getArm9Overclock(),
            enable3dWidescreen = is3dWidescreenEnabled(),
            enable60FpsPatch = is60FpsPatchEnabled(),
            audioSoftLimiterEnabled = preferences.getBoolean("audio_soft_limiter_enabled", true),
            audioBassBoostEnabled = preferences.getBoolean("audio_bass_boost_enabled", false),
            audioBassBoostStrength = preferences.getInt("audio_bass_boost_strength", 5),
            audioSpatialAudioEnabled = preferences.getBoolean("audio_spatial_audio_enabled", false),
            audioReverbEnabled = preferences.getBoolean("audio_reverb_enabled", false),
            wfcDnsServerIp = getWfcDnsServerIp(),
            lowLatencyEnabled = preferences.getBoolean("video_low_latency", false),
            liteModeEnabled = false,
            stormCompilerProfile = selectedCompilerProfile.prefValue,
            compilerLiteralOptimizations = effectiveCompilerProfile.literalOptimizations,
            compilerBranchOptimizations = effectiveCompilerProfile.branchOptimizations,
            compilerFastMemory = effectiveCompilerProfile.fastMemory,
            compilerTurboAudioVideo = effectiveCompilerProfile.turboAudioVideo,
            audioStereoPanorama = getAudioStereoPanorama(),
        )
        return applyLiteOverlayIfNeeded(baseConfiguration)
    }

    override suspend fun getEmulatorConfiguration(romConfig: RomConfig, dsiProfile: DSiProfile?): EmulatorConfiguration {
        val effectiveRomName = romConfig.customName ?: activeRomName
        val safeProfile = GameCompatibilityManager.getEffectiveProfile(
            context = context,
            gameCode = activeGameCode,
            romName = effectiveRomName,
            fileName = activeRomFileName,
        )
        val globalConfiguration = getEmulatorConfiguration(dsiProfile)
        applyVulkanRuntimeControls(
            gameCode = activeGameCode,
            romName = effectiveRomName,
            fileName = activeRomFileName,
        )
        val widescreenAllowed = safeProfile?.safeVisuals != true &&
            EnhancementCompatibility.canUseEnhancements(activeGameCode, effectiveRomName)
        val fpsPatchAllowed = safeProfile?.safeVisuals != true &&
            (activeGameCode.isNullOrBlank() && effectiveRomName.isNullOrBlank() ||
                EnhancementCompatibility.supports60FpsUnlock(activeGameCode.orEmpty(), effectiveRomName.orEmpty()))
        val romRendererConfig = buildRomRendererConfiguration(
            baseConfiguration = globalConfiguration.rendererConfiguration,
            romConfig = romConfig,
            root = observeRetroArchShaderRootLocation().first(),
            globalPresetRelativePath = observeRetroArchShaderPreset().first(),
            globalParameterText = observeRetroArchShaderParameterText().first(),
        )
        val effectiveDrsActive = isVulkanDrsEnabled() && romRendererConfig.renderer == VideoRenderer.VULKAN
        val effectiveFrameskipMode = if (effectiveDrsActive) {
            FrameskipMode.OFF.nativeValue
        } else {
            getFrameskipMode().nativeValue
        }
        val romConfiguration = globalConfiguration.copy(
            frameskipMode = effectiveFrameskipMode,
            frameskipManualValue = getFrameskipManualValue(),
            vulkanDrsEnabled = effectiveDrsActive,
            useJit = if (safeProfile?.disableJit == true) false else globalConfiguration.useJit,
            enable3dWidescreen = globalConfiguration.enable3dWidescreen && widescreenAllowed,
            enable60FpsPatch = globalConfiguration.enable60FpsPatch && fpsPatchAllowed,
            rendererConfiguration = romRendererConfig,
        )
        return applyLiteOverlayIfNeeded(romConfiguration)
    }

    override fun getTheme(): Theme {
        return getEnumPreference("theme", Theme.DARK)
    }

    override fun getAppOrientation(): AppOrientation {
        return AppOrientation.fromPrefValue(
            preferences.getString(
                me.magnum.melonds.ui.theme.AppOrientationManager.PREF_KEY,
                AppOrientation.AUTO.prefValue,
            )
        )
    }

    override fun getFastForwardSpeedMultiplier(): Float {
        val speedMultiplierPreference = preferences.getString("fast_forward_speed_multiplier", "-1")!!
        return speedMultiplierPreference.toFloatOrNull() ?: -1.0f
    }

    override fun getFastForwardMode(): FastForwardMode {
        return FastForwardMode.fromPreferenceValue(
            preferences.getString("input_fast_forward_mode", FastForwardMode.TOGGLE.prefValue)
        )
    }

    override fun getFrameLimitSpeedMultiplier(): Float {
        val speedMultiplierPreference = preferences.getString("frame_limit_speed_multiplier", "1")!!
        return speedMultiplierPreference.toFloatOrNull()?.coerceIn(0.25f, 1.0f) ?: 1.0f
    }

    override fun isMuteOnFastForwardEnabled(): Boolean {
        return preferences.getBoolean("audio_mute_on_fast_forward", true)
    }

    override fun isDrsEnabled(): Boolean {
        return isVulkanDrsEnabled()
    }

    private fun getFrameskipMode(): FrameskipMode {
        return FrameskipMode.fromPreferenceValue(
            preferences.getString("frameskip_mode", FrameskipMode.OFF.preferenceValue)
        )
    }

    private fun getFrameskipManualValue(): Int {
        val value = preferences.getString("frameskip_manual_value", "1")?.toIntOrNull() ?: 1
        return value.coerceIn(FrameskipConfiguration.MANUAL_VALUE_MIN, FrameskipConfiguration.MANUAL_VALUE_MAX)
    }

    override fun getFrameskipConfiguration(): FrameskipConfiguration {
        if (isVulkanDrsActive()) {
            return FrameskipConfiguration(FrameskipMode.OFF, getFrameskipManualValue())
        }
        return FrameskipConfiguration(getFrameskipMode(), getFrameskipManualValue())
    }

    override fun observeFrameskipConfiguration(): Flow<FrameskipConfiguration> {
        return combine(
            getOrCreatePreferenceSharedFlow("frameskip_mode") { getFrameskipMode() },
            getOrCreatePreferenceSharedFlow("frameskip_manual_value") { getFrameskipManualValue() },
            observeVulkanDrsEnabled(),
            getVideoRenderer(),
        ) { _, _, _, _ -> getFrameskipConfiguration() }
    }

    override fun isVulkanDrsEnabled(): Boolean {
        return if (preferences.contains("video_vulkan_drs")) {
            preferences.getBoolean("video_vulkan_drs", false)
        } else {
            preferences.getBoolean("video_drs_enabled", false)
        }
    }

    override fun observeVulkanDrsEnabled(): Flow<Boolean> {
        return getOrCreatePreferenceSharedFlow("video_vulkan_drs") { isVulkanDrsEnabled() }
    }

    override fun isVulkanDrsActive(): Boolean {
        return isVulkanDrsEnabled() && getCurrentVideoRenderer() == VideoRenderer.VULKAN
    }

    override fun isRewindEnabled(): Boolean {
        return preferences.getBoolean("enable_rewind", false)
    }

    override fun isSustainedPerformanceModeEnabled(): Boolean {
        return preferences.getBoolean("enable_sustained_performance", false)
    }

    override fun isAppLogFileEnabled(): Boolean {
        return preferences.getBoolean("system_app_log_file_enabled", false)
    }

    override fun observeAppLogFileEnabled(): Flow<Boolean> {
        return getOrCreatePreferenceSharedFlow("system_app_log_file_enabled") {
            isAppLogFileEnabled()
        }
    }

    override fun isTouchScreenSystemGestureExclusionEnabled(): Boolean {
        return preferences.getBoolean("system_disable_touch_gestures_on_touch_screen_area", false)
    }

    override fun observeTouchScreenSystemGestureExclusionEnabled(): Flow<Boolean> {
        return getOrCreatePreferenceSharedFlow("system_disable_touch_gestures_on_touch_screen_area") {
            isTouchScreenSystemGestureExclusionEnabled()
        }
    }

    override fun shouldIgnoreDisplayCutoutInLayouts(): Boolean {
        return preferences.getBoolean("system_ignore_display_cutout_in_layouts", false)
    }

    override fun getRomSearchDirectories(): Array<Uri> {
        val dirPreference = preferences.getStringSet("rom_search_dirs", emptySet())
        val searchDirs = dirPreference?.map { it.toUri() } ?: emptyList()
        return searchDirs.toTypedArray()
    }


    override fun clearRomSearchDirectories() {
        preferences.edit {
            putStringSet("rom_search_dirs", null)
        }
    }

    override fun getRomIconFiltering(): RomIconFiltering {
        return getEnumPreference("rom_icon_filtering", RomIconFiltering.NONE)
    }

    override fun getRomCacheMaxSize(): SizeUnit {
        // Default cache size step is 3, or 1GB
        val cacheSizeStepPreference = preferences.getInt("rom_cache_max_size", 3)
        // Cache size is 128MB * (cacheSizeStepPreference ^ 2)
        return SizeUnit.MB(128) * 2.toDouble().pow(cacheSizeStepPreference).toLong()
    }

    override fun getRomViewMode(): RomViewMode {
        val viewModePreference = preferences.getString("rom_view_mode", "list") ?: "list"
        return runCatching { enumValueOfIgnoreCase<RomViewMode>(viewModePreference) }
            .getOrDefault(RomViewMode.LIST)
    }

    override fun setRomViewMode(viewMode: RomViewMode) {
        preferences.edit {
            putString("rom_view_mode", viewMode.name.lowercase())
        }
    }

    override fun observeRomViewMode(): Flow<RomViewMode> {
        return getOrCreatePreferenceSharedFlow("rom_view_mode") {
            getRomViewMode()
        }
    }

    override fun isRaCoverEnabled(): Boolean {
        return preferences.getBoolean("rom_ra_covers_enabled", false)
    }

    override fun observeRaCoverEnabled(): Flow<Boolean> {
        return getOrCreatePreferenceSharedFlow("rom_ra_covers_enabled") {
            isRaCoverEnabled()
        }
    }

    override fun isSgwDirectPlayEnabled(): Boolean {
        return preferences.getBoolean("sgw_direct_play_enabled", false)
    }

    override fun observeSgwDirectPlayEnabled(): Flow<Boolean> {
        return getOrCreatePreferenceSharedFlow("sgw_direct_play_enabled") {
            isSgwDirectPlayEnabled()
        }
    }


    override fun getDefaultConsoleType(): ConsoleType {
        return getEnumPreference("console_type", ConsoleType.DS)
    }

    override fun observeDefaultConsoleType(): Flow<ConsoleType> {
        return getOrCreatePreferenceSharedFlow("console_type") {
            getDefaultConsoleType()
        }
    }

    override fun getFirmwareConfiguration(): FirmwareConfiguration {
        val birthdayPreference = preferences.getString("firmware_settings_birthday", "01/01")!!
        val parts = birthdayPreference.split("/")
        val birthday = if (parts.size != 2) {
            Pair(1, 1)
        } else {
            val day = parts[0].toIntOrNull() ?: 1
            val month = parts[1].toIntOrNull() ?: 1
            Pair(day, month)
        }

        val useCustomBios = useCustomBios()
        var macAddress: String? = null
        val randomizeMacAddress = if (useCustomBios) {
            preferences.getBoolean("custom_randomize_mac_address", false)
        } else {
            var randomize = preferences.getBoolean("internal_randomize_mac_address", false)

            if (!randomize) {
                macAddress = preferences.getString("internal_mac_address", null)
                // If the MAC address is not defined, enable MAC address randomization
                if (macAddress == null) {
                    randomize = true
                }
            }
            randomize
        }

        val userConfiguredLang = preferences.getString("firmware_settings_language", null)?.toIntOrNull()
            ?.let { if (it in 0..5) it else 1 } // DS firmware languages supported in UI are 0-5
        val effectiveLanguage = userConfiguredLang ?: resolveDefaultFirmwareLanguage(preferences)

        return FirmwareConfiguration(
                preferences.getString("firmware_settings_nickname", "Player")!!,
                preferences.getString("firmware_settings_message", "Hello!")!!,
                effectiveLanguage,
                preferences.getInt("firmware_settings_colour", 0).coerceIn(0, 15),
                birthday.second,
                birthday.first,
                randomizeMacAddress,
                macAddress
        )
    }

    override fun useCustomBios(): Boolean {
        val dsBiosDir = getDsBiosDirectory()
        val dsiBiosDir = getDsiBiosDirectory()
        val hasAnyBios = (dsBiosDir != null && dsBiosDir.toString().isNotEmpty()) ||
            (dsiBiosDir != null && dsiBiosDir.toString().isNotEmpty())
        if (!hasAnyBios) {
            return false
        }
        return preferences.getBoolean("use_custom_bios", false)
    }

    override fun getDsiWareBootMode(): me.magnum.melonds.domain.model.dsinand.DSiWareBootMode {
        val raw = preferences.getString("dsiware_boot_mode", "autoload") ?: "autoload"
        return when (raw.lowercase()) {
            "direct" -> me.magnum.melonds.domain.model.dsinand.DSiWareBootMode.DIRECT
            "system_menu" -> me.magnum.melonds.domain.model.dsinand.DSiWareBootMode.SYSTEM_MENU
            else -> me.magnum.melonds.domain.model.dsinand.DSiWareBootMode.AUTOLOAD
        }
    }

    override fun setDsiWareBootMode(mode: me.magnum.melonds.domain.model.dsinand.DSiWareBootMode) {
        preferences.edit {
            putString("dsiware_boot_mode", when (mode) {
                me.magnum.melonds.domain.model.dsinand.DSiWareBootMode.DIRECT -> "direct"
                me.magnum.melonds.domain.model.dsinand.DSiWareBootMode.SYSTEM_MENU -> "system_menu"
                me.magnum.melonds.domain.model.dsinand.DSiWareBootMode.AUTOLOAD -> "autoload"
            })
        }
    }

    private fun hasValidBiosFiles(dir: File, isDsi: Boolean): Boolean {
        val files = dir.listFiles()?.filter { it.isFile && it.length() > 0L } ?: return false
        if (files.isEmpty()) return false
        val names = files.map { it.name.lowercase() }
        return if (isDsi) {
            names.any { it.contains("bios7") || it.contains("bios9") || it.contains("firmware") || it.contains("nand") }
        } else {
            names.any { it.contains("bios7") || it.contains("bios9") || it.contains("firmware") }
        }
    }

    override fun getDsBiosDirectory(): Uri? {
        val dirPreference = preferences.getStringSet("bios_dir", null)?.firstOrNull()
        if (dirPreference != null && !dirPreference.contains("data/user/0") && !dirPreference.contains("files/bios")) {
            val uri = dirPreference.toUri()
            if (uri.scheme == "file" || uri.scheme == null) {
                val path = uri.path ?: Uri.decode(dirPreference.removePrefix("file://"))
                val dir = File(path)
                if (dir.exists() && hasValidBiosFiles(dir, isDsi = false)) {
                    return uri
                }
            } else {
                return uri
            }
        }
        val rootBase = getEmulatorBaseDirectory()
        val rootDir = File(rootBase, "bios/ds")
        if (rootDir.exists() && hasValidBiosFiles(rootDir, isDsi = false)) {
            return Uri.fromFile(rootDir)
        }
        return null
    }

    override fun getDsiBiosDirectory(): Uri? {
        getDsiProfile()?.directoryUri?.takeIf { it.isNotBlank() }?.let { profileDir ->
            val uri = profileDir.toUri()
            if (uri.scheme == "file" || uri.scheme == null) {
                val path = uri.path ?: Uri.decode(profileDir.removePrefix("file://"))
                val dir = File(path)
                if (dir.exists() && hasValidBiosFiles(dir, isDsi = true)) {
                    return uri
                }
            } else {
                return uri
            }
        }
        val dirPreference = preferences.getStringSet("dsi_bios_dir", null)?.firstOrNull()
        if (dirPreference != null && !dirPreference.contains("data/user/0") && !dirPreference.contains("files/bios")) {
            val uri = dirPreference.toUri()
            if (uri.scheme == "file" || uri.scheme == null) {
                val path = uri.path ?: Uri.decode(dirPreference.removePrefix("file://"))
                val dir = File(path)
                if (dir.exists() && hasValidBiosFiles(dir, isDsi = true)) {
                    return uri
                }
            } else {
                return uri
            }
        }
        val rootBase = getEmulatorBaseDirectory()
        val dsiSubDir = File(rootBase, "bios/dsi")
        if (dsiSubDir.exists() && hasValidBiosFiles(dsiSubDir, isDsi = true)) {
            return Uri.fromFile(dsiSubDir)
        }
        val legacyRootDir = File(rootBase, "bios")
        if (legacyRootDir.exists() && hasValidBiosFiles(legacyRootDir, isDsi = true)) {
            return Uri.fromFile(legacyRootDir)
        }
        return null
    }

    private fun migrateDsiProfileIfRequired() {
        if (preferences.contains("dsi_profiles")) return
        val prefDirectory = preferences.getStringSet("dsi_bios_dir", null)
            ?.firstOrNull()
            ?.takeIf { !it.contains("data/user/0") && !it.contains("files/bios") }
        val directory = prefDirectory ?: run {
            val rootBase = getEmulatorBaseDirectory()
            val dsiSubDir = File(rootBase, "bios/dsi")
            val legacyRootDir = File(rootBase, "bios")
            when {
                dsiSubDir.exists() && hasValidBiosFiles(dsiSubDir, isDsi = true) -> Uri.fromFile(dsiSubDir).toString()
                legacyRootDir.exists() && hasValidBiosFiles(legacyRootDir, isDsi = true) -> Uri.fromFile(legacyRootDir).toString()
                else -> null
            }
        }
        val profile = directory?.let {
            DSiProfile(
                id = UUID.randomUUID().toString(),
                name = context.getString(me.magnum.melonds.R.string.dsi_profile_initial),
                directoryUri = it,
            )
        }
        if (profile != null) {
            writeDsiProfileSettings(DSiProfileSettings(listOf(profile), profile.id))
        }
    }

    override fun getDsiProfileSettings(): DSiProfileSettings {
        val value = preferences.getString("dsi_profiles", null) ?: return DSiProfileSettings()
        return runCatching { json.decodeFromString<DSiProfileSettings>(value) }
            .onFailure { Log.w(TAG, "Unable to read DSi profiles", it) }
            .getOrDefault(DSiProfileSettings())
    }

    override fun observeDsiProfileSettings(): Flow<DSiProfileSettings> =
        getOrCreatePreferenceSharedFlow("dsi_profiles") { getDsiProfileSettings() }

    @Synchronized
    override fun saveDsiProfile(profile: DSiProfile) {
        require(UUID.fromString(profile.id).toString() == profile.id)
        require(profile.name.isNotBlank())
        val current = getDsiProfileSettings()
        val profiles = current.profiles.toMutableList()
        val index = profiles.indexOfFirst { it.id == profile.id }
        if (index < 0) profiles.add(profile) else profiles[index] = profile
        writeDsiProfileSettings(current.copy(profiles = profiles, defaultProfileId = current.defaultProfileId ?: profile.id))
    }

    @Synchronized
    override fun removeDsiProfile(profileId: String) {
        writeDsiProfileSettings(getDsiProfileSettings().without(profileId))
    }

    @Synchronized
    override fun setDefaultDsiProfile(profileId: String?) {
        val current = getDsiProfileSettings()
        require(profileId == null || current.profiles.any { it.id == profileId })
        writeDsiProfileSettings(current.copy(defaultProfileId = profileId))
    }

    private fun writeDsiProfileSettings(settings: DSiProfileSettings) {
        preferences.edit { putString("dsi_profiles", json.encodeToString(DSiProfileSettings.serializer(), settings)) }
    }

    override fun clearBiosDirectories() {
        isSyncingDsiProfilePref = true
        try {
            preferences.edit {
                remove("bios_dir")
                remove("dsi_bios_dir")
                remove("dsi_profiles")
            }
        } finally {
            isSyncingDsiProfilePref = false
        }
    }

    override fun isDldiSdCardEnabled(): Boolean {
        return preferences.getBoolean("system_dldi_sd_card_enabled", false)
    }

    override fun getDldiSdCardDirectory(): Uri? {
        val dirPreference = preferences.getStringSet("system_dldi_sd_card_dir", null)?.firstOrNull()
        return dirPreference?.toUri()
    }

    override fun isDsiSdCardEnabled(): Boolean {
        return preferences.getBoolean("system_dsi_sd_card_enabled", false)
    }

    override fun getDsiSdCardDirectory(): Uri? {
        val dirPreference = preferences.getStringSet("system_dsi_sd_card_dir", null)?.firstOrNull()
        return dirPreference?.toUri()
    }

    override fun getDsiSdCardImageSize(): Int {
        return preferences.getString("system_dsi_sd_card_image_size", "0")
            ?.toIntOrNull()
            ?.coerceIn(0, 5)
            ?: 0
    }

    override fun getDldiSdCardImageSize(): Int {
        return preferences.getString("system_dldi_sd_card_image_size", "0")
            ?.toIntOrNull()
            ?.coerceIn(0, 5)
            ?: 0
    }

    override fun showBootScreen(): Boolean {
        return preferences.getBoolean("show_bios", false)
    }

    override fun isJitEnabled(): Boolean {
        val is64Bit = Build.SUPPORTED_64_BIT_ABIS.isNotEmpty()
        if (!is64Bit) return false
        val storm = preferences.getBoolean("enable_storm_compiler", true)
        val jit = preferences.getBoolean("enable_jit", false)
        return storm || jit
    }

    override fun isStormCompilerEnabled(): Boolean {
        val is64Bit = Build.SUPPORTED_64_BIT_ABIS.isNotEmpty()
        if (!is64Bit) return false
        return preferences.getBoolean("enable_storm_compiler", true)
    }

    override fun getStormCompilerProfile(): StormCompilerProfile {
        val explicit = preferences.getString("storm_compiler_profile", null)
        if (!explicit.isNullOrBlank()) {
            return StormCompilerProfile.fromPrefValue(explicit)
        }
        val legacyBlock = preferences.getString("storm_compiler_block_size", null)
        return StormCompilerProfile.migrateLegacyBlockSize(legacyBlock) ?: StormCompilerProfile.AUTO
    }

    override fun setStormCompilerProfile(profile: StormCompilerProfile) {
        preferences.edit {
            putString("storm_compiler_profile", profile.prefValue)
            putString("storm_compiler_block_size", profile.blockSize.toString())
        }
    }

    override fun getEffectiveStormCompilerProfile(): StormCompilerProfile {
        return getStormCompilerProfile().resolveEffective(
            deviceProfile = getDevicePerformanceProfile(),
            liteModeActive = isLiteModeActive(),
        )
    }

    override fun getStormCompilerBlockSize(): Int {
        return getEffectiveStormCompilerProfile().blockSize.coerceIn(1, 128)
    }

    override fun getCurrentVideoRenderer(): VideoRenderer {
        if (isLiteModeActive()) {
            return VideoRenderer.SOFTWARE
        }
        val videoRendererPreference = preferences.getString("video_renderer", "vulkan")!!
        val requested = runCatching { VideoRenderer.valueOf(videoRendererPreference.uppercase()) }
            .getOrDefault(VideoRenderer.VULKAN)
        return sanitizeVideoRenderer(
            renderer = requested,
            fallback = resolveSupportedFallbackVideoRenderer(),
        )
    }

    override fun getEffectiveVideoRenderer(romConfig: RomConfig): VideoRenderer {
        if (isLiteModeActive()) {
            return VideoRenderer.SOFTWARE
        }
        val baseRenderer = sanitizeVideoRenderer(romConfig.videoRenderer, fallback = getCurrentVideoRenderer())
        val safeProfile = GameCompatibilityManager.getEffectiveProfile(
            context = context,
            gameCode = activeGameCode,
            romName = romConfig.customName ?: activeRomName,
            fileName = activeRomFileName,
        )
        val forced = safeProfile?.forcedRenderer
        if (forced != null) {
            val sanitizedForced = sanitizeVideoRenderer(forced, fallback = resolveSupportedFallbackVideoRenderer())
            return GameCompatibilityManager.pickSaferRenderer(baseRenderer, sanitizedForced)
        }
        if (baseRenderer == VideoRenderer.VULKAN && isVulkanRendererSupported()) {
            return VideoRenderer.VULKAN
        }
        return baseRenderer
    }

    override fun setCurrentVideoRenderer(renderer: VideoRenderer) {
        if (renderer == VideoRenderer.VULKAN) {
            GameCompatibilityManager.clearDeviceVulkanUnavailable(context)
        }
        preferences.edit {
            putString("video_renderer", renderer.name.lowercase())
        }
    }

    override fun getVideoRenderer(): Flow<VideoRenderer> {
        return combine(
            getOrCreatePreferenceSharedFlow("video_renderer") {
                getCurrentVideoRenderer()
            },
            GameCompatibilityManager.profileVersionFlow,
        ) { _, _ ->
            getCurrentVideoRenderer()
        }
    }

    override fun getVulkanDriverConfiguration(nativeLibraryDir: String): VulkanDriverConfiguration {
        val selectedDriver = getSelectedVulkanDriver()?.withResolvedRuntimePath()
        val requestedMode = getVulkanDriverMode()
        val useCustomDriver = requestedMode == VulkanDriverMode.CUSTOM &&
            selectedDriver != null &&
            AdrenoVulkanDriverSupport.isSupported(context)
        val tmpDir = File(context.cacheDir, "adrenotools/tmp").apply { mkdirs() }

        return VulkanDriverConfiguration(
            mode = if (useCustomDriver) VulkanDriverMode.CUSTOM else VulkanDriverMode.SYSTEM,
            tmpLibDir = tmpDir.absolutePath,
            hookLibDir = nativeLibraryDir,
            customDriverDir = selectedDriver
                ?.takeIf { useCustomDriver }
                ?.driverDir
                ?.let { if (it.endsWith(File.separator)) it else it + File.separator },
            customDriverName = selectedDriver?.takeIf { useCustomDriver }?.driverName,
            customDriverDisplayName = selectedDriver?.takeIf { useCustomDriver }?.displayName,
        )
    }

    override fun getVulkanDriverMode(): VulkanDriverMode {
        return getEnumPreference("video_vulkan_driver_mode", VulkanDriverMode.SYSTEM)
    }

    override fun setVulkanDriverMode(mode: VulkanDriverMode) {
        preferences.edit(commit = true) {
            putString("video_vulkan_driver_mode", mode.name.lowercase())
        }
    }

    override fun getInstalledVulkanDrivers(): List<VulkanDriverInfo> = synchronized(driverListLock) {
        val storedDrivers = preferences.getString("video_vulkan_custom_drivers", null)
            ?.let { parseVulkanDrivers(it) }
            .orEmpty()
        if (storedDrivers.isNotEmpty()) {
            return storedDrivers
        }

        val legacyDriverName = preferences.getString("video_vulkan_custom_driver_name", null)
        val legacyDriverDir = preferences.getString("video_vulkan_custom_driver_dir", null)
        val legacyDisplayName = preferences.getString("video_vulkan_custom_driver_display_name", null)
        if (!legacyDriverName.isNullOrBlank() && !legacyDriverDir.isNullOrBlank() && File(legacyDriverDir).isDirectory) {
            return listOf(
                VulkanDriverInfo(
                    id = "legacy",
                    displayName = legacyDisplayName ?: legacyDriverName,
                    driverDir = legacyDriverDir,
                    driverName = legacyDriverName,
                )
            )
        }

        return emptyList()
    }

    override fun getSelectedVulkanDriverId(): String? = synchronized(driverListLock) {
        return preferences.getString("video_vulkan_selected_driver_id", null)?.takeIf { it.isNotBlank() }
    }

    override fun setSelectedVulkanDriver(id: String) = synchronized(driverListLock) {
        preferences.edit(commit = true) {
            putString("video_vulkan_selected_driver_id", id)
            putString("video_vulkan_driver_mode", VulkanDriverMode.CUSTOM.name.lowercase())
        }
    }

    override fun getCustomVulkanDriverDisplayName(): String? {
        if (getVulkanDriverMode() != VulkanDriverMode.CUSTOM) return null
        return getSelectedVulkanDriver()?.displayName
    }

    override fun setCustomVulkanDriver(
        id: String,
        driverDir: String,
        driverName: String,
        displayName: String,
        author: String?,
        vendor: String?,
        driverVersion: String?,
        description: String?,
        minApi: Int?,
        sourceRepo: String?,
        assetFileName: String?,
        installedAtEpochMs: Long,
    ) = synchronized(driverListLock) {
        val drivers = getInstalledVulkanDrivers()
            .filterNot { it.id == id }
            .plus(
                VulkanDriverInfo(
                    id = id,
                    displayName = displayName,
                    driverDir = driverDir,
                    driverName = driverName,
                    author = author,
                    vendor = vendor,
                    driverVersion = driverVersion,
                    description = description,
                    minApi = minApi,
                    sourceRepo = sourceRepo,
                    assetFileName = assetFileName,
                    installedAtEpochMs = installedAtEpochMs,
                )
            )
        preferences.edit(commit = true) {
            putString("video_vulkan_custom_drivers", serializeVulkanDrivers(drivers))
            putString("video_vulkan_selected_driver_id", id)
            putString("video_vulkan_driver_mode", VulkanDriverMode.CUSTOM.name.lowercase())
            remove("video_vulkan_custom_driver_dir")
            remove("video_vulkan_custom_driver_name")
            remove("video_vulkan_custom_driver_display_name")
        }
    }

    override fun removeCustomVulkanDriver(id: String) = synchronized(driverListLock) {
        val remainingDrivers = getInstalledVulkanDrivers().filterNot { it.id == id }
        preferences.edit(commit = true) {
            putString("video_vulkan_custom_drivers", serializeVulkanDrivers(remainingDrivers))
            remove("video_vulkan_custom_driver_dir")
            remove("video_vulkan_custom_driver_name")
            remove("video_vulkan_custom_driver_display_name")
            if (preferences.getString("video_vulkan_selected_driver_id", null) == id) {
                remove("video_vulkan_selected_driver_id")
                putString("video_vulkan_driver_mode", VulkanDriverMode.SYSTEM.name.lowercase())
            }
        }
    }

    override fun clearCustomVulkanDrivers() = synchronized(driverListLock) {
        preferences.edit(commit = true) {
            remove("video_vulkan_custom_driver_name")
            remove("video_vulkan_custom_driver_dir")
            remove("video_vulkan_custom_driver_display_name")
            remove("video_vulkan_custom_drivers")
            remove("video_vulkan_selected_driver_id")
            putString("video_vulkan_driver_mode", VulkanDriverMode.SYSTEM.name.lowercase())
        }
    }

    private fun getSelectedVulkanDriver(): VulkanDriverInfo? = synchronized(driverListLock) {
        val selectedId = getSelectedVulkanDriverId() ?: return null
        return getInstalledVulkanDrivers().firstOrNull { it.id == selectedId }
    }

    private fun VulkanDriverInfo.withResolvedRuntimePath(): VulkanDriverInfo {
        if (File(driverDir, driverName).isFile) {
            return this
        }

        val repairedDriverFile = File(context.filesDir, "adreno-drivers")
            .walkTopDown()
            .firstOrNull { it.isFile && it.name == driverName }
            ?: return this

        return copy(driverDir = repairedDriverFile.parentFile?.absolutePath ?: driverDir)
    }

    private fun parseVulkanDrivers(text: String): List<VulkanDriverInfo> {
        return runCatching {
            val array = JSONArray(text)
            buildList {
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    val id = item.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val displayName = item.optString("displayName").takeIf { it.isNotBlank() } ?: continue
                    val driverDir = item.optString("driverDir").takeIf { it.isNotBlank() } ?: continue
                    val driverName = item.optString("driverName").takeIf { it.isNotBlank() } ?: continue
                    add(
                        VulkanDriverInfo(
                            id = id,
                            displayName = displayName,
                            driverDir = driverDir,
                            driverName = driverName,
                            author = item.optString("author").takeIf { it.isNotBlank() },
                            vendor = item.optString("vendor").takeIf { it.isNotBlank() },
                            driverVersion = item.optString("driverVersion").takeIf { it.isNotBlank() },
                            description = item.optString("description").takeIf { it.isNotBlank() },
                            minApi = if (item.has("minApi") && !item.isNull("minApi")) item.optInt("minApi") else null,
                            sourceRepo = item.optString("sourceRepo").takeIf { it.isNotBlank() },
                            assetFileName = item.optString("assetFileName").takeIf { it.isNotBlank() },
                            installedAtEpochMs = item.optLong("installedAtEpochMs", 0L),
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun serializeVulkanDrivers(drivers: List<VulkanDriverInfo>): String {
        val array = JSONArray()
        drivers.forEach { driver ->
            array.put(
                JSONObject().apply {
                    put("id", driver.id)
                    put("displayName", driver.displayName)
                    put("driverDir", driver.driverDir)
                    put("driverName", driver.driverName)
                    driver.author?.let { put("author", it) }
                    driver.vendor?.let { put("vendor", it) }
                    driver.driverVersion?.let { put("driverVersion", it) }
                    driver.description?.let { put("description", it) }
                    driver.minApi?.let { put("minApi", it) }
                    driver.sourceRepo?.let { put("sourceRepo", it) }
                    driver.assetFileName?.let { put("assetFileName", it) }
                    if (driver.installedAtEpochMs > 0L) {
                        put("installedAtEpochMs", driver.installedAtEpochMs)
                    }
                }
            )
        }
        return array.toString()
    }

    override fun getVideoInternalResolutionScaling(): Flow<Int> {
        return getOrCreatePreferenceSharedFlow("video_internal_resolution") {
            val internalResolutionPreference = preferences.getString("video_internal_resolution", "2") ?: "2"
            internalResolutionPreference.toIntOrNull() ?: 2
        }
    }

    override fun getCurrentVideoFiltering(): VideoFiltering {
        val filteringPreference = preferences.getString("video_filtering", "quilez") ?: "quilez"
        return runCatching { VideoFiltering.valueOf(filteringPreference.uppercase()) }
            .getOrDefault(VideoFiltering.QUILEZ)
    }

    override fun getEffectiveVideoFiltering(romConfig: RomConfig): VideoFiltering {
        return romConfig.videoFiltering ?: getCurrentVideoFiltering()
    }

    override fun getVideoFiltering(): Flow<VideoFiltering> {
        return getOrCreatePreferenceSharedFlow("video_filtering") {
            getCurrentVideoFiltering()
        }
    }

    private fun observeAiUpscaleEnabled(): Flow<Boolean> {
        return getOrCreatePreferenceSharedFlow("video_ai_upscale_enabled") {
            preferences.getBoolean("video_ai_upscale_enabled", false)
        }
    }

    private fun observeAiUpscaleScale(): Flow<String> {
        return getOrCreatePreferenceSharedFlow("video_ai_upscale_scale") {
            preferences.getString("video_ai_upscale_scale", "4x") ?: "4x"
        }
    }

    private fun findAiUpscalePreset(root: ResolvedShaderRoot?, scale: String): String? {
        val rootDir = when (root) {
            is ResolvedShaderRoot.Local -> root.dir
            else -> return null
        }
        val cleanScale = scale.filter { it.isDigit() }.ifEmpty { "4" }
        val candidates = listOf(
            "edge-smoothing/xbrz/${cleanScale}xbrz-linear.slangp",
            "edge-smoothing/xbrz/xbrz-freescale.slangp",
            "edge-smoothing/xbrz/4xbrz-linear.slangp",
            "edge-smoothing/xbrz/6xbrz-linear.slangp",
            "edge-smoothing/scalefx/scalefx.slangp",
            "edge-smoothing/scalefx/scalefx-hybrid.slangp",
            "xbrz/${cleanScale}xbrz-freescale.slangp",
            "xbrz/${cleanScale}xbrz-linear.slangp",
            "xbrz/${cleanScale}xbrz.slangp",
            "xbrz/4xbrz-freescale.slangp",
            "anime4k/anime4k-all-in-one.slangp",
            "anime4k/anime4k-ultrafast.slangp",
            "scale_fx/scalefx.slangp",
            "scale_fx/scalefx-9-pass.slangp",
            "edge-smoothing/xbrz/${cleanScale}xbrz-freescale.slangp",
            "edge-smoothing/xbrz/4xbrz-freescale.slangp",
        )
        for (candidate in candidates) {
            val file = File(rootDir, candidate)
            if (file.exists() && file.isFile) {
                return candidate
            }
        }
        return rootDir.walkTopDown().maxDepth(4)
            .filter { it.isFile && it.extension.equals("slangp", ignoreCase = true) }
            .firstOrNull { file ->
                val name = file.name.lowercase()
                name.contains("xbrz") || name.contains("anime4k") || name.contains("scalefx") || name.contains("scale_fx")
            }?.relativeTo(rootDir)?.path?.replace('\\', '/')
    }

    private fun observeAiUpscaleConfiguration(): Flow<Pair<Boolean, String>> {
        return combine(observeAiUpscaleEnabled(), observeAiUpscaleScale()) { enabled, scale ->
            enabled to scale
        }
    }

    private fun observeRetroArchShaderConfiguration(): Flow<RetroArchShaderConfiguration> {
        return combine(
            observeRetroArchShaderRootLocation(),
            observeRetroArchShaderPreset(),
            observeRetroArchShaderParameters(),
            observeRetroArchShaderClearHistory(),
        ) { root, presetRelativePath, parameters, clearHistory ->
            importRetroArchShader(root, presetRelativePath, parameters, clearHistory)
        }
    }

    private fun observeRetroArchShaderRoot(): Flow<Uri?> {
        return getOrCreatePreferenceSharedFlow("video_retroarch_shader_root") {
            preferences.getStringSet("video_retroarch_shader_root", null)?.firstOrNull()?.toUri()
        }
    }

    private fun observeRetroArchShaderSourcePreference(): Flow<String?> {
        return getOrCreatePreferenceSharedFlow("video_retroarch_shader_source") {
            preferences.getString("video_retroarch_shader_source", null)
        }
    }

    private fun observeRetroArchShaderLibraryVersion(): Flow<Long> {
        return getOrCreatePreferenceSharedFlow(RetroArchShaderLibraryManager.KEY_LIBRARY_VERSION) {
            try {
                preferences.getLong(RetroArchShaderLibraryManager.KEY_LIBRARY_VERSION, 0L)
            } catch (_: ClassCastException) {
                preferences.getInt(RetroArchShaderLibraryManager.KEY_LIBRARY_VERSION, 0).toLong()
            }
        }
    }

    private fun observeRetroArchShaderRootLocation(): Flow<ResolvedShaderRoot?> {
        return combine(
            observeRetroArchShaderSourcePreference(),
            observeRetroArchShaderRoot(),
            observeRetroArchShaderLibraryVersion(),
        ) { sourcePreference, rootUri, _ ->
            resolveRetroArchShaderRoot(sourcePreference, rootUri)
        }
    }

    private fun resolveRetroArchShaderRoot(sourcePreference: String?, rootUri: Uri?): ResolvedShaderRoot? {
        val libraryRoot = retroArchShaderLibraryManager.libraryRoot
        val bundledRoot = retroArchShaderLibraryManager.ensureBundledShadersExtracted()
        val hasBundled = bundledRoot.isDirectory && (bundledRoot.list()?.isNotEmpty() == true)
        val source = RetroArchShaderRootResolver.resolveSource(
            rawSourcePreference = sourcePreference,
            hasPickedFolder = rootUri != null,
            hasInternalInstall = libraryRoot != null || hasBundled,
        ) ?: return null

        return when (source) {
            RetroArchShaderSource.INTERNAL -> ResolvedShaderRoot.Local(libraryRoot ?: bundledRoot)
            RetroArchShaderSource.FOLDER -> rootUri?.let { ResolvedShaderRoot.Saf(it) }
        }
    }

    private fun observeRetroArchShaderPreset(): Flow<String?> {
        return getOrCreatePreferenceSharedFlow("video_retroarch_shader_preset") {
            preferences.getString("video_retroarch_shader_preset", null)
        }
    }

    private fun observeRetroArchShaderParameters(): Flow<Map<String, Float>> {
        return getOrCreatePreferenceSharedFlow("video_retroarch_shader_parameters") {
            parseRetroArchShaderParameters(getRetroArchShaderParameterText())
        }
    }

    private fun observeRetroArchShaderParameterText(): Flow<String?> {
        return getOrCreatePreferenceSharedFlow("video_retroarch_shader_parameters") {
            getRetroArchShaderParameterText()
        }
    }

    private fun getRetroArchShaderParameterText(): String? {
        return preferences.getString("video_retroarch_shader_parameters", null)
    }

    private fun observeRetroArchShaderClearHistory(): Flow<Boolean> {
        return getOrCreatePreferenceSharedFlow("video_retroarch_shader_clear_history") {
            preferences.getBoolean("video_retroarch_shader_clear_history", false)
        }
    }

    private fun parseRetroArchShaderParameters(rawValue: String?): Map<String, Float> {
        if (rawValue.isNullOrBlank()) {
            return emptyMap()
        }

        return rawValue
            .lineSequence()
            .flatMap { it.split(',', ';').asSequence() }
            .mapNotNull { entry ->
                val parts = entry.split('=', limit = 2)
                if (parts.size != 2) {
                    return@mapNotNull null
                }
                val name = parts[0].trim()
                val value = parts[1].trim().toFloatOrNull()
                if (name.isBlank() || value == null) {
                    null
                } else {
                    name to value
                }
            }
            .toMap()
    }

    private fun importRetroArchShader(
        root: ResolvedShaderRoot?,
        presetRelativePath: String?,
        parameterOverrides: Map<String, Float>,
        clearHistory: Boolean,
    ): RetroArchShaderConfiguration {
        val relativePath = normalizeRetroArchPresetPath(presetRelativePath) ?: return EmptyRetroArchShaderConfiguration

        return when (root) {
            null -> EmptyRetroArchShaderConfiguration
            is ResolvedShaderRoot.Local -> useLocalRetroArchShader(root.dir, relativePath, parameterOverrides, clearHistory)
            is ResolvedShaderRoot.Saf -> importRetroArchShaderFromSaf(root.uri, relativePath, parameterOverrides, clearHistory)
        }
    }

    private fun getRetroArchShaderCurrentDir(): File {
        val extRoot = runCatching { android.os.Environment.getExternalStorageDirectory() }.getOrNull()
        return if (extRoot != null) {
            File(extRoot, "STORM DS/shaders/retroarch-shaders/current")
        } else {
            File(context.filesDir, "retroarch-shaders/current")
        }
    }

    private fun useLocalRetroArchShader(
        rootDir: File,
        relativePath: String,
        parameterOverrides: Map<String, Float>,
        clearHistory: Boolean,
    ): RetroArchShaderConfiguration {
        if (cachedRetroArchShaderRoot != null || cachedRetroArchShaderImportKey != null) {
            cachedRetroArchShaderRoot = null
            cachedRetroArchShaderImportKey = null
            getRetroArchShaderCurrentDir().deleteRecursively()
        }

        var effectiveRootDir = rootDir
        var presetFile = File(effectiveRootDir, relativePath)
        if (!presetFile.exists() || !presetFile.isFile) {
            val bundledRoot = retroArchShaderLibraryManager.ensureBundledShadersExtracted()
            val bundledFile = File(bundledRoot, relativePath)
            if (bundledFile.exists() && bundledFile.isFile) {
                effectiveRootDir = bundledRoot
                presetFile = bundledFile
            }
        }
        if (!presetFile.exists() || !presetFile.isFile) {
            Log.w(TAG, "RetroArch shader preset not found in installed library: $relativePath")
            return EmptyRetroArchShaderConfiguration
        }

        val escapedReference = findRetroArchPresetReferenceOutsideRoot(presetFile, effectiveRootDir)
        if (escapedReference != null) {
            Log.w(
                TAG,
                "RetroArch shader preset references files outside the shader library: " +
                    "$relativePath -> $escapedReference",
            )
            return EmptyRetroArchShaderConfiguration
        }

        return buildImportedRetroArchShaderConfiguration(
            importRoot = effectiveRootDir,
            relativePath = relativePath,
            parameterOverrides = parameterOverrides,
            clearHistory = clearHistory,
        )
    }

    private fun importRetroArchShaderFromSaf(
        rootUri: Uri,
        relativePath: String,
        parameterOverrides: Map<String, Float>,
        clearHistory: Boolean,
    ): RetroArchShaderConfiguration {
        val importRoot = getRetroArchShaderCurrentDir()
        val rootDocument = DocumentFile.fromTreeUri(context, rootUri)
        if (rootDocument == null || !rootDocument.exists() || !rootDocument.isDirectory) {
            Log.w(TAG, "Invalid RetroArch shader root: $rootUri")
            cachedRetroArchShaderRoot = null
            cachedRetroArchShaderImportKey = null
            return buildImportedRetroArchShaderConfiguration(
                importRoot = importRoot,
                relativePath = relativePath,
                parameterOverrides = parameterOverrides,
                clearHistory = clearHistory,
            )
        }

        val rootCacheKey = rootUri.toString()
        val importCacheKey = "$rootCacheKey\n$relativePath"
        if (cachedRetroArchShaderRoot != rootCacheKey ||
            cachedRetroArchShaderImportKey != importCacheKey ||
            !importRoot.isDirectory
        ) {
            try {
                importRoot.deleteRecursively()
                importRoot.mkdirs()
                copyRetroArchShaderPresetDependencies(rootDocument, relativePath, importRoot)
                cachedRetroArchShaderRoot = rootCacheKey
                cachedRetroArchShaderImportKey = importCacheKey
            } catch (e: Exception) {
                Log.e(TAG, "Failed to import RetroArch shader preset $relativePath from $rootUri", e)
                cachedRetroArchShaderRoot = null
                cachedRetroArchShaderImportKey = null
                return EmptyRetroArchShaderConfiguration
            }
        }

        val presetFile = File(importRoot, relativePath)
        if (!presetFile.exists() || !presetFile.isFile) {
            Log.w(TAG, "RetroArch shader preset not found after import: $relativePath")
            return EmptyRetroArchShaderConfiguration
        }

        val escapedReference = findRetroArchPresetReferenceOutsideRoot(presetFile, importRoot)
        if (escapedReference != null) {
            Log.w(
                TAG,
                "RetroArch shader preset references files outside selected root: " +
                    "$relativePath -> $escapedReference. Select the top-level slang-shaders folder.",
            )
            return EmptyRetroArchShaderConfiguration
        }

        return buildImportedRetroArchShaderConfiguration(
            importRoot = importRoot,
            relativePath = relativePath,
            parameterOverrides = parameterOverrides,
            clearHistory = clearHistory,
        )
    }

    private fun isRetroArchShaderRootValid(root: ResolvedShaderRoot?): Boolean {
        return when (root) {
            null -> false
            is ResolvedShaderRoot.Local -> root.dir.isDirectory && root.dir.list()?.isNotEmpty() == true
            is ResolvedShaderRoot.Saf -> {
                val rootDocument = DocumentFile.fromTreeUri(context, root.uri) ?: return false
                rootDocument.exists() && rootDocument.isDirectory
            }
        }
    }

    private fun buildImportedRetroArchShaderConfiguration(
        importRoot: File,
        relativePath: String,
        parameterOverrides: Map<String, Float>,
        clearHistory: Boolean,
    ): RetroArchShaderConfiguration {
        val presetFile = File(importRoot, relativePath)
        if (!presetFile.exists() || !presetFile.isFile) {
            Log.w(TAG, "RetroArch shader preset not available in import cache: $relativePath")
            return EmptyRetroArchShaderConfiguration
        }

        val readShaderText = { shaderRelativePath: String ->
            File(importRoot, shaderRelativePath).takeIf { it.isFile }?.readText()
        }
        val presetAssignments = RetroArchShaderPreset.parseAssignments(presetFile.readText())
        val weight = RetroArchShaderPreset.weigh(relativePath, readShaderText)
        val passCount = weight.passCount.takeIf { it > 0 } ?: RetroArchShaderPreset.passCount(presetAssignments)
        val sourceResolution = if (RetroArchShaderPreset.requiresNativeDsSource(relativePath, readShaderText)) {
            RetroArchShaderSourceResolution.NATIVE
        } else {
            RetroArchShaderSourceResolution.VULKAN_IR
        }
        logRetroArchShaderImportDiagnostics(importRoot, relativePath, presetAssignments, passCount, sourceResolution, weight)

        return RetroArchShaderConfiguration(
            presetPath = presetFile.absolutePath,
            sourceResolution = sourceResolution,
            passCount = passCount,
            sourceBytes = weight.sourceBytes,
            parameterOverrides = parameterOverrides,
            clearHistory = clearHistory,
        )
    }

    private fun logRetroArchShaderImportDiagnostics(
        importRoot: File,
        presetRelativePath: String,
        assignments: Map<String, String>,
        passCount: Int,
        sourceResolution: RetroArchShaderSourceResolution,
        weight: RetroArchShaderPreset.Weight,
    ) {
        val references = RetroArchPresetReferences(
            shaders = RetroArchShaderPreset.shaderReferences(assignments),
            textures = RetroArchShaderPreset.textureReferences(assignments),
        )
        Log.i(
            TAG,
            "RetroArchShaderImport: preset=$presetRelativePath " +
                "passes=$passCount source=${sourceResolution.name.lowercase()} " +
                "shaders=${references.shaders.size} textures=${references.textures.size} " +
                "sourceBytes=${weight.sourceBytes} estimatedCompileMs=${weight.estimatedCompileMillis}",
        )
        references.textures.forEachIndexed { index, rawReference ->
            val resolvedPath = RetroArchShaderPreset.resolveRelativePath(presetRelativePath, rawReference)
            val textureFile = resolvedPath?.let { File(importRoot, it) }
            Log.i(
                TAG,
                "RetroArchShaderImport: texture[$index] ref=$rawReference " +
                    "resolved=${resolvedPath ?: "<unsupported>"} " +
                    "exists=${textureFile?.isFile == true} " +
                    "bytes=${textureFile?.takeIf { it.isFile }?.length() ?: 0}",
            )
        }
    }

    private fun normalizeRetroArchPresetPath(rawPath: String?): String? {
        val normalized = rawPath
            ?.trim()
            ?.replace('\\', '/')
            ?.trimStart('/')
            ?.takeIf { it.isNotBlank() }
            ?: return null

        if (normalized.split('/').any { it == ".." }) {
            return null
        }
        return normalized.takeIf { it.endsWith(".slangp", ignoreCase = true) }
    }

    private fun findRetroArchPresetReferenceOutsideRoot(presetFile: File, root: File): String? {
        val rootCanonical = root.canonicalFile
        val references = parseRetroArchPresetReferences(presetFile).let { it.shaders + it.textures + it.references }

        return references.firstOrNull { reference ->
            val normalizedReference = reference.replace('\\', '/').trim()
            if (normalizedReference.isBlank() || normalizedReference.startsWith('/')) {
                false
            } else {
                val referencedFile = File(presetFile.parentFile, normalizedReference).canonicalFile
                !referencedFile.startsWithDirectory(rootCanonical)
            }
        }
    }

    private fun parseRetroArchPresetReferences(presetFile: File): RetroArchPresetReferences {
        val text = presetFile.readText()
        val assignments = RetroArchShaderPreset.parseAssignments(text)

        return RetroArchPresetReferences(
            shaders = RetroArchShaderPreset.shaderReferences(assignments),
            textures = RetroArchShaderPreset.textureReferences(assignments),
            references = RetroArchShaderPreset.referencePaths(text),
        )
    }

    private fun parseRetroArchIncludeReferences(shaderFile: File): List<String> {
        return RetroArchShaderPreset.includeReferences(shaderFile.readText())
    }

    private fun File.startsWithDirectory(directory: File): Boolean {
        var current: File? = this
        while (current != null) {
            if (current == directory) {
                return true
            }
            current = current.parentFile
        }
        return false
    }

    private fun copyRetroArchShaderPresetDependencies(root: DocumentFile, presetRelativePath: String, destination: File) {
        val pending = ArrayDeque<String>()
        val copied = mutableSetOf<String>()
        pending.add(presetRelativePath)

        while (pending.isNotEmpty()) {
            val relativePath = pending.removeFirst()
            if (!copied.add(relativePath)) {
                continue
            }

            val source = findDocumentFile(root, relativePath)
                ?: throw IllegalArgumentException("RetroArch shader dependency not found: $relativePath")
            if (!source.isFile) {
                throw IllegalArgumentException("RetroArch shader dependency is not a file: $relativePath")
            }

            val target = File(destination, relativePath)
            target.parentFile?.mkdirs()
            context.contentResolver.openInputStream(source.uri)?.use { input ->
                target.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: throw IllegalArgumentException("Unable to open RetroArch shader dependency: $relativePath")

            when (target.extension.lowercase()) {
                "slangp" -> {
                    val presetReferences = parseRetroArchPresetReferences(target)
                    (presetReferences.shaders + presetReferences.textures + presetReferences.references).forEach { reference ->
                        pending.add(resolveRetroArchRelativePath(relativePath, reference))
                    }
                }
                "slang", "inc", "h", "glsl" -> {
                    parseRetroArchIncludeReferences(target).forEach { reference ->
                        pending.add(resolveRetroArchRelativePath(relativePath, reference))
                    }
                }
            }
        }
    }

    private fun findDocumentFile(root: DocumentFile, relativePath: String): DocumentFile? {
        var current = root
        relativePath.split('/').forEach { segment ->
            if (segment.isBlank()) {
                return null
            }
            current = current.findFile(segment) ?: return null
        }
        return current
    }

    private fun resolveRetroArchRelativePath(baseRelativePath: String, rawReference: String): String {
        return RetroArchShaderPreset.resolveRelativePath(baseRelativePath, rawReference)
            ?: throw IllegalArgumentException("Unsupported RetroArch shader dependency path: $rawReference")
    }

    override fun isThreadedRenderingEnabled(): Flow<Boolean> {
        return getOrCreatePreferenceSharedFlow("enable_threaded_rendering") {
            preferences.getBoolean("enable_threaded_rendering", true)
        }
    }

    override fun isVulkanFastPathEnabled(): Flow<Boolean> {
        return getOrCreatePreferenceSharedFlow("video_vulkan_fastpath_enabled") {
            preferences.getBoolean("video_vulkan_fastpath_enabled", false)
        }
    }

    override fun isRendererDebugToolsEnabled(): Flow<Boolean> {
        return getOrCreatePreferenceSharedFlow("video_renderer_debug_tools_enabled") {
            preferences.getBoolean("video_renderer_debug_tools_enabled", false)
        }
    }

    override fun isRendererDebugBgObjEnabled(): Flow<Boolean> {
        return getOrCreatePreferenceSharedFlow("video_renderer_debug_bgobj_enabled") {
            preferences.getBoolean("video_renderer_debug_bgobj_enabled", false)
        }
    }

    override fun isRendererDebugLatchTraceEnabled(): Flow<Boolean> {
        return getOrCreatePreferenceSharedFlow("video_renderer_debug_latch_trace_enabled") {
            preferences.getBoolean("video_renderer_debug_latch_trace_enabled", false)
        }
    }

    override fun observeRetroArchShaderRootValid(): Flow<Boolean> {
        return observeRetroArchShaderRootLocation().map { isRetroArchShaderRootValid(it) }
    }

    override fun observeRetroArchShaderPresetPath(): Flow<String?> {
        return observeRetroArchShaderPreset()
    }

    override fun observeRetroArchShaderParametersText(): Flow<String?> {
        return observeRetroArchShaderParameterText()
    }

    private fun isConservativeCoverageEnabled(): Flow<Boolean> {
        return getOrCreatePreferenceSharedFlow("video_conservative_coverage_enabled") {
            preferences.getBoolean("video_conservative_coverage_enabled", false)
        }
    }

    private fun getConservativeCoveragePx(): Flow<Float> {
        return getOrCreatePreferenceSharedFlow("video_conservative_coverage_px") {
            (preferences.getInt("video_conservative_coverage_px", 150)).toFloat() / 100.0f
        }
    }

    private fun getConservativeCoverageDepthBias(): Flow<Float> {
        return getOrCreatePreferenceSharedFlow("video_conservative_coverage_depth_bias") {
            (preferences.getInt("video_conservative_coverage_depth_bias", 0)).toFloat() / 1_000_000.0f
        }
    }

    private fun isConservativeCoverageApplyRepeatEnabled(): Flow<Boolean> {
        return getOrCreatePreferenceSharedFlow("video_conservative_coverage_apply_repeat") {
            preferences.getBoolean("video_conservative_coverage_apply_repeat", true)
        }
    }

    private fun isConservativeCoverageApplyClampEnabled(): Flow<Boolean> {
        return getOrCreatePreferenceSharedFlow("video_conservative_coverage_apply_clamp") {
            preferences.getBoolean("video_conservative_coverage_apply_clamp", false)
        }
    }

    private fun isDebug3dClearMagentaEnabled(): Flow<Boolean> {
        return getOrCreatePreferenceSharedFlow("video_debug_3d_clear_magenta") {
            preferences.getBoolean("video_debug_3d_clear_magenta", false)
        }
    }

    override fun getFpsCounterPosition(): FpsCounterPosition {
        return getEnumPreference("fps_counter_position", FpsCounterPosition.HIDDEN)
    }

    override fun getRenderedIrPosition(): FpsCounterPosition {
        return getEnumPreference("rendered_ir_position", FpsCounterPosition.HIDDEN)
    }

    override fun getExternalDisplayMode(): ExternalDisplayMode {
        return getEnumPreference(KEY_EXTERNAL_DISPLAY_MODE, ExternalDisplayMode.MELON_DUAL_DS)
    }

    override fun observeExternalDisplayMode(): Flow<ExternalDisplayMode> {
        return getOrCreatePreferenceSharedFlow(KEY_EXTERNAL_DISPLAY_MODE) {
            getExternalDisplayMode()
        }
    }

    override fun isExternalDisplayKeepAspectRationEnabled(): Boolean {
        return preferences.getBoolean("external_display_keep_ratio", true)
    }

    override fun observeExternalDisplayKeepAspectRationEnabled(): Flow<Boolean> {
        return getOrCreatePreferenceSharedFlow("external_display_keep_ratio") {
            isExternalDisplayKeepAspectRationEnabled()
        }
    }

    override fun getDualScreenPreset(): DualScreenPreset {
        return getEnumPreference(KEY_DUAL_SCREEN_PRESET, DualScreenPreset.OFF)
    }

    override fun observeDualScreenPreset(): Flow<DualScreenPreset> {
        return getOrCreatePreferenceSharedFlow(KEY_DUAL_SCREEN_PRESET) {
            getDualScreenPreset()
        }
    }

    override fun isDualScreenIntegerScaleEnabled(): Boolean {
        return preferences.getBoolean(KEY_DUAL_SCREEN_INTEGER_SCALE, false)
    }

    override fun observeDualScreenIntegerScaleEnabled(): Flow<Boolean> {
        return getOrCreatePreferenceSharedFlow(KEY_DUAL_SCREEN_INTEGER_SCALE) {
            isDualScreenIntegerScaleEnabled()
        }
    }

    override fun isDualScreenInternalFillHeightEnabled(): Boolean {
        return preferences.getBoolean(KEY_DUAL_SCREEN_INTERNAL_FILL, false)
    }

    override fun observeDualScreenInternalFillHeightEnabled(): Flow<Boolean> {
        return getOrCreatePreferenceSharedFlow(KEY_DUAL_SCREEN_INTERNAL_FILL) {
            isDualScreenInternalFillHeightEnabled()
        }
    }

    override fun isDualScreenInternalFillWidthEnabled(): Boolean {
        return preferences.getBoolean(KEY_DUAL_SCREEN_INTERNAL_FILL_WIDTH, false)
    }

    override fun observeDualScreenInternalFillWidthEnabled(): Flow<Boolean> {
        return getOrCreatePreferenceSharedFlow(KEY_DUAL_SCREEN_INTERNAL_FILL_WIDTH) {
            isDualScreenInternalFillWidthEnabled()
        }
    }

    override fun isDualScreenExternalFillHeightEnabled(): Boolean {
        return preferences.getBoolean(KEY_DUAL_SCREEN_EXTERNAL_FILL, false)
    }

    override fun observeDualScreenExternalFillHeightEnabled(): Flow<Boolean> {
        return getOrCreatePreferenceSharedFlow(KEY_DUAL_SCREEN_EXTERNAL_FILL) {
            isDualScreenExternalFillHeightEnabled()
        }
    }

    override fun isDualScreenExternalFillWidthEnabled(): Boolean {
        return preferences.getBoolean(KEY_DUAL_SCREEN_EXTERNAL_FILL_WIDTH, false)
    }

    override fun observeDualScreenExternalFillWidthEnabled(): Flow<Boolean> {
        return getOrCreatePreferenceSharedFlow(KEY_DUAL_SCREEN_EXTERNAL_FILL_WIDTH) {
            isDualScreenExternalFillWidthEnabled()
        }
    }

    override fun getDualScreenInternalVerticalAlignmentOverride(): ScreenAlignment? {
        val value = preferences.getString(KEY_DUAL_SCREEN_INTERNAL_VERTICAL_ALIGNMENT, null) ?: return null
        return runCatching { enumValueOfIgnoreCase<ScreenAlignment>(value) }
            .onFailure { Log.w(TAG, "Invalid enum preference $KEY_DUAL_SCREEN_INTERNAL_VERTICAL_ALIGNMENT=$value; ignoring") }
            .getOrNull()
    }

    override fun observeDualScreenInternalVerticalAlignmentOverride(): Flow<ScreenAlignment?> {
        return getOrCreatePreferenceSharedFlow(KEY_DUAL_SCREEN_INTERNAL_VERTICAL_ALIGNMENT) {
            getDualScreenInternalVerticalAlignmentOverride()
        }
    }

    override fun getDualScreenExternalVerticalAlignmentOverride(): ScreenAlignment? {
        val value = preferences.getString(KEY_DUAL_SCREEN_EXTERNAL_VERTICAL_ALIGNMENT, null) ?: return null
        return runCatching { enumValueOfIgnoreCase<ScreenAlignment>(value) }
            .onFailure { Log.w(TAG, "Invalid enum preference $KEY_DUAL_SCREEN_EXTERNAL_VERTICAL_ALIGNMENT=$value; ignoring") }
            .getOrNull()
    }

    override fun observeDualScreenExternalVerticalAlignmentOverride(): Flow<ScreenAlignment?> {
        return getOrCreatePreferenceSharedFlow(KEY_DUAL_SCREEN_EXTERNAL_VERTICAL_ALIGNMENT) {
            getDualScreenExternalVerticalAlignmentOverride()
        }
    }

    override fun getDSiCameraSource(): DSiCameraSourceType {
        return getEnumPreference("dsi_camera_source", DSiCameraSourceType.PHYSICAL_CAMERAS)
    }

    override fun getDSiCameraStaticImage(): Uri? {
        val staticImagePreference = preferences.getStringSet("dsi_camera_static_image", null)?.firstOrNull()
        return staticImagePreference?.toUri()
    }

    override fun isSoundEnabled(): Boolean {
        return preferences.getBoolean("sound_enabled", true)
    }

    override fun getRewindPeriodSeconds(): Int {
        return getRewindPeriod().coerceIn(1, 30)
    }

    private fun getRewindPeriod(): Int {
        return preferences.getInt("rewind_period", 10)
    }

    private fun getRewindWindow(): Int {
        return preferences.getInt("rewind_window", 6) * 10
    }

    private fun getVolume(): Int {
        return preferences.getInt("volume", 256).coerceIn(0, 512)
    }

    private fun getAudioInterpolation(): AudioInterpolation {
        return getEnumPreference("audio_interpolation", AudioInterpolation.NONE)
    }

    private fun getAudioBitrate(): AudioBitrate {
        return getEnumPreference("audio_bitrate", AudioBitrate.AUTO)
    }

    override fun getAudioLatency(): AudioLatency {
        return getEnumPreference("audio_latency", AudioLatency.MEDIUM)
    }

    override fun getAudioStereoPanorama(): Int {
        return preferences.getString("audio_stereo_panorama", "0")?.toIntOrNull()?.coerceIn(0, 12) ?: 0
    }

    override fun getMicSource(): MicSource {
        return getEnumPreference("mic_source", MicSource.BLOW)
    }

    override fun observeMicSource(): Flow<MicSource> {
        return getOrCreatePreferenceSharedFlow("mic_source") {
            getMicSource()
        }
    }

    override fun getMicGain(): Int {
        return preferences.getInt("mic_gain", 1).coerceIn(1, 10)
    }

    override fun getRomSortingMode(): SortingMode {
        val sortingMode = preferences.getString("rom_sorting_mode", "alphabetically") ?: "alphabetically"
        return runCatching { SortingMode.valueOf(sortingMode.uppercase()) }
            .getOrDefault(SortingMode.ALPHABETICALLY)
    }

    override fun getRomSortingOrder(): SortingOrder {
        val sortingOrder = preferences.getString("rom_sorting_order", null)
        return if (sortingOrder == null) {
            getRomSortingMode().defaultOrder
        } else {
            runCatching { SortingOrder.valueOf(sortingOrder.uppercase()) }
                .getOrDefault(getRomSortingMode().defaultOrder)
        }
    }

    override fun saveNextToRomFile(): Boolean {
        return preferences.getBoolean("use_rom_dir", false)
    }

    override fun useSrmExtensionForSaveFiles(): Boolean {
        return preferences.getBoolean("save_file_use_srm_extension", false)
    }

    override fun isAutoSaveStateOnExitEnabled(): Boolean {
        return preferences.getBoolean("auto_save_state_on_exit", false)
    }

    override fun getPeriodicAutoSaveIntervalMinutes(): Int {
        return preferences.getString("periodic_auto_save_interval_minutes", "0")?.toIntOrNull() ?: 0
    }

    override fun getActiveQuickSlot(): Int {
        return preferences.getInt("active_quick_slot", 0).coerceIn(0, 8)
    }

    override fun setActiveQuickSlot(slot: Int) {
        preferences.edit().putInt("active_quick_slot", slot.coerceIn(0, 8)).apply()
    }

    override fun setRetroAchievementsHardcoreEnabled(enabled: Boolean) {
        preferences.edit().putBoolean("ra_hardcore_enabled", enabled).apply()
    }

    override fun isAutoLoadStateOnLaunchEnabled(): Boolean {
        return preferences.getBoolean("auto_load_state_on_launch", false)
    }

    override fun getSaveFileDirectory(): Uri? {
        val dirPreference = preferences.getStringSet("sram_dir", null)?.firstOrNull()
        if (dirPreference != null) {
            return dirPreference.toUri()
        }
        val savesDir = File(getEmulatorBaseDirectory(), "saves").apply { mkdirs() }
        return Uri.fromFile(savesDir)
    }

    private fun getEmulatorBaseDirectory(): File {
        val rootDir = File(android.os.Environment.getExternalStorageDirectory(), "STORM DS")
        if (rootDir.exists() || rootDir.mkdirs()) {
            return rootDir
        }
        return context.getExternalFilesDir(null) ?: File(context.filesDir, "files")
    }

    override fun getSaveFileDirectory(rom: Rom): Uri {
        return if (!saveNextToRomFile() && getSaveFileDirectory() != null) {
            getSaveFileDirectory()!!
        } else if (saveNextToRomFile() && rom.parentTreeUri != null) {
            runCatching { getRomParentDirectory(rom) }.getOrElse {
                val savesDir = File(getEmulatorBaseDirectory(), "saves").apply { mkdirs() }
                Uri.fromFile(savesDir)
            }
        } else {
            val savesDir = File(getEmulatorBaseDirectory(), "saves").apply { mkdirs() }
            Uri.fromFile(savesDir)
        }
    }

    override fun getSaveStateLocation(rom: Rom): SaveStateLocation {
        return getEnumPreference("save_state_location", SaveStateLocation.INTERNAL_DIR)
    }

    override fun getSaveStateCustomDirectory(): Uri? {
        val dirPreference = preferences.getStringSet("save_state_custom_dir", null)?.firstOrNull()
        return dirPreference?.toUri()
    }

    override fun getSaveStateDirectory(rom: Rom): Uri? {
        val saveStateLocation = getSaveStateLocation(rom)

        return when (saveStateLocation) {
            SaveStateLocation.SAVE_DIR -> getSaveFileDirectory(rom)
            SaveStateLocation.ROM_DIR -> runCatching { getRomParentDirectory(rom) }.getOrNull() ?: getSaveFileDirectory(rom)
            SaveStateLocation.CUSTOM_DIR -> {
                getSaveStateCustomDirectory() ?: run {
                    val quickSavesDir = File(getEmulatorBaseDirectory(), "quicksaves").apply { mkdirs() }
                    DocumentFile.fromFile(quickSavesDir).uri
                }
            }
            SaveStateLocation.INTERNAL_DIR -> {
                val quickSavesDir = File(getEmulatorBaseDirectory(), "quicksaves").apply { mkdirs() }
                DocumentFile.fromFile(quickSavesDir).uri
            }
        }
    }

    private fun getRomParentDirectory(rom: Rom): Uri {
        return rom.parentTreeUri?.let {
            uriHandler.getUriTreeDocument(rom.parentTreeUri)?.uri
        } ?: throw Exception("Could not determine ROMs parent document")
    }

    override fun getControllerConfiguration(): ControllerConfiguration {
        return controllerConfiguration.value
    }

    override fun observeControllerConfiguration(): StateFlow<ControllerConfiguration> {
        return controllerConfiguration
    }

    override fun getLayoutCycleIds(): Set<UUID>? {
        return preferences.getStringSet("input_cycle_layout_ids", null)?.mapNotNull {
            runCatching { UUID.fromString(it) }.getOrNull()
        }?.toSet()
    }

    override fun getSelectedLayoutId(): UUID {
        val id = preferences.getString("input_layout_id", null)
        return id?.let { runCatching { UUID.fromString(it) }.getOrNull() } ?: LayoutConfiguration.DEFAULT_ID
    }

    override fun getSoftInputBehaviour(): Flow<SoftInputBehaviour> {
        return getOrCreatePreferenceSharedFlow("soft_input_behaviour") {
            val preference = preferences.getString("soft_input_behaviour", "hide_system_buttons_when_controller_connected")

            when (preference) {
                "always_visible" -> SoftInputBehaviour.ALWAYS_VISIBLE
                "hide_system_buttons_when_controller_connected" -> SoftInputBehaviour.HIDE_SYSTEM_BUTTONS_WHEN_CONTROLLERS_CONNECTED
                "hide_mapped_buttons_when_controller_connected" -> SoftInputBehaviour.HIDE_ALL_BUTTONS_ASSIGNED_TO_CONNECTED_CONTROLLERS
                "always_invisible" -> SoftInputBehaviour.ALWAYS_INVISIBLE
                else -> SoftInputBehaviour.HIDE_SYSTEM_BUTTONS_WHEN_CONTROLLERS_CONNECTED
            }
        }
    }

    override fun isTouchHapticFeedbackEnabled(): Flow<Boolean> {
        return getOrCreatePreferenceSharedFlow("input_touch_haptic_feedback_enabled") {
            preferences.getBoolean("input_touch_haptic_feedback_enabled", true)
        }
    }

    override fun getTouchHapticFeedbackStrength(): Int {
        val strength = preferences.getInt("input_touch_haptic_feedback_strength", 30)
        return strength.coerceIn(1, 100)
    }

    override fun getSoftInputOpacity(): Flow<Int> {
        return getOrCreatePreferenceSharedFlow("input_opacity") {
            preferences.getInt("input_opacity", 50)
        }
    }

    override fun isRetroAchievementsRichPresenceEnabled(): Boolean {
        return preferences.getBoolean("ra_rich_presence", true)
    }

    override fun isRetroAchievementsEnabled(): Boolean {
        return preferences.getBoolean("ra_enabled", true)
    }

    override fun observeRetroAchievementsEnabled(): Flow<Boolean> {
        return getOrCreatePreferenceSharedFlow("ra_enabled") {
            isRetroAchievementsEnabled()
        }
    }

    override fun isRetroAchievementsHardcoreEnabled(): Boolean {
        return preferences.getBoolean("ra_hardcore_enabled", false)
    }

    override fun isRetroAchievementsOfflineSoftcoreEnabled(): Boolean {
        return preferences.getBoolean("ra_offline_softcore_enabled", true)
    }

    override fun getRetroAchievementsOfflineBackend(): RetroAchievementsOfflineBackend {
        return RetroAchievementsOfflineBackend.fromPreference(
            preferences.getString("ra_offline_backend", RetroAchievementsOfflineBackend.BUILT_IN.preferenceValue),
        )
    }

    override fun observeRetroAchievementsOfflineBackend(): Flow<RetroAchievementsOfflineBackend> {
        return getOrCreatePreferenceSharedFlow("ra_offline_backend") {
            getRetroAchievementsOfflineBackend()
        }
    }

    override fun areRetroAchievementsUnofficialAchievementsEnabled(): Boolean {
        return preferences.getBoolean("ra_unofficial_enabled", false)
    }

    override fun isRetroAchievementsEncoreModeEnabled(): Boolean {
        return preferences.getBoolean("ra_encore_enabled", false)
    }

    override fun areRetroAchievementsActiveChallengeIndicatorsEnabled(): Boolean {
        return preferences.getBoolean("ra_active_challenge_indicators", true)
    }

    override fun areRetroAchievementsProgressIndicatorsEnabled(): Boolean {
        return preferences.getBoolean("ra_progress_indicators", true)
    }

    override fun areRetroAchievementsLeaderboardIndicatorsEnabled(): Boolean {
        return preferences.getBoolean("ra_leaderboard_indicators", true)
    }

    override fun getRetroAchievementsNotificationPosition(): String {
        return preferences.getString("ra_notification_position", "top") ?: "top"
    }

    override fun observeRetroAchievementsNotificationPosition(): Flow<String> {
        return getOrCreatePreferenceSharedFlow("ra_notification_position") {
            getRetroAchievementsNotificationPosition()
        }
    }

    override fun getRetroAchievementsNotificationStyle(): String {
        return preferences.getString("ra_notification_style", "detailed") ?: "detailed"
    }

    override fun observeRetroAchievementsNotificationStyle(): Flow<String> {
        return getOrCreatePreferenceSharedFlow("ra_notification_style") {
            getRetroAchievementsNotificationStyle()
        }
    }

    override fun getRetroAchievementsNotificationSound(): String {
        return preferences.getString("ra_notification_sound", "chime") ?: "chime"
    }

    override fun observeRetroAchievementsNotificationSound(): Flow<String> {
        return getOrCreatePreferenceSharedFlow("ra_notification_sound") {
            getRetroAchievementsNotificationSound()
        }
    }

    override fun areCheatsEnabled(): Boolean {
        if (!preferences.getBoolean("cheats_enabled_default_migrated_801", false)) {
            preferences.edit()
                .putBoolean("cheats_enabled", true)
                .putBoolean("cheats_enabled_default_migrated_801", true)
                .apply()
        }
        return preferences.getBoolean("cheats_enabled", true)
    }

    override fun setCheatsEnabled(enabled: Boolean) {
        preferences.edit().putBoolean("cheats_enabled", enabled).apply()
    }

    override fun observeRomSearchDirectories(): Flow<Array<Uri>> {
        return getOrCreatePreferenceSharedFlow("rom_search_dirs") {
            getRomSearchDirectories()
        }
    }

    override fun observeSelectedLayoutId(): Flow<UUID> {
        return getOrCreatePreferenceSharedFlow("input_layout_id") {
            getSelectedLayoutId()
        }
    }

    override fun observeDSiCameraSource(): Flow<DSiCameraSourceType> {
        return getOrCreatePreferenceSharedFlow("dsi_camera_source") {
            getDSiCameraSource()
        }
    }

    override fun observeDSiCameraStaticImage(): Flow<Uri?> {
        return getOrCreatePreferenceSharedFlow("dsi_camera_static_image") {
            getDSiCameraStaticImage()
        }
    }

    override fun setDsBiosDirectory(directoryUri: Uri) {
        preferences.edit {
            putStringSet("bios_dir", setOf(directoryUri.toString()))
        }
    }

    override fun setDsiBiosDirectory(directoryUri: Uri) {
        isSyncingDsiProfilePref = true
        try {
            val profile = getDsiProfile() ?: getDsiProfileSettings().profiles.firstOrNull()
            saveDsiProfile(
                DSiProfile(
                    id = profile?.id ?: UUID.randomUUID().toString(),
                    name = profile?.name ?: context.getString(me.magnum.melonds.R.string.dsi_profile_initial),
                    directoryUri = directoryUri.toString(),
                )
            )
            preferences.edit {
                putStringSet("dsi_bios_dir", setOf(directoryUri.toString()))
            }
        } finally {
            isSyncingDsiProfilePref = false
        }
    }

    override fun setUseCustomBios(useCustomBios: Boolean) {
        preferences.edit {
            putBoolean("use_custom_bios", useCustomBios)
        }
    }

    override fun addRomSearchDirectory(directoryUri: Uri) {
        preferences.edit {
            val existingDirectories = preferences.getStringSet("rom_search_dirs", emptySet())?.toMutableSet() ?: mutableSetOf()
            existingDirectories.add(directoryUri.toString())
            putStringSet("rom_search_dirs", existingDirectories)
        }
    }

    @OptIn(ExperimentalSerializationApi::class)
    override fun setControllerConfiguration(controllerConfiguration: ControllerConfiguration) {
        this.controllerConfiguration.value = controllerConfiguration

        try {
            val dto = ControllerConfigurationDto.fromControllerConfiguration(controllerConfiguration)
            val extRoot = runCatching { android.os.Environment.getExternalStorageDirectory() }.getOrNull()
            val targetDir = if (extRoot != null) {
                File(extRoot, "STORM DS/settings").apply { mkdirs() }
            } else {
                context.filesDir
            }
            val storageConfig = File(targetDir, CONTROLLER_CONFIG_FILE)
            storageConfig.outputStream().use {
                json.encodeToStream(dto, it)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to save controller configuration", e)
        }
        settingsBackupManager.requestMirrorWrite()
    }

    override fun setRomSortingMode(sortingMode: SortingMode) {
        preferences.edit {
            putString("rom_sorting_mode", sortingMode.toString().lowercase())
        }
    }

    override fun setRomSortingOrder(sortingOrder: SortingOrder) {
        preferences.edit {
            putString("rom_sorting_order", sortingOrder.toString().lowercase())
        }
    }

    override fun setSelectedLayoutId(layoutId: UUID) {
        preferences.edit {
            putString("input_layout_id", layoutId.toString())
        }
    }

    override fun setExternalDisplayKeepAspectRatioEnabled(enabled: Boolean) {
        preferences.edit {
            putBoolean("external_display_keep_ratio", enabled)
        }
    }

    override fun setDualScreenPreset(preset: DualScreenPreset) {
        preferences.edit {
            putString(KEY_DUAL_SCREEN_PRESET, preset.name.lowercase())
        }
    }

    override fun setDualScreenIntegerScaleEnabled(enabled: Boolean) {
        preferences.edit {
            putBoolean(KEY_DUAL_SCREEN_INTEGER_SCALE, enabled)
        }
    }

    override fun setDualScreenInternalFillHeightEnabled(enabled: Boolean) {
        preferences.edit {
            putBoolean(KEY_DUAL_SCREEN_INTERNAL_FILL, enabled)
        }
    }

    override fun setDualScreenInternalFillWidthEnabled(enabled: Boolean) {
        preferences.edit {
            putBoolean(KEY_DUAL_SCREEN_INTERNAL_FILL_WIDTH, enabled)
        }
    }

    override fun setDualScreenExternalFillHeightEnabled(enabled: Boolean) {
        preferences.edit {
            putBoolean(KEY_DUAL_SCREEN_EXTERNAL_FILL, enabled)
        }
    }

    override fun setDualScreenExternalFillWidthEnabled(enabled: Boolean) {
        preferences.edit {
            putBoolean(KEY_DUAL_SCREEN_EXTERNAL_FILL_WIDTH, enabled)
        }
    }

    override fun setDualScreenInternalVerticalAlignmentOverride(alignment: ScreenAlignment?) {
        preferences.edit {
            if (alignment == null) {
                remove(KEY_DUAL_SCREEN_INTERNAL_VERTICAL_ALIGNMENT)
            } else {
                putString(KEY_DUAL_SCREEN_INTERNAL_VERTICAL_ALIGNMENT, alignment.name.lowercase())
            }
        }
    }

    override fun setDualScreenExternalVerticalAlignmentOverride(alignment: ScreenAlignment?) {
        preferences.edit {
            if (alignment == null) {
                remove(KEY_DUAL_SCREEN_EXTERNAL_VERTICAL_ALIGNMENT)
            } else {
                putString(KEY_DUAL_SCREEN_EXTERNAL_VERTICAL_ALIGNMENT, alignment.name.lowercase())
            }
        }
    }

    override fun observeTheme(): Flow<Theme> {
        return getOrCreatePreferenceSharedFlow("theme") {
            getTheme()
        }
    }

    override fun observeAppOrientation(): Flow<AppOrientation> {
        return getOrCreatePreferenceSharedFlow(me.magnum.melonds.ui.theme.AppOrientationManager.PREF_KEY) {
            getAppOrientation()
        }
    }

    override fun observeRomIconFiltering(): Flow<RomIconFiltering> {
        return getOrCreatePreferenceSharedFlow("rom_icon_filtering") {
            getRomIconFiltering()
        }
    }

    private fun <T> getOrCreatePreferenceSharedFlow(preference: String, mapper: () -> T): Flow<T> {
        val preferenceFlow = preferenceSharedFlows.getOrPut(preference) {
            MutableSharedFlow<Unit>(replay = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST).apply {
                // Immediately trigger an event to load the initial value
                tryEmit(Unit)
            }
        }

        return preferenceFlow.map { mapper() }
    }

    private fun syncDsiProfileFromDirPref() {
        if (isSyncingDsiProfilePref) return
        isSyncingDsiProfilePref = true
        try {
            val dirUri = preferences.getStringSet("dsi_bios_dir", null)
                ?.firstOrNull()
                ?.takeIf { it.isNotBlank() && !it.contains("data/user/0") && !it.contains("files/bios") }
            if (dirUri != null) {
                val existing = getDsiProfile() ?: getDsiProfileSettings().profiles.firstOrNull()
                saveDsiProfile(
                    DSiProfile(
                        id = existing?.id ?: UUID.randomUUID().toString(),
                        name = existing?.name ?: context.getString(me.magnum.melonds.R.string.dsi_profile_initial),
                        directoryUri = dirUri,
                    )
                )
            } else if (preferences.contains("dsi_profiles")) {
                preferences.edit { remove("dsi_profiles") }
            }
        } finally {
            isSyncingDsiProfilePref = false
        }
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences, key: String?) {
        if (isSyncingLiteModePreferences) {
            return
        }
        preferenceSharedFlows[key]?.tryEmit(Unit)
        when (key) {
            "dsi_bios_dir" -> syncDsiProfileFromDirPref()
            "performance_mode" -> {
                syncLiteModePreferencesIfNeeded()
                preferenceSharedFlows["video_renderer"]?.tryEmit(Unit)
                preferenceSharedFlows["frameskip_mode"]?.tryEmit(Unit)
                preferenceSharedFlows["video_vulkan_drs"]?.tryEmit(Unit)
            }
            "video_vulkan_driver_mode",
            "video_vulkan_selected_driver_id",
            "video_vulkan_custom_drivers" -> {
                GameCompatibilityManager.clearDeviceVulkanUnavailable(context)
                preferenceSharedFlows["video_renderer"]?.tryEmit(Unit)
            }
            // Resolve through VulkanCompatibilityDatabase so a per-game profile keeps precedence.
            "video_vulkan_compositor_mode",
            "video_vulkan_thick_edges",
            "video_vulkan_compat_autoselect" -> {
                applyActiveRomVulkanRuntimeControls()
            }
            "video_vulkan_3d_depth_mode" -> {
                runCatching { MelonEmulator.setVulkanDepth3DMode(getVulkan3dDepthMode()) }
            }
            "video_vulkan_3d_depth_strength" -> {
                runCatching { MelonEmulator.setVulkanDepth3DStrength(getVulkan3dDepthStrength()) }
            }
            "video_vulkan_ssao" -> {
                runCatching { MelonEmulator.setVulkanSsaoEnabled(isVulkanSsaoEnabled()) }
            }
            "video_ds_color_profile" -> {
                runCatching { MelonEmulator.setDisplayColorProfile(getDisplayColorProfile()) }
            }
            "video_ds_lcd_grid" -> {
                runCatching { MelonEmulator.setDisplayLcdGridMode(getDisplayLcdGridMode()) }
            }
            "video_ds_hinge_gap" -> {
                runCatching { MelonEmulator.setHingeGapPixels(getHingeGapPixels()) }
            }
            "video_fsr_quality_mode",
            "video_fsr_sharpness" -> {
                runCatching {
                    MelonEmulator.setVulkanFsrConfig(
                        getVulkanFsrQualityMode(),
                        getVulkanFsrSharpness(),
                    )
                }
            }
            "video_frame_gen_enabled" -> {
                runCatching { MelonEmulator.setVulkanFrameGenEnabled(isVulkanFrameGenEnabled()) }
            }
        }
    }

    override fun observeRenderConfiguration(): Flow<RendererConfiguration> {
        return renderConfigurationFlow
    }

    override fun observeRenderConfiguration(romConfig: RomConfig): Flow<RendererConfiguration> {
        return combine(
            renderConfigurationFlow,
            observeRetroArchShaderRootLocation(),
            observeRetroArchShaderPreset(),
            observeRetroArchShaderParameterText(),
            GameCompatibilityManager.profileVersionFlow,
        ) { baseConfiguration, root, globalPresetRelativePath, globalParameterText, _ ->
            buildRomRendererConfiguration(
                baseConfiguration = baseConfiguration,
                romConfig = romConfig,
                root = root,
                globalPresetRelativePath = globalPresetRelativePath,
                globalParameterText = globalParameterText,
            )
        }
    }

    private fun buildRomRendererConfiguration(
        baseConfiguration: RendererConfiguration,
        romConfig: RomConfig,
        root: ResolvedShaderRoot?,
        globalPresetRelativePath: String?,
        globalParameterText: String?,
    ): RendererConfiguration {
        val safeProfile = GameCompatibilityManager.getEffectiveProfile(
            context = context,
            gameCode = activeGameCode,
            romName = romConfig.customName ?: activeRomName,
            fileName = activeRomFileName,
        )
        val baseSanitizedRenderer = sanitizeVideoRenderer(romConfig.videoRenderer, fallback = baseConfiguration.renderer)
        val forcedRenderer = safeProfile?.forcedRenderer?.let { forced ->
            sanitizeVideoRenderer(forced, fallback = resolveSupportedFallbackVideoRenderer())
        }
        val renderer = if (forcedRenderer != null) {
            GameCompatibilityManager.pickSaferRenderer(baseSanitizedRenderer, forcedRenderer)
        } else if (baseSanitizedRenderer == VideoRenderer.VULKAN && isVulkanRendererSupported()) {
            VideoRenderer.VULKAN
        } else {
            baseSanitizedRenderer
        }
        val aiEnabled = preferences.getBoolean("video_ai_upscale_enabled", false) && !preferences.contains("video_filtering")
        val requestedFiltering = if (safeProfile?.safeVisuals == true) {
            VideoFiltering.NONE
        } else {
            romConfig.videoFiltering ?: if (aiEnabled) {
                VideoFiltering.AI_UPSCALE
            } else {
                baseConfiguration.videoFiltering
            }
        }
        val cleanRomPresetPath = romConfig.retroArchShaderPresetPath
            ?.removePrefix("internal:")
            ?.removePrefix("folder:")
            ?.takeIf { it.isNotBlank() && it != "none" }
        val retroArchShader = if (requestedFiltering == VideoFiltering.RETROARCH && safeProfile?.safeVisuals != true) {
            if (cleanRomPresetPath == null &&
                romConfig.retroArchShaderParameters == null &&
                baseConfiguration.videoFiltering == VideoFiltering.RETROARCH
            ) {
                baseConfiguration.retroArchShader
            } else {
                importRetroArchShader(
                    root = root,
                    presetRelativePath = cleanRomPresetPath ?: globalPresetRelativePath,
                    parameterOverrides = parseRetroArchShaderParameters(romConfig.retroArchShaderParameters ?: globalParameterText),
                    clearHistory = preferences.getBoolean("video_retroarch_shader_clear_history", false),
                )
            }
        } else {
            EmptyRetroArchShaderConfiguration
        }
        val effectiveFiltering = when {
            safeProfile?.safeVisuals == true -> VideoFiltering.NONE
            !requestedFiltering.isSupportedByRenderer(renderer) -> VideoFiltering.NONE
            requestedFiltering == VideoFiltering.RETROARCH &&
                retroArchShader.presetPath.isNullOrBlank() -> if (aiEnabled) VideoFiltering.AI_UPSCALE else VideoFiltering.NONE
            else -> requestedFiltering
        }
        val threadedRendering = resolveThreadedRendering(
            renderer,
            romConfig.threadedRendering ?: baseConfiguration.threadedRendering,
        )
        val effectiveResolutionScaling = if (safeProfile?.safeVisuals == true) {
            1
        } else {
            romConfig.internalResolutionScaling ?: baseConfiguration.resolutionScaling
        }
        val effectiveCoverageFix = (renderer == VideoRenderer.OPENGL || renderer == VideoRenderer.VULKAN) &&
            baseConfiguration.conservativeCoverageEnabled &&
            safeProfile?.safeVisuals != true

        val resolved = baseConfiguration.copy(
            renderer = renderer,
            videoFiltering = effectiveFiltering,
            threadedRendering = threadedRendering,
            vulkanPipelineProfile = if (renderer == VideoRenderer.VULKAN) {
                baseConfiguration.vulkanPipelineProfile
            } else {
                VulkanPipelineProfile.COMPATIBILITY
            },
            internalResolutionScaling = effectiveResolutionScaling,
            conservativeCoverageEnabled = effectiveCoverageFix,
            retroArchShader = if (effectiveFiltering == VideoFiltering.RETROARCH) retroArchShader else EmptyRetroArchShaderConfiguration,
        )
        return if (isLiteModeActive()) buildLiteRendererConfiguration(resolved) else resolved
    }

    private fun sanitizeVideoRenderer(renderer: VideoRenderer?, fallback: VideoRenderer): VideoRenderer {
        return when (renderer) {
            null -> fallback
            VideoRenderer.VULKAN -> {
                if (isVulkanRendererSupported()) {
                    VideoRenderer.VULKAN
                } else {
                    val target = resolveSupportedFallbackVideoRenderer()
                    GameCompatibilityManager.recordCapabilityFallbackNotice(context, VideoRenderer.VULKAN, target)
                    target
                }
            }
            VideoRenderer.OPENGL -> {
                if (isOpenGlRendererSupported()) {
                    VideoRenderer.OPENGL
                } else {
                    GameCompatibilityManager.recordCapabilityFallbackNotice(context, VideoRenderer.OPENGL, VideoRenderer.SOFTWARE)
                    VideoRenderer.SOFTWARE
                }
            }
            VideoRenderer.COMPUTE -> {
                if (isComputeRendererSupported()) {
                    VideoRenderer.COMPUTE
                } else {
                    val target = if (fallback != VideoRenderer.COMPUTE) {
                        sanitizeVideoRenderer(fallback, resolveSupportedFallbackVideoRenderer())
                    } else {
                        resolveSupportedFallbackVideoRenderer()
                    }
                    GameCompatibilityManager.recordCapabilityFallbackNotice(context, VideoRenderer.COMPUTE, target)
                    target
                }
            }
            VideoRenderer.SOFTWARE -> VideoRenderer.SOFTWARE
        }
    }

    private fun resolveSupportedFallbackVideoRenderer(): VideoRenderer {
        return if (isOpenGlRendererSupported()) VideoRenderer.OPENGL else VideoRenderer.SOFTWARE
    }

    private fun isVulkanRendererSupported(): Boolean {
        return me.magnum.melonds.MelonDSAndroidInterface.isVulkanRendererSupported()
    }

    private fun isOpenGlRendererSupported(): Boolean {
        return GameCompatibilityManager.isOpenGlEs32Supported(context)
    }

    private fun isComputeRendererSupported(): Boolean {
        return isOpenGlRendererSupported() && Build.HARDWARE.equals("qcom", ignoreCase = true)
    }

    override fun getThemeAccentColor(): String {
        return preferences.getString("theme_accent_color", "theme_default") ?: "theme_default"
    }

    override fun getRomCardStyle(): String {
        return preferences.getString("rom_card_style", "glassmorphism") ?: "glassmorphism"
    }

    override fun getArm9Overclock(): Int {
        return when (preferences.getString("arm9_overclock", "1")?.toIntOrNull() ?: 1) {
            4 -> 4
            2, 3 -> 2
            else -> 1
        }
    }

    override fun isGameTdbCoversEnabled(): Boolean {
        val masterEnabled = preferences.getBoolean("rom_gametdb_covers_enabled", true)
        // Scraper master switch is an independent boxart source in the UI; fetch when any GameTDB source is enabled
        return masterEnabled || isGameTdb2dCoversEnabled() || isGameTdb3dCoversEnabled()
    }

    override fun isGameTdb2dCoversEnabled(): Boolean {
        return preferences.getBoolean("rom_gametdb_2d_covers_enabled", true)
    }

    override fun observeGameTdb2dCoversEnabled(): Flow<Boolean> {
        return getOrCreatePreferenceSharedFlow("rom_gametdb_2d_covers_enabled") {
            isGameTdb2dCoversEnabled()
        }
    }

    override fun isGameTdb3dCoversEnabled(): Boolean {
        return preferences.getBoolean("rom_gametdb_3d_covers_enabled", false)
    }

    override fun observeGameTdb3dCoversEnabled(): Flow<Boolean> {
        return getOrCreatePreferenceSharedFlow("rom_gametdb_3d_covers_enabled") {
            isGameTdb3dCoversEnabled()
        }
    }

    override fun is3dWidescreenEnabled(): Boolean {
        if (!preferences.getBoolean("video_widescreen_3d", false)) {
            return false
        }
        val safeProfile = GameCompatibilityManager.getEffectiveProfile(
            context = context,
            gameCode = activeGameCode,
            romName = activeRomName,
            fileName = activeRomFileName,
        )
        if (safeProfile?.safeVisuals == true) {
            return false
        }
        return EnhancementCompatibility.canUseEnhancements(activeGameCode, activeRomName)
    }

    fun isWidescreen3dEnabled(): Boolean = is3dWidescreenEnabled()

    override fun is60FpsPatchEnabled(): Boolean {
        if (!preferences.getBoolean("video_60fps_patch", false)) {
            return false
        }
        val safeProfile = GameCompatibilityManager.getEffectiveProfile(
            context = context,
            gameCode = activeGameCode,
            romName = activeRomName,
            fileName = activeRomFileName,
        )
        if (safeProfile?.safeVisuals == true) {
            return false
        }
        if (!activeGameCode.isNullOrBlank() || !activeRomName.isNullOrBlank()) {
            return EnhancementCompatibility.supports60FpsUnlock(activeGameCode.orEmpty(), activeRomName.orEmpty())
        }
        return true
    }

    override fun isDualScreenCastEnabled(): Boolean {
        return preferences.getBoolean("video_dual_screen_cast_enabled", false)
    }

    override fun setDualScreenCastEnabled(enabled: Boolean) {
        preferences.edit().putBoolean("video_dual_screen_cast_enabled", enabled).apply()
    }

    override fun isTurboMacrosEnabled(): Boolean {
        return preferences.getBoolean("input_turbo_macros_enabled", false)
    }

    override fun isGyroMicEnabled(): Boolean {
        return preferences.getBoolean("input_gyro_mic_enabled", false)
    }

    override fun getVulkanCompositorMode(): Int {
        val raw = preferences.getString("video_vulkan_compositor_mode", "precise") ?: "precise"
        return if (raw.equals("legacy", ignoreCase = true)) {
            VulkanCompatibilityDatabase.COMPOSITOR_MODE_LEGACY
        } else {
            VulkanCompatibilityDatabase.COMPOSITOR_MODE_PRECISE
        }
    }

    override fun isVulkanThickHighResEdgesEnabled(): Boolean {
        return preferences.getBoolean("video_vulkan_thick_edges", false)
    }

    override fun isVulkanCompatAutoselectEnabled(): Boolean {
        return preferences.getBoolean("video_vulkan_compat_autoselect", true)
    }

    override fun getVulkan3dDepthMode(): Int {
        val safeProfile = GameCompatibilityManager.getEffectiveProfile(
            context = context,
            gameCode = activeGameCode,
            romName = activeRomName,
            fileName = activeRomFileName,
        )
        if (safeProfile?.safeVisuals == true) {
            return 0
        }
        return when (preferences.getString("video_vulkan_3d_depth_mode", "off")?.lowercase()) {
            "gyro_parallax" -> 1
            "anaglyph" -> 2
            "sbs_xr" -> 3
            else -> 0
        }
    }

    override fun setVulkan3dDepthMode(mode: Int) {
        val str = when (mode) {
            1 -> "gyro_parallax"
            2 -> "anaglyph"
            3 -> "sbs_xr"
            else -> "off"
        }
        preferences.edit { putString("video_vulkan_3d_depth_mode", str) }
        runCatching { MelonEmulator.setVulkanDepth3DMode(mode) }
    }

    override fun getVulkan3dDepthStrength(): Int {
        return preferences.getString("video_vulkan_3d_depth_strength", "50")?.toIntOrNull()?.coerceIn(0, 100) ?: 50
    }

    override fun setVulkan3dDepthStrength(strength: Int) {
        val clamped = strength.coerceIn(0, 100)
        preferences.edit { putString("video_vulkan_3d_depth_strength", clamped.toString()) }
        runCatching { MelonEmulator.setVulkanDepth3DStrength(clamped) }
    }

    override fun isVulkanSsaoEnabled(): Boolean {
        if (!preferences.getBoolean("video_vulkan_ssao", false)) {
            return false
        }
        val safeProfile = GameCompatibilityManager.getEffectiveProfile(
            context = context,
            gameCode = activeGameCode,
            romName = activeRomName,
            fileName = activeRomFileName,
        )
        return safeProfile?.safeVisuals != true
    }

    override fun setVulkanSsaoEnabled(enabled: Boolean) {
        preferences.edit { putBoolean("video_vulkan_ssao", enabled) }
        runCatching { MelonEmulator.setVulkanSsaoEnabled(enabled) }
    }

    override fun getDisplayColorProfile(): Int {
        return when (preferences.getString("video_ds_color_profile", "standard")?.lowercase()) {
            "ds_phat" -> 1
            "ds_lite" -> 2
            "dsi_xl" -> 3
            else -> 0
        }
    }

    override fun setDisplayColorProfile(profile: Int) {
        val str = when (profile) {
            1 -> "ds_phat"
            2 -> "ds_lite"
            3 -> "dsi_xl"
            else -> "standard"
        }
        preferences.edit { putString("video_ds_color_profile", str) }
        runCatching { MelonEmulator.setDisplayColorProfile(profile) }
    }

    override fun getDisplayLcdGridMode(): Int {
        return when (preferences.getString("video_ds_lcd_grid", "off")?.lowercase()) {
            "ds_lite_grid" -> 1
            "dsi_xl_subpixel" -> 2
            else -> 0
        }
    }

    override fun setDisplayLcdGridMode(mode: Int) {
        val str = when (mode) {
            1 -> "ds_lite_grid"
            2 -> "dsi_xl_subpixel"
            else -> "off"
        }
        preferences.edit { putString("video_ds_lcd_grid", str) }
        runCatching { MelonEmulator.setDisplayLcdGridMode(mode) }
    }

    override fun getActiveAiUpscalePresetName(): String? {
        val sourcePref = preferences.getString("video_retroarch_shader_source", null)
        val rootUri = preferences.getStringSet("video_retroarch_shader_root", null)?.firstOrNull()?.toUri()
        val root = resolveRetroArchShaderRoot(sourcePref, rootUri) ?: return null
        val scale = preferences.getString("video_ai_upscale_scale", "4x") ?: "4x"
        return findAiUpscalePreset(root, scale)?.substringAfterLast('/')
    }

    override fun getHingeGapPixels(): Int {
        return preferences.getString("video_ds_hinge_gap", "0")?.toIntOrNull()?.coerceIn(0, 200) ?: 0
    }

    override fun setHingeGapPixels(pixels: Int) {
        val clamped = pixels.coerceIn(0, 200)
        preferences.edit { putString("video_ds_hinge_gap", clamped.toString()) }
        runCatching { MelonEmulator.setHingeGapPixels(clamped) }
    }

    override fun getVulkanFsrQualityMode(): Int {
        return when (preferences.getString("video_fsr_quality_mode", "super_quality")?.lowercase()) {
            "native_aa" -> 0
            "super_quality", "ultra_quality" -> 1
            "quality" -> 2
            "balanced" -> 3
            "performance" -> 4
            "ultra_performance" -> 5
            else -> 1
        }
    }

    override fun setVulkanFsrQualityMode(mode: Int) {
        val clamped = mode.coerceIn(0, 5)
        val str = when (clamped) {
            0 -> "native_aa"
            1 -> "super_quality"
            2 -> "quality"
            3 -> "balanced"
            4 -> "performance"
            5 -> "ultra_performance"
            else -> "super_quality"
        }
        preferences.edit { putString("video_fsr_quality_mode", str) }
        runCatching { MelonEmulator.setVulkanFsrConfig(clamped, getVulkanFsrSharpness()) }
    }

    override fun getVulkanFsrSharpness(): Int {
        return preferences.getInt("video_fsr_sharpness", 50).coerceIn(0, 100)
    }

    override fun setVulkanFsrSharpness(sharpness: Int) {
        val clamped = sharpness.coerceIn(0, 100)
        preferences.edit { putInt("video_fsr_sharpness", clamped) }
        runCatching { MelonEmulator.setVulkanFsrConfig(getVulkanFsrQualityMode(), clamped) }
    }

    override fun isVulkanFrameGenEnabled(): Boolean {
        return preferences.getBoolean("video_frame_gen_enabled", false)
    }

    override fun setVulkanFrameGenEnabled(enabled: Boolean) {
        preferences.edit { putBoolean("video_frame_gen_enabled", enabled) }
        runCatching { MelonEmulator.setVulkanFrameGenEnabled(enabled) }
    }

    override fun setActiveRomContext(gameCode: String?, romName: String?, fileName: String?) {
        val nextCode = gameCode?.takeIf { it.isNotBlank() }
        val nextName = romName?.takeIf { it.isNotBlank() }
        val nextFile = fileName?.takeIf { it.isNotBlank() }
        val changed = activeGameCode != nextCode || activeRomName != nextName || activeRomFileName != nextFile
        activeGameCode = nextCode
        activeRomName = nextName
        activeRomFileName = nextFile
        if (changed) {
            preferenceSharedFlows["video_renderer"]?.tryEmit(Unit)
        }
    }

    private fun applyActiveRomVulkanRuntimeControls() {
        applyVulkanRuntimeControls(
            gameCode = activeGameCode,
            romName = activeRomName,
            fileName = activeRomFileName,
        )
    }

    private fun applyVulkanRuntimeControls(gameCode: String?, romName: String?, fileName: String? = null) {
        VulkanCompatibilityDatabase.applyRuntimeControlsForRom(
            context = context,
            gameCode = gameCode,
            romName = romName,
            fileName = fileName,
            autoselectEnabled = isVulkanCompatAutoselectEnabled(),
            userCompositorMode = getVulkanCompositorMode(),
            userThickEdges = isVulkanThickHighResEdgesEnabled(),
        )
        runCatching {
            MelonEmulator.setVulkanDepth3DMode(getVulkan3dDepthMode())
            MelonEmulator.setVulkanDepth3DStrength(getVulkan3dDepthStrength())
            MelonEmulator.setVulkanSsaoEnabled(isVulkanSsaoEnabled())
            MelonEmulator.setDisplayColorProfile(getDisplayColorProfile())
            MelonEmulator.setDisplayLcdGridMode(getDisplayLcdGridMode())
            MelonEmulator.setHingeGapPixels(getHingeGapPixels())
            MelonEmulator.setVulkanFsrConfig(getVulkanFsrQualityMode(), getVulkanFsrSharpness())
            MelonEmulator.setVulkanFrameGenEnabled(isVulkanFrameGenEnabled())
        }
    }
    override fun isExtendedPauseMenuEnabled(): Boolean {
        return preferences.getBoolean("extended_pause_menu_enabled", false)
    }

    override fun setExtendedPauseMenuEnabled(enabled: Boolean) {
        preferences.edit {
            putBoolean("extended_pause_menu_enabled", enabled)
        }
    }

    override fun getSlowMotionSpeed(): Float {
        val speed = if (preferences.contains("slow_motion_speed")) {
            preferences.getFloatCompat("slow_motion_speed", 0.5f)
        } else {
            preferences.getString("slow_motion_speed", "0.5")?.toFloatOrNull() ?: 0.5f
        }
        return speed.coerceIn(0.1f, 1.0f)
    }

    override fun setSlowMotionSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.1f, 1.0f)
        preferences.edit {
            putFloat("slow_motion_speed", clamped)
            putString("slow_motion_speed_str", clamped.toString())
        }
    }

    override fun getPerformanceMode(): PerformanceMode {
        return PerformanceMode.fromPrefValue(preferences.getString("performance_mode", PerformanceMode.AUTO.prefValue))
    }

    override fun setPerformanceMode(mode: PerformanceMode) {
        isSyncingLiteModePreferences = true
        try {
            preferences.edit {
                putString("performance_mode", mode.prefValue)
            }
            val active = isLiteModeActive()
            val changedKeys = if (active) {
                LiteModePreferenceSnapshotManager.activateLiteMode(
                    prefs = preferences,
                    recommendedSoftThreaded = getDevicePerformanceProfile().recommendedSoftThreaded,
                )
            } else {
                LiteModePreferenceSnapshotManager.deactivateLiteMode(preferences)
            }
            emitLiteModePreferenceFlows(changedKeys, includePerformanceMode = true)
        } finally {
            isSyncingLiteModePreferences = false
        }
    }

    override fun syncLiteModePreferencesIfNeeded(): Boolean {
        if (isSyncingLiteModePreferences) {
            return isLiteModeActive()
        }
        isSyncingLiteModePreferences = true
        return try {
            val active = isLiteModeActive()
            val changedKeys = if (active) {
                LiteModePreferenceSnapshotManager.activateLiteMode(
                    prefs = preferences,
                    recommendedSoftThreaded = getDevicePerformanceProfile().recommendedSoftThreaded,
                )
            } else {
                LiteModePreferenceSnapshotManager.deactivateLiteMode(preferences)
            }
            if (changedKeys.isNotEmpty()) {
                emitLiteModePreferenceFlows(changedKeys, includePerformanceMode = true)
            }
            active
        } finally {
            isSyncingLiteModePreferences = false
        }
    }

    private fun emitLiteModePreferenceFlows(
        changedKeys: Set<String>,
        includePerformanceMode: Boolean,
    ) {
        if (includePerformanceMode) {
            preferenceSharedFlows["performance_mode"]?.tryEmit(Unit)
        }
        changedKeys.forEach { key ->
            preferenceSharedFlows[key]?.tryEmit(Unit)
        }
    }

    override fun getDevicePerformanceProfile(): DevicePerformanceProfile {
        return DevicePerformanceProfiler.inspectDevice(context)
    }

    override fun isLiteModeActive(): Boolean {
        return when (getPerformanceMode()) {
            PerformanceMode.STANDARD -> false
            PerformanceMode.LITE -> true
            PerformanceMode.AUTO -> getDevicePerformanceProfile().recommendsLiteMode
        }
    }

    private fun buildLiteRendererConfiguration(base: RendererConfiguration): RendererConfiguration {
        return base.copy(
            renderer = VideoRenderer.SOFTWARE,
            videoFiltering = VideoFiltering.NONE,
            threadedRendering = getDevicePerformanceProfile().recommendedSoftThreaded,
            vulkanPipelineProfile = VulkanPipelineProfile.COMPATIBILITY,
            internalResolutionScaling = 1,
            conservativeCoverageEnabled = false,
            retroArchShader = EmptyRetroArchShaderConfiguration,
        )
    }

    private fun applyLiteOverlayIfNeeded(config: EmulatorConfiguration): EmulatorConfiguration {
        if (!isLiteModeActive()) {
            return if (config.liteModeEnabled) config.copy(liteModeEnabled = false) else config
        }
        return config.copy(
            liteModeEnabled = true,
            rendererConfiguration = buildLiteRendererConfiguration(config.rendererConfiguration),
            frameskipMode = FrameskipMode.AUTO.nativeValue,
            vulkanDrsEnabled = false,
            rewindEnabled = false,
            audioInterpolation = AudioInterpolation.NONE,
            audioBitrate = AudioBitrate.BIT10,
            audioLatency = AudioLatency.HIGH,
            audioSoftLimiterEnabled = false,
            audioBassBoostEnabled = false,
            audioSpatialAudioEnabled = false,
            audioReverbEnabled = false,
            lowLatencyEnabled = false,
            arm9OverclockMultiplier = 1,
            enable3dWidescreen = false,
            enable60FpsPatch = false,
        )
    }

    override fun isScreenViewLocked(): Boolean {
        return preferences.getBoolean("screen_view_locked", false)
    }

    override fun setScreenViewLocked(locked: Boolean) {
        preferences.edit { putBoolean("screen_view_locked", locked) }
    }

    override fun isBezelEnabled(): Boolean {
        return preferences.getBoolean("video_bezel_enabled", false)
    }

    override fun setBezelEnabled(enabled: Boolean) {
        preferences.edit { putBoolean("video_bezel_enabled", enabled) }
    }

    override fun getBezelType(): String {
        return preferences.getString("video_bezel_type", "hardware_art") ?: "hardware_art"
    }

    override fun setBezelType(type: String) {
        preferences.edit { putString("video_bezel_type", type) }
    }

    override fun isTranslatorFloatingButtonShown(): Boolean = preferences.getBoolean("translator_show_floating_button", false)

    override fun getBezelOpacity(): Int {
        return preferences.getInt("video_bezel_opacity", 94).coerceIn(25, 100)
    }

    override fun setBezelOpacity(opacity: Int) {
        preferences.edit { putInt("video_bezel_opacity", opacity.coerceIn(25, 100)) }
    }

    var autoSkinBezelOrientation: Boolean
        get() = preferences.getBoolean("auto_skin_bezel_orientation", false)
        set(value) {
            preferences.edit { putBoolean("auto_skin_bezel_orientation", value) }
        }

    override fun isAutoSkinBezelOrientationEnabled(): Boolean = autoSkinBezelOrientation

    override fun setAutoSkinBezelOrientationEnabled(enabled: Boolean) {
        setAutoSkinBezelOrientation(enabled)
    }

    @JvmName("setAutoSkinBezelOrientationCascade")
    fun setAutoSkinBezelOrientation(enabled: Boolean) {
        autoSkinBezelOrientation = enabled
        val skinEnabled = enabled
        val bezelEnabled = enabled
        preferences.edit {
            putBoolean("auto_skin_bezel_orientation", enabled)
            if (enabled) {
                putBoolean("video_console_skin_enabled", skinEnabled)
                putBoolean("video_bezel_enabled", bezelEnabled)
                putBoolean("video_oled_battery_saver", false)
                val currentBezel = preferences.getString("video_bezel_type", null)
                if (currentBezel.isNullOrBlank()) {
                    putString("video_bezel_type", "hardware_art")
                }
            } else {
                val skinEnabledOff = false
                val bezelEnabledOff = false
                putBoolean("video_console_skin_enabled", skinEnabledOff)
                putBoolean("video_bezel_enabled", bezelEnabledOff)
            }
        }
    }

    override fun getLeftControlMode(): me.magnum.melonds.domain.model.input.LeftControlMode {
        val raw = preferences.getString("left_control_mode", null)
        if (!raw.isNullOrBlank()) {
            return me.magnum.melonds.domain.model.input.LeftControlMode.fromPrefValue(raw)
        }
        return if (preferences.getBoolean("pref_touch_dpad_stick_mode", false)) {
            me.magnum.melonds.domain.model.input.LeftControlMode.VIRTUAL_STICK
        } else {
            me.magnum.melonds.domain.model.input.LeftControlMode.DPAD
        }
    }

    override fun setLeftControlMode(mode: me.magnum.melonds.domain.model.input.LeftControlMode) {
        preferences.edit {
            putString("left_control_mode", mode.prefValue)
            putBoolean("pref_touch_dpad_stick_mode", mode != me.magnum.melonds.domain.model.input.LeftControlMode.DPAD)
        }
    }

    override fun isSwapDpadAndStickEnabled(): Boolean {
        return preferences.getBoolean("swap_dpad_and_stick", false)
    }

    override fun setSwapDpadAndStickEnabled(enabled: Boolean) {
        preferences.edit { putBoolean("swap_dpad_and_stick", enabled) }
    }

    override fun getRewindSpeed(): Float {
        val raw = if (preferences.contains("rewind_speed")) {
            preferences.getFloatCompat("rewind_speed", 1.0f)
        } else {
            1.0f
        }
        return raw.coerceIn(0.5f, 4.0f)
    }

    override fun setRewindSpeed(speed: Float) {
        preferences.edit { putFloat("rewind_speed", speed.coerceIn(0.5f, 4.0f)) }
    }
}
