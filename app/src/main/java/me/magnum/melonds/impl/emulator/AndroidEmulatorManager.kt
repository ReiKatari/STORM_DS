package me.magnum.melonds.impl.emulator
import me.magnum.melonds.multiplayer.MultiplayerSession
import me.magnum.melonds.multiplayer.phantom.PhantomPlayer

import android.content.Context
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.net.Uri
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.magnum.melonds.MelonDSAndroidInterface
import me.magnum.melonds.MelonEmulator
import me.magnum.melonds.MelonRomDecryptor
import me.magnum.melonds.impl.NusDSiWareMetadataRepository
import me.magnum.melonds.impl.StormDeviceSystemInfoReporter
import me.magnum.melonds.common.PermissionHandler
import me.magnum.melonds.common.romprocessors.CompressedRomFileProcessor
import me.magnum.melonds.common.romprocessors.RomFileProcessorFactory
import me.magnum.melonds.common.runtime.ScreenshotFrameBufferProvider
import me.magnum.melonds.utils.NdsHeaderParser
import me.magnum.melonds.domain.model.Cheat
import me.magnum.melonds.domain.model.ConsoleType
import me.magnum.melonds.domain.model.DSiProfile
import me.magnum.melonds.domain.model.EmulatorConfiguration
import me.magnum.melonds.domain.model.FrameskipConfiguration
import me.magnum.melonds.domain.model.MicSource
import me.magnum.melonds.domain.model.VideoRenderer
import me.magnum.melonds.domain.model.ConfigurationDirResult
import me.magnum.melonds.domain.model.dsinand.DSiWareTitleFileType
import me.magnum.melonds.domain.model.dsinand.ImportDSiWareTitleResult
import me.magnum.melonds.domain.model.dsinand.OpenDSiNandResult
import me.magnum.melonds.domain.model.emulator.EmulatorEvent
import me.magnum.melonds.domain.model.emulator.FirmwareLaunchResult
import me.magnum.melonds.domain.model.emulator.RomLaunchResult
import me.magnum.melonds.domain.model.retroachievements.GameAchievementData
import me.magnum.melonds.domain.model.retroachievements.RAEvent
import me.magnum.melonds.domain.model.retroachievements.RaNativePendingRetryResult
import me.magnum.melonds.domain.model.retroachievements.RARuntimeBridgeConfig
import me.magnum.melonds.domain.model.rom.Rom
import me.magnum.melonds.domain.model.rom.config.RomGbaSlotConfig
import me.magnum.melonds.domain.model.rom.config.RuntimeConsoleType
import me.magnum.melonds.domain.model.rom.config.RuntimeEnum
import me.magnum.melonds.domain.services.DSiNandManager
import me.magnum.melonds.domain.repositories.SettingsRepository
import me.magnum.melonds.domain.services.EmulatorManager
import me.magnum.melonds.impl.ShaderCompileTimeStore
import me.magnum.melonds.impl.camera.DSiCameraSourceMultiplexer
import me.magnum.melonds.impl.compat.GameCompatibilityManager
import me.magnum.melonds.ui.emulator.rewind.model.RewindSaveState
import me.magnum.melonds.ui.emulator.rewind.model.RewindWindow
import java.io.File
import java.nio.ByteBuffer

class AndroidEmulatorManager(
    private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val sramProvider: SramProvider,
    private val screenshotFrameBufferProvider: ScreenshotFrameBufferProvider,
    private val romFileProcessorFactory: RomFileProcessorFactory,
    private val permissionHandler: PermissionHandler,
    private val cameraManager: DSiCameraSourceMultiplexer,
    private val emulatorSession: EmulatorSession,
    private val dsiNandManager: DSiNandManager,
    private val shaderCompileTimeStore: ShaderCompileTimeStore,
    private val configurationDirectoryVerifier: me.magnum.melonds.domain.services.ConfigurationDirectoryVerifier,
) : EmulatorManager {
    companion object {
        private const val TAG = "AndroidEmulatorManager"
        private const val RA_SUBMISSION_TAG = "RASubmission"
        private const val GBAModeNotSupported = 2
        private const val BadExceptionRegion = 3
        private const val PowerOff = 4
        private const val WirelessUnsupported = 5

        fun shouldUseCustomBios(baseUseCustomBios: Boolean, consoleType: ConsoleType): Boolean =
            baseUseCustomBios || consoleType == ConsoleType.DSi
    }

    class RetroAchievementsSetupException(val reason: Int) : RuntimeException("RetroAchievements runtime setup failed (reason=)") {
        val isResponseTooLarge get() = reason == REASON_RESPONSE_TOO_LARGE

        companion object {
            const val REASON_RESPONSE_TOO_LARGE = 1
        }
    }
    private data class ActiveDsiWareSession(
        val rom: Rom,
        val titleId: Long,
        val titleIdHex: String,
        val sramUri: Uri,
        val cachePublicSaveFile: File?,
        val cacheExecutableFile: File? = null,
        val isTemporaryInjected: Boolean,
        val configuration: EmulatorConfiguration,
        val fileType: DSiWareTitleFileType = DSiWareTitleFileType.PUBLIC_SAV,
        val cacheSaveInitialModified: Long = cachePublicSaveFile?.lastModified() ?: 0L,
        val cacheSaveInitialCrc32: Long? = null,
    )

    private val coroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val nativeLifecycleMutex = Mutex()
    private val sessionControlLock = Any()
    private var activeNandSession: DSiNandManager.Session? = null
    private var activeDsiProfile: DSiProfile? = null
    private val _emulatorEvents = MutableSharedFlow<EmulatorEvent>(extraBufferCapacity = 256)
    override val emulatorEvents: Flow<EmulatorEvent> = _emulatorEvents.asSharedFlow()

    private val achievementsSharedFlow = MutableSharedFlow<RAEvent>(replay = 0, extraBufferCapacity = 256)
    private val dsiWareSessionLock = Any()
    @Volatile
    private var activeDsiWareSession: ActiveDsiWareSession? = null
    @Volatile private var leaderboardDiagnosticsEnabled = false
    @Volatile private var isEmulationPaused = false
    @Volatile private var activeSlowMotionMultiplier: Float? = null

    fun setSlowMotionMultiplier(multiplier: Float?) {
        activeSlowMotionMultiplier = multiplier?.takeIf { it > 0f && !it.isNaN() }
    }

    private fun startNativeEmulation(startPaused: Boolean) {
        isEmulationPaused = startPaused
        MelonEmulator.startEmulation(startPaused = startPaused)
    }

    private fun stopNativeEmulation() {
        isEmulationPaused = false
        activeSlowMotionMultiplier = null
        MelonEmulator.stopEmulation()
    }
    private val leaderboardTrackerUpdateLogLimiter = LeaderboardTrackerUpdateLogLimiter()

    private val messageQueue = EmulatorMessageQueue { type, data ->
        when (type) {
            EmulatorEventType.EventRumbleStart -> _emulatorEvents.tryEmit(EmulatorEvent.RumbleStart(data.getInt()))
            EmulatorEventType.EventRumbleStop -> _emulatorEvents.tryEmit(EmulatorEvent.RumbleStop)
            EmulatorEventType.EventEmulatorStop -> getStopReason(data.getInt())?.let { _emulatorEvents.tryEmit(EmulatorEvent.Stop(it)) }
            EmulatorEventType.EventRendererInitFailed -> getRenderer(data.getInt())?.let { _emulatorEvents.tryEmit(EmulatorEvent.RendererInitFailed(it)) }
            EmulatorEventType.EventVulkanCompileProgress -> _emulatorEvents.tryEmit(
                EmulatorEvent.VulkanCompileProgress(
                    stageId = data.getInt(),
                    current = data.getInt(),
                    total = data.getInt(),
                )
            )
            EmulatorEventType.EventRAAchievementPrimed -> achievementsSharedFlow.tryEmit(RAEvent.OnAchievementPrimed(data.getLong()))
            EmulatorEventType.EventRAAchievementTriggered -> achievementsSharedFlow.tryEmit(RAEvent.OnAchievementTriggered(data.getLong()))
            EmulatorEventType.EventRAAchievementUnprimed -> achievementsSharedFlow.tryEmit(RAEvent.OnAchievementUnPrimed(data.getLong()))
            EmulatorEventType.EventRAAchievementProgressUpdated -> {
                val event = RAEvent.OnAchievementProgressUpdated(
                    achievementId = data.getLong(),
                    current = data.getInt(),
                    target = data.getInt(),
                    progress = RetroAchievementsEventDecoder.readFixedSlotString(
                        data,
                        RetroAchievementsEventDecoder.DISPLAY_SLOT_BYTES,
                    ),
                )
                achievementsSharedFlow.tryEmit(event)
            }
            EmulatorEventType.EventRAGameCompleted -> achievementsSharedFlow.tryEmit(RAEvent.OnGameCompleted(data.getLong()))
            EmulatorEventType.EventRASubsetCompleted -> achievementsSharedFlow.tryEmit(RAEvent.OnSubsetCompleted(data.getLong()))
            EmulatorEventType.EventRAServerError -> {
                val event = RAEvent.OnServerError(
                    relatedId = data.getLong(),
                    resultCode = data.getInt(),
                    api = RetroAchievementsEventDecoder.readFixedSlotString(
                        data,
                        RetroAchievementsEventDecoder.DISPLAY_SLOT_BYTES,
                    ),
                    message = RetroAchievementsEventDecoder.readFixedSlotString(
                        data,
                        RetroAchievementsEventDecoder.SERVER_MESSAGE_SLOT_BYTES,
                    ),
                )
                achievementsSharedFlow.tryEmit(event)
            }
            EmulatorEventType.EventRADisconnected -> achievementsSharedFlow.tryEmit(RAEvent.OnDisconnected)
            EmulatorEventType.EventRAReconnected -> achievementsSharedFlow.tryEmit(RAEvent.OnReconnected)
            EmulatorEventType.EventRALeaderboardAttemptStarted -> {
                val event = RAEvent.OnLeaderboardAttemptStarted(
                    leaderboardId = data.long,
                    attemptId = data.long,
                    eventSequence = data.long,
                )
                leaderboardTrackerUpdateLogLimiter.reset(event.leaderboardId, event.attemptId)
                logLeaderboardJni("STARTED", event.leaderboardId, event.attemptId, event.eventSequence)
                achievementsSharedFlow.tryEmit(event)
            }
            EmulatorEventType.EventRALeaderboardAttemptUpdated -> {
                val leaderboardId = data.long
                val attemptId = data.long
                val eventSequence = data.long
                val trackerShown = data.int != 0
                val event = RAEvent.OnLeaderboardAttemptUpdated(
                    leaderboardId = leaderboardId,
                    attemptId = attemptId,
                    eventSequence = eventSequence,
                    formattedValue = RetroAchievementsEventDecoder.readFixedSlotString(
                        data,
                        RetroAchievementsEventDecoder.DISPLAY_SLOT_BYTES,
                    ),
                    trackerShown = trackerShown,
                )
                if (event.trackerShown) {
                    leaderboardTrackerUpdateLogLimiter.reset(event.leaderboardId, event.attemptId)
                    logLeaderboardJni(
                        "TRACKER_SHOW",
                        event.leaderboardId,
                        event.attemptId,
                        event.eventSequence,
                        "tracker_display=${event.formattedValue}",
                    )
                } else {
                    val logDecision = leaderboardTrackerUpdateLogLimiter.observe(event.leaderboardId, event.attemptId)
                    if (logDecision.shouldLog) {
                        logLeaderboardJni(
                            "TRACKER_UPDATE",
                            event.leaderboardId,
                            event.attemptId,
                            event.eventSequence,
                            "tracker_display=${event.formattedValue} " +
                                "tracker_update_index=${logDecision.updateIndex} " +
                                "suppressed_updates=${logDecision.suppressedUpdates}",
                        )
                    }
                }
                achievementsSharedFlow.tryEmit(event)
            }
            EmulatorEventType.EventRALeaderboardAttemptCanceled -> {
                val event = RAEvent.OnLeaderboardAttemptCancelled(data.long, data.long, data.long)
                leaderboardTrackerUpdateLogLimiter.reset(event.leaderboardId, event.attemptId)
                logLeaderboardJni("CANCELED", event.leaderboardId, event.attemptId, event.eventSequence)
                achievementsSharedFlow.tryEmit(event)
            }
            EmulatorEventType.EventRALeaderboardAttemptCompleted -> {
                val event = RAEvent.OnLeaderboardAttemptCompleted(
                    leaderboardId = data.getLong(),
                    value = data.getInt(),
                    formattedValue = RetroAchievementsEventDecoder.readFixedSlotString(
                        data,
                        RetroAchievementsEventDecoder.DISPLAY_SLOT_BYTES,
                    ),
                )
                achievementsSharedFlow.tryEmit(event)
            }
            EmulatorEventType.EventRAAchievementProgressIndicatorHidden -> achievementsSharedFlow.tryEmit(RAEvent.OnAchievementProgressHidden(data.getLong()))
            EmulatorEventType.EventRALeaderboardTrackerHidden -> {
                val event = RAEvent.OnLeaderboardTrackerHidden(data.long, data.long, data.long)
                leaderboardTrackerUpdateLogLimiter.reset(event.leaderboardId, event.attemptId)
                logLeaderboardJni("TRACKER_HIDE", event.leaderboardId, event.attemptId, event.eventSequence)
                achievementsSharedFlow.tryEmit(event)
            }
            EmulatorEventType.EventRALeaderboardAttemptSubmitted -> {
                val event = RAEvent.OnLeaderboardAttemptSubmitted(
                    leaderboardId = data.long,
                    attemptId = data.long,
                    eventSequence = data.long,
                    trackerDisplay = RetroAchievementsEventDecoder.readFixedSlotString(
                        data,
                        RetroAchievementsEventDecoder.DISPLAY_SLOT_BYTES,
                    ),
                )
                logLeaderboardJni("SUBMITTED", event.leaderboardId, event.attemptId, event.eventSequence, "tracker_display=${event.trackerDisplay}")
                achievementsSharedFlow.tryEmit(event)
            }
            EmulatorEventType.EventRALeaderboardScoreboard -> {
                val event = RAEvent.OnLeaderboardScoreboard(
                    leaderboardId = data.long,
                    attemptId = data.long,
                    eventSequence = data.long,
                    newRank = Integer.toUnsignedLong(data.int),
                    numEntries = Integer.toUnsignedLong(data.int),
                    submittedScore = RetroAchievementsEventDecoder.readFixedSlotString(
                        data,
                        RetroAchievementsEventDecoder.DISPLAY_SLOT_BYTES,
                    ),
                    bestScore = RetroAchievementsEventDecoder.readFixedSlotString(
                        data,
                        RetroAchievementsEventDecoder.DISPLAY_SLOT_BYTES,
                    ),
                )
                leaderboardTrackerUpdateLogLimiter.reset(event.leaderboardId, event.attemptId)
                logLeaderboardJni(
                    "SCOREBOARD",
                    event.leaderboardId,
                    event.attemptId,
                    event.eventSequence,
                    "submitted_score=${event.submittedScore} best_score=${event.bestScore} rank=${event.newRank} num_entries=${event.numEntries}",
                )
                achievementsSharedFlow.tryEmit(event)
            }
            EmulatorEventType.EventRALeaderboardSubmissionFailed -> {
                val event = RAEvent.OnLeaderboardSubmissionFailed(
                    leaderboardId = data.long,
                    attemptId = data.long,
                    eventSequence = data.long,
                    resultCode = data.int,
                    message = RetroAchievementsEventDecoder.readFixedSlotString(
                        data,
                        RetroAchievementsEventDecoder.LEADERBOARD_ERROR_MESSAGE_SLOT_BYTES,
                    ),
                )
                leaderboardTrackerUpdateLogLimiter.reset(event.leaderboardId, event.attemptId)
                logLeaderboardJni("SERVER_ERROR", event.leaderboardId, event.attemptId, event.eventSequence, "result=${event.resultCode}")
                achievementsSharedFlow.tryEmit(event)
            }
            EmulatorEventType.EventRALeaderboardRuntimeReset -> {
                val event = RAEvent.OnLeaderboardRuntimeReset(attemptFloor = data.long)
                leaderboardTrackerUpdateLogLimiter.resetAll()
                if (leaderboardDiagnosticsEnabled) {
                    Log.i(
                        RA_SUBMISSION_TAG,
                        "event_type=jni_event_received jni_event=RUNTIME_RESET attempt_floor=${event.attemptFloor}",
                    )
                }
                achievementsSharedFlow.tryEmit(event)
            }
            EmulatorEventType.EventRAPendingSubmissionAdded -> {
                RetroAchievementsEventDecoder.readPendingSubmissionAdded(data)?.let {
                    achievementsSharedFlow.tryEmit(it)
                }
            }
            EmulatorEventType.EventRAPendingSubmissionResolved -> {
                RetroAchievementsEventDecoder.readPendingSubmissionResolved(data)?.let {
                    achievementsSharedFlow.tryEmit(it)
                }
            }
            EmulatorEventType.EventRAPendingSubmissionBarrier -> {
                RetroAchievementsEventDecoder.readPendingSubmissionBarrier(data)?.let {
                    achievementsSharedFlow.tryEmit(it)
                }
            }
        }
    }

    private fun getCompressedRomProcessor(rom: Rom): CompressedRomFileProcessor? {
        val byName = romFileProcessorFactory.getFileRomProcessorForFileName(rom.fileName)
        if (byName is CompressedRomFileProcessor) {
            return byName
        }
        val byDoc = DocumentFile.fromSingleUri(context, rom.uri)?.let(romFileProcessorFactory::getFileRomProcessorForDocument)
        return byDoc as? CompressedRomFileProcessor
    }

    private suspend fun resolvePlayableRomUri(rom: Rom): Uri? {
        val compressedProcessor = getCompressedRomProcessor(rom)
        return if (compressedProcessor != null) {
            compressedProcessor.getRealRomUri(rom)
        } else {
            rom.uri
        }
    }

    private suspend fun isRealDsiWareTitle(rom: Rom): Boolean {
        if (rom.isInstalledDsiWareShortcut || rom.installedDsiWareTitleId != null || rom.uri.scheme == Rom.INSTALLED_DSIWARE_URI_SCHEME || rom.fileName.endsWith(".dsi", ignoreCase = true) || rom.uri.path?.endsWith(".dsi", ignoreCase = true) == true) {
            return true
        }
        if (rom.isDsiEnhanced) {
            return false
        }
        val romGc0 = rom.gameCode.getOrNull(0)
        if (rom.isDsiWareTitle || romGc0 == 'K' || romGc0 == 'H' || romGc0 == '4') {
            return true
        }
        val targetUri = resolvePlayableRomUri(rom) ?: return false
        return NdsHeaderParser.readHeader(context, targetUri, maxBytes = 0x240, minBytes = 0x160)
            ?.isDsiWare
            ?: rom.isDsiWareTitle
    }

    private fun beginNandSession(profile: DSiProfile?) = synchronized(sessionControlLock) {
        if (activeNandSession != null) {
            runCatching { activeNandSession?.close() }
            activeNandSession = null
            activeDsiProfile = null
        }
        activeDsiProfile = profile
        activeNandSession = dsiNandManager.acquireSession()
    }

    private suspend fun <T> withNandSession(
        configuration: EmulatorConfiguration,
        block: suspend DSiNandManager.() -> T,
    ): T? {
        val session = synchronized(sessionControlLock) {
            activeNandSession ?: dsiNandManager.acquireSession()?.also { activeNandSession = it }
        }
        return if (session != null) {
            session.withNand(configuration, block)
        } else {
            dsiNandManager.withNand(configuration, block)
        }
    }

    private fun releaseNandSession() {
        val session = synchronized(sessionControlLock) {
            activeDsiProfile = null
            activeNandSession.also { activeNandSession = null }
        }
        runCatching { session?.close() }
    }

    override suspend fun loadRom(rom: Rom, cheats: List<Cheat>): RomLaunchResult {
        return withContext(Dispatchers.IO) {
            nativeLifecycleMutex.withLock {
                val effectiveProfile = rom.resolvedDsiProfile ?: settingsRepository.getDsiProfile()
                beginNandSession(effectiveProfile)
                var successful = false
                try {
                    val result = loadRomInternal(rom, cheats)
                    successful = result is RomLaunchResult.LaunchSuccessful
                    result
                } finally {
                    if (!successful) {
                        releaseNandSession()
                    }
                }
            }
        }
    }

    private suspend fun loadRomInternal(rom: Rom, cheats: List<Cheat>): RomLaunchResult {
        return withContext(Dispatchers.IO) {
            try {
                currentCoroutineContext().ensureActive()
                val isDsiWare = rom.isDsiWareTitle || isRealDsiWareTitle(rom)

                val dsiBiosResult = configurationDirectoryVerifier.checkDsiConfigurationDirectory(activeDsiProfile)
                Log.w(TAG, "loadRom: CHECK rom='${rom.name}' isDsiWare=$isDsiWare (shortcut=${rom.isInstalledDsiWareShortcut}, isDsiWareTitle=${rom.isDsiWareTitle}) dsiBios=${dsiBiosResult.status}")

                if (isDsiWare) {
                    if (dsiBiosResult.status == ConfigurationDirResult.Status.VALID) {
                        Log.i(TAG, "loadRom: Routing DSiWare '${rom.name}' to DSi NAND launch environment")
                        return@withContext loadDsiWare(rom, cheats)
                    }
                }

                // Fast-path: If the ROM is a standard NDS/DSi file (not an archive), bypass slow DocumentFile SAF queries
                val compressedProcessor = getCompressedRomProcessor(rom)
                val romUri = if (compressedProcessor != null) {
                    compressedProcessor.getRealRomUri(rom) ?: return@withContext RomLaunchResult.LaunchFailedRomNotSupported
                } else {
                    rom.uri
                }
                currentCoroutineContext().ensureActive()
                val sram = try {
                    PhantomPlayer.current?.save ?: sramProvider.getSramForRom(rom)
                } catch (exception: SramLoadException) {
                    return@withContext RomLaunchResult.LaunchFailedSramProblem(exception)
                }

                val emulatorConfiguration = getRomEmulatorConfiguration(
                    rom = rom,
                    precheckedIsDsiWare = isDsiWare,
                    precheckedDsiBiosValid = dsiBiosResult.status == ConfigurationDirResult.Status.VALID,
                )
                    .withPreparedDldiConfiguration()
                currentCoroutineContext().ensureActive()
                setupEmulator(emulatorConfiguration, rom.config.customVulkanDriverName)

                val gbaSlotRomConfig = rom.config.gbaSlotConfig
                val gbaSlotType = when (gbaSlotRomConfig) {
                    RomGbaSlotConfig.None -> MelonEmulator.GbaSlotType.NONE
                    is RomGbaSlotConfig.GbaRom -> MelonEmulator.GbaSlotType.GBA_ROM
                    RomGbaSlotConfig.MemoryExpansion -> MelonEmulator.GbaSlotType.MEMORY_EXPANSION
                    RomGbaSlotConfig.RumblePak -> MelonEmulator.GbaSlotType.RUMBLE_PAK
                    RomGbaSlotConfig.AnalogInput -> MelonEmulator.GbaSlotType.ANALOG_INPUT
                    RomGbaSlotConfig.MotionPakHomebrew -> MelonEmulator.GbaSlotType.MOTION_PAK_HOMEBREW
                    RomGbaSlotConfig.MotionPakRetail -> MelonEmulator.GbaSlotType.MOTION_PAK_RETAIL
                }
                Log.w(TAG, "loadRom: rom='${rom.name}' gbaSlotType=${gbaSlotType.name}")

                if (emulatorConfiguration.consoleType == ConsoleType.DSi && isDsiWare) {
                    try {
                        val titleId = extractDsiWareTitleId(rom, romUri)
                        if (titleId != null) {
                            val header = NdsHeaderParser.readHeader(context, romUri, maxBytes = 0x1000, minBytes = 0x160)
                            if (header != null) {
                                withNandSession(emulatorConfiguration) {
                                    val tmd = NusDSiWareMetadataRepository.createTmd(
                                        categoryId = 0x00030004u,
                                        titleId = titleId.toUInt(),
                                        publicSaveSize = header.publicSaveSize,
                                        privateSaveSize = header.privateSaveSize,
                                        titleVersion = header.romVersion,
                                    )
                                    ensureTitleSaveStructure(titleId, header.rawBytes, tmd)
                                }
                            }
                        }
                    } catch (e: Throwable) {
                        Log.w(TAG, "loadRom: safety NAND structure preparation error", e)
                    }
                }

                MelonEmulator.startBootDiagnosticCapture()
                var loadResult = MelonEmulator.loadRom(
                    romUri = romUri,
                    sramUri = sram,
                    gbaSlotType = gbaSlotType,
                    gbaRomUri = (gbaSlotRomConfig as? RomGbaSlotConfig.GbaRom)?.romPath,
                    gbaSramUri = (gbaSlotRomConfig as? RomGbaSlotConfig.GbaRom)?.savePath
                )

                currentCoroutineContext().ensureActive()

                // Fallback: If loading failed in DSi mode, retry immediately in standard DS mode
                if (loadResult.isTerminal && isActive && emulatorConfiguration.consoleType == ConsoleType.DSi) {
                    Log.w(TAG, "Loading ROM '${rom.name}' in DSi mode failed ($loadResult), attempting fallback in DS mode")
                    val fallbackConfig = emulatorConfiguration.copy(
                        consoleType = ConsoleType.DS,
                        useCustomBios = false,
                        showBootScreen = false
                    )
                    setupEmulator(fallbackConfig, rom.config.customVulkanDriverName)
                    val retryResult = MelonEmulator.loadRom(
                        romUri = romUri,
                        sramUri = sram,
                        gbaSlotType = gbaSlotType,
                        gbaRomUri = (gbaSlotRomConfig as? RomGbaSlotConfig.GbaRom)?.romPath,
                        gbaSramUri = (gbaSlotRomConfig as? RomGbaSlotConfig.GbaRom)?.savePath
                    )
                    currentCoroutineContext().ensureActive()
                    if (!retryResult.isTerminal && isActive) {
                        messageQueue.start()
                        val vulkanFailedResult = ensureVulkanOrFallbackToGl(
                            rom = rom,
                            logTarget = rom.fileName,
                            logContext = "loadRom (Renderer Fallback)",
                            currentConfig = fallbackConfig,
                            includeDiagnosticOnFallback = false,
                        ) {
                            MelonEmulator.loadRom(
                                romUri = romUri,
                                sramUri = sram,
                                gbaSlotType = gbaSlotType,
                                gbaRomUri = (gbaSlotRomConfig as? RomGbaSlotConfig.GbaRom)?.romPath,
                                gbaSramUri = (gbaSlotRomConfig as? RomGbaSlotConfig.GbaRom)?.savePath
                            )
                        }
                        if (vulkanFailedResult != null) {
                            return@withContext RomLaunchResult.LaunchFailed(vulkanFailedResult)
                        }
                        MelonEmulator.setupCheats(cheats.toTypedArray())
                        startNativeEmulation(startPaused = true)
                        delay(10)
                        val nativeDiag = MelonEmulator.stopAndGetBootDiagnostic()
                        val cpuDiag = MelonEmulator.getDetailedEmulationDiagnostic()
                        val fullDiag = "--- Native Boot Diagnostic ---\n$nativeDiag\n--- Emulation CPU and Hardware Diagnostic ---\n$cpuDiag"
                        writeGameExecutionLog(rom, rom.fileName, true, "Fallback boot successful in standard DS FreeBIOS mode\n$fullDiag", "loadRom (DS Fallback)")
                        return@withContext RomLaunchResult.LaunchSuccessful(retryResult != MelonEmulator.LoadResult.SUCCESS_GBA_FAILED)
                    }
                    loadResult = retryResult
                }

                if (loadResult.isTerminal || !isActive) {
                    val nativeDiag = MelonEmulator.stopAndGetBootDiagnostic()
                    val cpuDiag = MelonEmulator.getDetailedEmulationDiagnostic()
                    val fullDiag = "--- Native Boot Diagnostic ---\n$nativeDiag\n--- Emulation CPU and Hardware Diagnostic ---\n$cpuDiag"
                    cameraManager.stopCurrentCameraSource()
                    stopNativeEmulation()
                    messageQueue.stop()
                    writeGameExecutionLog(rom, rom.fileName, false, "loadRom returned terminal error: $loadResult\n$fullDiag", "loadRom")
                    RomLaunchResult.LaunchFailed(loadResult)
                } else {
                    messageQueue.start()
                    val vulkanFailedResult = ensureVulkanOrFallbackToGl(
                        rom = rom,
                        logTarget = rom.fileName,
                        logContext = "loadRom (Renderer Fallback)",
                        currentConfig = emulatorConfiguration,
                        includeDiagnosticOnFallback = true,
                    ) {
                        MelonEmulator.loadRom(
                            romUri = romUri,
                            sramUri = sram,
                            gbaSlotType = gbaSlotType,
                            gbaRomUri = (gbaSlotRomConfig as? RomGbaSlotConfig.GbaRom)?.romPath,
                            gbaSramUri = (gbaSlotRomConfig as? RomGbaSlotConfig.GbaRom)?.savePath
                        )
                    }
                    if (vulkanFailedResult != null) {
                        return@withContext RomLaunchResult.LaunchFailed(vulkanFailedResult)
                    }
                    MelonEmulator.setupCheats(cheats.toTypedArray())
                    startNativeEmulation(startPaused = true)
                    delay(10)
                    val nativeDiag = MelonEmulator.stopAndGetBootDiagnostic()
                    val initialCpuDiag = MelonEmulator.getDetailedEmulationDiagnostic()

                    // Single log write: capture initial + live diagnostic after 2s
                    coroutineScope.launch {
                        delay(2000)
                        val liveCpuDiag = MelonEmulator.getDetailedEmulationDiagnostic()
                        val fullDiag = "--- Native Boot Diagnostic ---\n$nativeDiag\n--- Emulation CPU and Hardware Diagnostic (Live After 2s) ---\n$liveCpuDiag"
                        writeGameExecutionLog(rom, rom.fileName, true, "ROM launch successful in ${emulatorConfiguration.consoleType} mode\n$fullDiag", "loadRom (Live)")
                    }

                    RomLaunchResult.LaunchSuccessful(loadResult != MelonEmulator.LoadResult.SUCCESS_GBA_FAILED)
                }
            } catch (exception: Throwable) {
                if (exception is CancellationException) {
                    throw exception
                }
                Log.e(TAG, "Failed to load ROM '${rom.name}'", exception)
                cameraManager.stopCurrentCameraSource()
                stopNativeEmulation()
                messageQueue.stop()
                writeGameExecutionLog(rom, rom.fileName, false, "Exception during launch: ${exception.message}", "loadRom Exception")
                RomLaunchResult.LaunchFailed(MelonEmulator.LoadResult.NDS_FAILED)
            }
        }
    }

    private fun extractDsiWareTitleId(rom: Rom, resolvedRomUri: Uri = rom.uri): Long? {
        if ((rom.isInstalledDsiWareShortcut || rom.uri.scheme == Rom.INSTALLED_DSIWARE_URI_SCHEME) && rom.installedDsiWareTitleId != null && rom.installedDsiWareTitleId > 0L) {
            return rom.installedDsiWareTitleId
        }
        return NdsHeaderParser.readHeader(context, resolvedRomUri, maxBytes = 0x240, minBytes = 0x10)
            ?.titleIdFromGameCode
    }

    private suspend fun loadDsiWare(rom: Rom, cheats: List<Cheat>): RomLaunchResult = withContext(Dispatchers.IO) {
        val dsiStatus = configurationDirectoryVerifier.checkDsiConfigurationDirectory(activeDsiProfile)
        if (dsiStatus.status != ConfigurationDirResult.Status.VALID) {
            writeGameExecutionLog(rom, rom.fileName, false, "DSi custom BIOS/Firmware/NAND configuration is invalid: ${dsiStatus.status}", "loadDsiWare")
            return@withContext RomLaunchResult.LaunchFailed(MelonEmulator.LoadResult.BIOS_FAILED)
        }

        val isDirectRomFile = !rom.isInstalledDsiWareShortcut && rom.uri.scheme != Rom.INSTALLED_DSIWARE_URI_SCHEME
        val playableRomUri = if (isDirectRomFile) {
            resolvePlayableRomUri(rom) ?: return@withContext RomLaunchResult.LaunchFailedRomNotFound
        } else {
            rom.uri
        }

        val titleId = extractDsiWareTitleId(rom, playableRomUri) ?: return@withContext RomLaunchResult.LaunchFailedRomNotFound
        val titleIdHex = titleId.toDsiWareTitleIdHex()

        val sram = try {
            PhantomPlayer.current?.save ?: sramProvider.getSramForRom(rom)
        } catch (exception: SramLoadException) {
            writeGameExecutionLog(rom, titleIdHex, false, "SRAM Load Exception: ${exception.message}", "loadDsiWare")
            return@withContext RomLaunchResult.LaunchFailedSramProblem(exception)
        }

        var directPrimaryFileType = DSiWareTitleFileType.PUBLIC_SAV
        if (isDirectRomFile) {
            currentCoroutineContext().ensureActive()
            val emulatorConfiguration = getRomEmulatorConfiguration(
                rom = rom,
                precheckedIsDsiWare = true,
                precheckedDsiBiosValid = true,
            )
                .copy(
                    consoleType = ConsoleType.DSi,
                    useCustomBios = true,
                    showBootScreen = false,
                    dsiWareAutoloadTitleId = 0L,
                )
                .withPreparedDldiConfiguration()

            val header = NdsHeaderParser.readHeader(context, playableRomUri, maxBytes = 0x1000, minBytes = 0x160)
            val nandOpened = withNandSession(emulatorConfiguration) {
                if (header != null) {
                    val pubSav = header.publicSaveSize
                    val privSav = header.privateSaveSize
                    directPrimaryFileType = if (pubSav > 0u || privSav == 0u) {
                        DSiWareTitleFileType.PUBLIC_SAV
                    } else {
                        DSiWareTitleFileType.PRIVATE_SAV
                    }
                    val tmdMetadata = runCatching {
                        NusDSiWareMetadataRepository.createTmd(
                            categoryId = 0x00030004u,
                            titleId = titleId.toUInt(),
                            publicSaveSize = pubSav,
                            privateSaveSize = privSav,
                            titleVersion = header.romVersion,
                            contentSize = 0L,
                            contentSha1 = null,
                        )
                    }.getOrNull()

                    ensureTitleSaveStructure(titleId, header.rawBytes, tmdMetadata)

                    // Ensure TWLFontTable.dat is extracted to /storage/emulated/0/STORM DS/bios/dsi/
                    runCatching {
                        val externalFont = File(android.os.Environment.getExternalStorageDirectory(), "STORM DS/bios/dsi/TWLFontTable.dat")
                        if (!externalFont.exists() || externalFont.length() < 100000L) {
                            externalFont.parentFile?.mkdirs()
                            context.assets.open("bios/dsi/TWLFontTable.dat").use { input ->
                                externalFont.outputStream().use { output -> input.copyTo(output) }
                            }
                            Log.i(TAG, "loadDsiWare: extracted TWLFontTable.dat to external storage (${externalFont.length()} B)")
                        }
                    }

                    // If user has existing valid FAT12 .sav in their save folder, sync it into NAND before launching;
                    // otherwise format valid FAT12 save, write to user sramUri, and sync into NAND.
                    try {
                        val primarySavSize = if (directPrimaryFileType == DSiWareTitleFileType.PRIVATE_SAV) privSav else pubSav
                        val expectedSize = if (primarySavSize > 0u) primarySavSize.toInt() else 64 * 1024
                        val sramBytes = readUserSaveBytes(sram)
                        val isSizeMatching = sramBytes != null && (sramBytes.size == expectedSize || primarySavSize == 0u)

                        if (isSizeMatching && isValidDsiWareFatSave(sramBytes)) {
                            importTitleFile(titleId, directPrimaryFileType, sram)
                            Log.i(TAG, "loadDsiWare: successfully synced valid user FAT12 save (${sramBytes?.size} B, $directPrimaryFileType) into NAND title=$titleIdHex")
                        } else {
                            val existingOnNand = runCatching {
                                listTitles().any { (it.titleId and 0xFFFFFFFFL) == (titleId and 0xFFFFFFFFL) }
                            }.getOrDefault(false)
                            val exportedFromNand = if (existingOnNand) {
                                exportTitleFile(titleId, directPrimaryFileType, sram)
                            } else {
                                false
                            }
                            val nandExportedBytes = if (exportedFromNand) readUserSaveBytes(sram) else null
                            if (exportedFromNand && isValidDsiWareFatSave(nandExportedBytes)) {
                                Log.i(TAG, "loadDsiWare: exported existing NAND save (${nandExportedBytes?.size} B, $directPrimaryFileType) to user sram=$sram")
                            } else {
                                val validFatBytes = createFormattedFat12(expectedSize)
                                openTruncatedOutputStream(sram)?.use { output -> output.write(validFatBytes) }
                                Log.i(TAG, "loadDsiWare: formatted and wrote valid FAT12 save (${validFatBytes.size} B, $directPrimaryFileType) to user sram=$sram")
                                importTitleFile(titleId, directPrimaryFileType, sram)
                            }
                        }
                    } catch (e: Throwable) {
                        Log.w(TAG, "loadDsiWare: error syncing user save into NAND", e)
                    }
                }
                true
            }
            if (nandOpened != true) {
                Log.w(TAG, "loadDsiWare: failed to open NAND title=$titleIdHex profile=${activeDsiProfile?.id}")
                writeGameExecutionLog(rom, titleIdHex, false, "Failed to open NAND for profile=${activeDsiProfile?.id}", "loadDsiWare")
                return@withContext RomLaunchResult.LaunchFailed(MelonEmulator.LoadResult.BIOS_FAILED)
            }

            currentCoroutineContext().ensureActive()

            setupEmulator(emulatorConfiguration, rom.config.customVulkanDriverName)

            Log.i(TAG, "loadDsiWare: direct booting title $titleIdHex in DSi mode directly from ${rom.fileName}")
            MelonEmulator.startBootDiagnosticCapture()
            val loadResult = MelonEmulator.loadRom(
                romUri = playableRomUri,
                sramUri = sram,
                gbaSlotType = MelonEmulator.GbaSlotType.NONE,
                gbaRomUri = null,
                gbaSramUri = null,
            )
            currentCoroutineContext().ensureActive()
            if (loadResult.isTerminal && isActive) {
                Log.w(TAG, "loadDsiWare: DSi direct launch failed ($loadResult), falling back to standard DS launch for '${rom.name}'")
                val fallbackConfig = emulatorConfiguration.copy(
                    consoleType = ConsoleType.DS,
                    useCustomBios = false,
                    showBootScreen = false,
                    dsiWareAutoloadTitleId = 0L,
                )
                setupEmulator(fallbackConfig, rom.config.customVulkanDriverName)
                val retryResult = MelonEmulator.loadRom(
                    romUri = playableRomUri,
                    sramUri = sram,
                    gbaSlotType = MelonEmulator.GbaSlotType.NONE,
                    gbaRomUri = null,
                    gbaSramUri = null,
                )
                currentCoroutineContext().ensureActive()
                if (!retryResult.isTerminal && isActive) {
                    messageQueue.start()
                    val vulkanFailedResult = ensureVulkanOrFallbackToGl(
                        rom = rom,
                        logTarget = titleIdHex,
                        logContext = "loadDsiWare (Renderer Fallback)",
                        currentConfig = fallbackConfig,
                        includeDiagnosticOnFallback = false,
                    ) {
                        MelonEmulator.loadRom(
                            romUri = playableRomUri,
                            sramUri = sram,
                            gbaSlotType = MelonEmulator.GbaSlotType.NONE,
                            gbaRomUri = null,
                            gbaSramUri = null,
                        )
                    }
                    if (vulkanFailedResult != null) {
                        return@withContext RomLaunchResult.LaunchFailed(vulkanFailedResult)
                    }
                    MelonEmulator.setupCheats(cheats.toTypedArray())
                    activeDsiWareSession = null
                    startNativeEmulation(startPaused = true)
                    delay(10)
                    val nativeDiag = MelonEmulator.stopAndGetBootDiagnostic()
                    val cpuDiag = MelonEmulator.getDetailedEmulationDiagnostic()
                    val fullDiag = "--- Native Boot Diagnostic ---\n$nativeDiag\n--- Emulation CPU and Hardware Diagnostic ---\n$cpuDiag"
                    writeGameExecutionLog(rom, titleIdHex, true, "Fallback boot successful in standard DS mode\n$fullDiag", "loadDsiWare (DS Fallback)")
                    return@withContext RomLaunchResult.LaunchSuccessful(true)
                }

                val diag = MelonEmulator.stopAndGetBootDiagnostic()
                cameraManager.stopCurrentCameraSource()
                stopNativeEmulation()
                messageQueue.stop()
                writeGameExecutionLog(rom, titleIdHex, false, "loadRom returned terminal error: $loadResult\n--- Native Boot Diagnostic ---\n$diag", "loadDsiWare")
                return@withContext RomLaunchResult.LaunchFailed(loadResult)
            }

            messageQueue.start()
            val vulkanFailedResult = ensureVulkanOrFallbackToGl(
                rom = rom,
                logTarget = titleIdHex,
                logContext = "loadDsiWare (Renderer Fallback)",
                currentConfig = emulatorConfiguration,
                includeDiagnosticOnFallback = true,
            ) {
                MelonEmulator.loadRom(
                    romUri = playableRomUri,
                    sramUri = sram,
                    gbaSlotType = MelonEmulator.GbaSlotType.NONE,
                    gbaRomUri = null,
                    gbaSramUri = null,
                )
            }
            if (vulkanFailedResult != null) {
                return@withContext RomLaunchResult.LaunchFailed(vulkanFailedResult)
            }

            MelonEmulator.setupCheats(cheats.toTypedArray())
            activeDsiWareSession = ActiveDsiWareSession(
                rom = rom,
                titleId = titleId,
                titleIdHex = titleIdHex,
                sramUri = sram,
                cachePublicSaveFile = null,
                cacheExecutableFile = null,
                isTemporaryInjected = false,
                configuration = emulatorConfiguration,
                fileType = directPrimaryFileType,
            )
            startNativeEmulation(startPaused = true)
            delay(10)
            val nativeDiag = MelonEmulator.stopAndGetBootDiagnostic()
            writeGameExecutionLog(rom, titleIdHex, true, "DSiWare direct boot successful in DSi mode (NAND-synced)\n--- Native Boot Diagnostic ---\n$nativeDiag", "loadDsiWare")
            return@withContext RomLaunchResult.LaunchSuccessful(isGbaLoadSuccessful = true)
        }

        val profileSubdir = activeDsiProfile?.id ?: "default"
        val extRoot = runCatching { android.os.Environment.getExternalStorageDirectory() }.getOrNull()
        val shortcutCacheDir = if (extRoot != null) {
            File(extRoot, "STORM DS/cache/installed_dsiware/$profileSubdir").apply { mkdirs() }
        } else {
            File(context.cacheDir, "installed_dsiware/$profileSubdir").apply { mkdirs() }
        }
        val executableFile = File(shortcutCacheDir, "$titleIdHex.app")
        val saveFile = File(shortcutCacheDir, "$titleIdHex.public.sav")

        var isTemp = false
        var hasPublicSave = false
        var hasPrivateSave = false
        var primaryFileType: DSiWareTitleFileType? = null
        val dsiWareBootMode = settingsRepository.getDsiWareBootMode()
        val (showBootScreen, autoloadTitleId) = when (dsiWareBootMode) {
            me.magnum.melonds.domain.model.dsinand.DSiWareBootMode.SYSTEM_MENU -> true to 0L
            me.magnum.melonds.domain.model.dsinand.DSiWareBootMode.AUTOLOAD -> false to titleId
            me.magnum.melonds.domain.model.dsinand.DSiWareBootMode.DIRECT -> false to 0L
        }

        val emulatorConfiguration = getRomEmulatorConfiguration(
            rom = rom,
            precheckedIsDsiWare = true,
            precheckedDsiBiosValid = true,
        )
            .copy(
                consoleType = ConsoleType.DSi,
                useCustomBios = true,
                showBootScreen = showBootScreen,
                dsiWareAutoloadTitleId = autoloadTitleId,
            )
            .withPreparedDldiConfiguration()

        var initialCacheSaveModified = 0L
        var initialCacheSaveCrc32: Long? = null
        val prepResult = withNandSession(emulatorConfiguration) {
            val installedTitle = listTitles().firstOrNull { it.titleId == titleId }
            val installedPrimaryType = if (installedTitle != null) {
                if (installedTitle.hasPublicSavFile()) DSiWareTitleFileType.PUBLIC_SAV
                else if (installedTitle.hasPrivateSavFile()) DSiWareTitleFileType.PRIVATE_SAV
                else DSiWareTitleFileType.PUBLIC_SAV
            } else {
                DSiWareTitleFileType.PUBLIC_SAV
            }
            if (installedTitle != null) {
                // If user has existing valid FAT12 .sav in their save folder, sync it into NAND before launching
                try {
                    val sramBytes = readUserSaveBytes(sram)
                    if (sramBytes != null && isValidDsiWareFatSave(sramBytes)) {
                        importTitleFile(titleId, installedPrimaryType, sram)
                        Log.i(TAG, "loadDsiWare: successfully synced valid user FAT12 save (${sramBytes.size} B, $installedPrimaryType) into NAND title=$titleIdHex")
                    } else {
                        repairTitleSaves(titleId)
                        exportTitleFile(titleId, installedPrimaryType, sram)
                    }
                } catch (e: Throwable) {
                    Log.w(TAG, "loadDsiWare: error syncing user public save with NAND", e)
                }
            }

            // Export executable from NAND for direct boot or copy direct ROM
            executableFile.delete()
            exportTitleExecutable(titleId, executableFile.absolutePath)
            if (!executableFile.exists() || executableFile.length() == 0L) {
                Log.i(TAG, "loadDsiWare: copying direct ROM file as executable fallback for title=$titleIdHex")
                runCatching {
                    context.contentResolver.openInputStream(playableRomUri)?.use { input ->
                        executableFile.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                }
            }

            if (!executableFile.exists() || executableFile.length() == 0L) {
                Log.w(TAG, "loadDsiWare: failed to prepare executable title=$titleIdHex")
                runCatching { executableFile.delete() }
                runCatching { saveFile.delete() }
                writeGameExecutionLog(rom, titleIdHex, false, "Failed to prepare executable for title", "loadDsiWare")
                return@withNandSession false
            }

            val titleNow = listTitles().firstOrNull { it.titleId == titleId }
            hasPublicSave = titleNow?.hasPublicSavFile() ?: false
            hasPrivateSave = titleNow?.hasPrivateSavFile() ?: false
            primaryFileType = if (hasPublicSave) DSiWareTitleFileType.PUBLIC_SAV else if (hasPrivateSave) DSiWareTitleFileType.PRIVATE_SAV else null

            if (primaryFileType != null) {
                val exportedSave = exportTitleFileToPath(
                    titleId = titleId,
                    fileType = primaryFileType!!,
                    filePath = saveFile.absolutePath,
                )
                if (!exportedSave || saveFile.length() == 0L) {
                    runCatching { saveFile.delete() }
                } else {
                    initialCacheSaveModified = saveFile.lastModified()
                    initialCacheSaveCrc32 = computeFileCrc32(saveFile)
                }
            } else {
                runCatching { saveFile.delete() }
            }
            true
        }
        if (prepResult == null) {
            Log.w(TAG, "loadDsiWare: failed to open NAND title=$titleIdHex profile=${activeDsiProfile?.id}")
            writeGameExecutionLog(rom, titleIdHex, false, "Failed to open NAND for profile=${activeDsiProfile?.id}", "loadDsiWare")
            return@withContext RomLaunchResult.LaunchFailed(MelonEmulator.LoadResult.BIOS_FAILED)
        }
        if (!prepResult) {
            return@withContext RomLaunchResult.LaunchFailed(MelonEmulator.LoadResult.NDS_FAILED)
        }

        currentCoroutineContext().ensureActive()

        val targetRomUri = if (executableFile.exists() && executableFile.length() > 0L) {
            Uri.fromFile(executableFile)
        } else {
            playableRomUri
        }

        setupEmulator(emulatorConfiguration, rom.config.customVulkanDriverName)

        Log.i(TAG, "loadDsiWare: booting title $titleIdHex in full DSi mode (isDirectRomFile=$isDirectRomFile)")
        MelonEmulator.startBootDiagnosticCapture()
        val loadResult = MelonEmulator.loadRom(
            romUri = targetRomUri,
            sramUri = Uri.fromFile(saveFile),
            gbaSlotType = MelonEmulator.GbaSlotType.NONE,
            gbaRomUri = null,
            gbaSramUri = null,
        )
        currentCoroutineContext().ensureActive()
        if (loadResult.isTerminal && isActive) {
            Log.w(TAG, "loadDsiWare: DSi launch failed ($loadResult), falling back to standard DS launch for '${rom.name}'")
            val fallbackConfig = emulatorConfiguration.copy(
                consoleType = ConsoleType.DS,
                useCustomBios = false,
                showBootScreen = false,
                dsiWareAutoloadTitleId = 0L,
            )
            setupEmulator(fallbackConfig, rom.config.customVulkanDriverName)
            val retryResult = MelonEmulator.loadRom(
                romUri = playableRomUri,
                sramUri = sram,
                gbaSlotType = MelonEmulator.GbaSlotType.NONE,
                gbaRomUri = null,
                gbaSramUri = null,
            )
            currentCoroutineContext().ensureActive()
            if (!retryResult.isTerminal && isActive) {
                messageQueue.start()
                val vulkanFailedResult = ensureVulkanOrFallbackToGl(
                    rom = rom,
                    logTarget = titleIdHex,
                    logContext = "loadDsiWare (Renderer Fallback)",
                    currentConfig = fallbackConfig,
                    includeDiagnosticOnFallback = false,
                ) {
                    MelonEmulator.loadRom(
                        romUri = playableRomUri,
                        sramUri = sram,
                        gbaSlotType = MelonEmulator.GbaSlotType.NONE,
                        gbaRomUri = null,
                        gbaSramUri = null,
                    )
                }
                if (vulkanFailedResult != null) {
                    runCatching { executableFile.delete() }
                    runCatching { saveFile.delete() }
                    return@withContext RomLaunchResult.LaunchFailed(vulkanFailedResult)
                }
                runCatching { executableFile.delete() }
                runCatching { saveFile.delete() }
                MelonEmulator.setupCheats(cheats.toTypedArray())
                activeDsiWareSession = null
                startNativeEmulation(startPaused = true)
                delay(10)
                val nativeDiag = MelonEmulator.stopAndGetBootDiagnostic()
                val cpuDiag = MelonEmulator.getDetailedEmulationDiagnostic()
                val fullDiag = "--- Native Boot Diagnostic ---\n$nativeDiag\n--- Emulation CPU and Hardware Diagnostic ---\n$cpuDiag"
                writeGameExecutionLog(rom, titleIdHex, true, "Fallback boot successful in standard DS mode\n$fullDiag", "loadDsiWare (DS Fallback)")
                return@withContext RomLaunchResult.LaunchSuccessful(true)
            }

            val diag = MelonEmulator.stopAndGetBootDiagnostic()
            cameraManager.stopCurrentCameraSource()
            stopNativeEmulation()
            messageQueue.stop()
            runCatching { executableFile.delete() }
            runCatching { saveFile.delete() }
            writeGameExecutionLog(rom, titleIdHex, false, "loadRom/bootFirmware returned terminal error: $loadResult\n--- Native Boot Diagnostic ---\n$diag", "loadDsiWare")
            return@withContext RomLaunchResult.LaunchFailed(loadResult)
        }

        messageQueue.start()
        val vulkanFailedResult = ensureVulkanOrFallbackToGl(
            rom = rom,
            logTarget = titleIdHex,
            logContext = "loadDsiWare (Renderer Fallback)",
            currentConfig = emulatorConfiguration,
            includeDiagnosticOnFallback = true,
        ) {
            MelonEmulator.loadRom(
                romUri = targetRomUri,
                sramUri = Uri.fromFile(saveFile),
                gbaSlotType = MelonEmulator.GbaSlotType.NONE,
                gbaRomUri = null,
                gbaSramUri = null,
            )
        }
        if (vulkanFailedResult != null) {
            runCatching { executableFile.delete() }
            runCatching { saveFile.delete() }
            return@withContext RomLaunchResult.LaunchFailed(vulkanFailedResult)
        }

        MelonEmulator.setupCheats(cheats.toTypedArray())
        activeDsiWareSession = ActiveDsiWareSession(
            rom = rom,
            titleId = titleId,
            titleIdHex = titleIdHex,
            sramUri = sram,
            cachePublicSaveFile = if (hasPublicSave || hasPrivateSave) saveFile else null,
            cacheExecutableFile = executableFile,
            isTemporaryInjected = false,
            configuration = emulatorConfiguration,
            fileType = primaryFileType ?: DSiWareTitleFileType.PUBLIC_SAV,
            cacheSaveInitialModified = initialCacheSaveModified,
            cacheSaveInitialCrc32 = initialCacheSaveCrc32,
        )
        startNativeEmulation(startPaused = true)
        delay(10)
        val nativeDiag = MelonEmulator.stopAndGetBootDiagnostic()
        writeGameExecutionLog(rom, titleIdHex, true, "DSiWare direct boot successful in DSi mode (NAND-synced)\n--- Native Boot Diagnostic ---\n$nativeDiag", "loadDsiWare")
        return@withContext RomLaunchResult.LaunchSuccessful(isGbaLoadSuccessful = true)
    }

    private fun writeGameExecutionLog(
        rom: Rom,
        gameCodeOrTitleId: String,
        success: Boolean,
        details: String,
        bootMethod: String = "loadRom",
    ) {
        coroutineScope.launch(Dispatchers.IO) {
            try {
                val dsBiosResult = configurationDirectoryVerifier.checkConsoleConfigurationDirectory(ConsoleType.DS)
                val dsiBiosResult = configurationDirectoryVerifier.checkDsiConfigurationDirectory(activeDsiProfile)
                val renderer = settingsRepository.getCurrentVideoRenderer().name
                val jitEnabled = settingsRepository.isJitEnabled()
                val customBios = settingsRepository.useCustomBios()
                val dsiWareMode = if (rom.isDsiWareTitle || rom.isInstalledDsiWareShortcut) {
                    when (settingsRepository.getDsiWareBootMode()) {
                        me.magnum.melonds.domain.model.dsinand.DSiWareBootMode.DIRECT -> "DIRECT"
                        me.magnum.melonds.domain.model.dsinand.DSiWareBootMode.AUTOLOAD -> "AUTO"
                        me.magnum.melonds.domain.model.dsinand.DSiWareBootMode.SYSTEM_MENU -> "NAND"
                    }
                } else {
                    "DIRECT"
                }

                // 1. Save unified system report (STORM_INFO.txt)
                StormDeviceSystemInfoReporter.saveUnifiedReport(
                    context = context,
                    rom = rom,
                    gameCodeOrTitleId = gameCodeOrTitleId,
                    success = success,
                    details = details,
                    bootMethod = bootMethod,
                    dsBiosStatus = dsBiosResult.status.name,
                    dsiBiosStatus = dsiBiosResult.status.name,
                    videoRenderer = renderer,
                    jitEnabled = jitEnabled,
                    customBiosEnabled = customBios,
                    dsiWareBootMode = dsiWareMode,
                )

                // 2. Save dedicated game log (<filename>.txt)
                StormDeviceSystemInfoReporter.saveGameLog(
                    context = context,
                    rom = rom,
                    mode = dsiWareMode,
                    success = success,
                    details = details,
                    bootMethod = bootMethod,
                    dsBiosStatus = dsBiosResult.status.name,
                    dsiBiosStatus = dsiBiosResult.status.name,
                    videoRenderer = renderer,
                    jitEnabled = jitEnabled,
                    customBiosEnabled = customBios,
                )
            } catch (e: Throwable) {
                Log.w(TAG, "writeGameExecutionLog async error", e)
            }
        }
    }

    private fun Long.toDsiWareTitleIdHex(): String {
        return (this and 0xFFFFFFFFL).toString(16).padStart(8, '0')
    }

    private fun readUserSaveBytes(uri: Uri): ByteArray? {
        return runCatching {
            if (uri.scheme == "file") {
                val path = uri.path ?: return@runCatching null
                val file = File(path)
                if (file.exists() && file.length() >= 512L) file.readBytes() else null
            } else {
                val doc = DocumentFile.fromSingleUri(context, uri)
                if (doc != null && doc.exists() && doc.length() >= 512L) {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                } else null
            }
        }.getOrNull()
    }

    private fun isValidDsiWareFatSave(sramBytes: ByteArray?): Boolean {
        if (sramBytes == null || sramBytes.size < 512) return false
        val boot0 = sramBytes[0].toInt() and 0xFF
        val sig0 = sramBytes[0x1FE].toInt() and 0xFF
        val sig1 = sramBytes[0x1FF].toInt() and 0xFF
        if (sig0 != 0x55 || sig1 != 0xAA) return false
        if (boot0 != 0xEB && boot0 != 0xE9) return false
        val bytesPerSector = (sramBytes[0x0B].toInt() and 0xFF) or ((sramBytes[0x0C].toInt() and 0xFF) shl 8)
        if (bytesPerSector != 512) return false
        val numFats = sramBytes[0x10].toInt() and 0xFF
        if (numFats < 1) return false
        val rootEntries = (sramBytes[0x11].toInt() and 0xFF) or ((sramBytes[0x12].toInt() and 0xFF) shl 8)
        if (rootEntries <= 0) return false
        val sectorsPerFat = (sramBytes[0x16].toInt() and 0xFF) or ((sramBytes[0x17].toInt() and 0xFF) shl 8)
        val sectorsPerCluster = (sramBytes[0x0D].toInt() and 0xFF).coerceAtLeast(1)
        val reservedSectors = ((sramBytes[0x0E].toInt() and 0xFF) or ((sramBytes[0x0F].toInt() and 0xFF) shl 8)).coerceAtLeast(1)
        val totalSectors = sramBytes.size / bytesPerSector
        val rootDirSectors = ((rootEntries * 32) + bytesPerSector - 1) / bytesPerSector
        val approxDataSectors = (totalSectors - reservedSectors - rootDirSectors - numFats).coerceAtLeast(1)
        val totalClusters = (approxDataSectors / sectorsPerCluster).coerceAtLeast(1)
        val isFat16 = totalClusters >= 4086
        val fatBytes = if (isFat16) (totalClusters + 2) * 2 else ((totalClusters + 2) * 3 + 1) / 2
        val requiredSectorsPerFat = ((fatBytes + bytesPerSector - 1) / bytesPerSector).coerceAtLeast(1)
        if (sectorsPerFat < requiredSectorsPerFat) {
            Log.w("AndroidEmulatorManager", "Invalid FAT12/16 save: sectorsPerFat=$sectorsPerFat < required=$requiredSectorsPerFat (size=${sramBytes.size}), will reformat")
            return false
        }

        // If marked FAT16 but should be FAT12 (< 4086 clusters), check if root dir is empty
        if (!isFat16 && sramBytes.size >= 0x3E && sramBytes.copyOfRange(0x36, 0x3B).toString(java.nio.charset.StandardCharsets.US_ASCII) == "FAT16") {
            val rootStart = (reservedSectors + numFats * sectorsPerFat) * bytesPerSector
            val rootEnd = rootStart + rootDirSectors * bytesPerSector
            if (sramBytes.size >= rootEnd) {
                var rootEmpty = true
                for (offset in rootStart until rootEnd step 32) {
                    if (sramBytes[offset] != 0.toByte()) {
                        rootEmpty = false
                        break
                    }
                }
                if (rootEmpty) {
                    Log.i("AndroidEmulatorManager", "Empty mis-formatted FAT16 template detected for size ${sramBytes.size}, will reformat as clean FAT12")
                    return false
                }
            }
        }

        val firstByte = sramBytes[0]
        return sramBytes.any { it != firstByte }
    }

    private fun createFormattedFat12(size: Int): ByteArray {
        val targetSize = if (size < 0x200) 64 * 1024 else size
        val buf = ByteArray(targetSize)
        val bytesPerSector = 512
        val totalSectors = targetSize / bytesPerSector
        val sectorsPerCluster = if (totalSectors > 8192) 8 else if (totalSectors > 1024) 4 else 1
        val reservedSectors = 1
        val numFats = 2
        val rootDirEntries = if (targetSize <= 0x8000) 16 else if (targetSize <= 0x20000) 64 else 128
        val rootDirSectors = ((rootDirEntries * 32) + bytesPerSector - 1) / bytesPerSector

        // Accurate 2-step calculation matching DSi_NAND.cpp (TWL-SDK FAT12 limit: totalClusters < 4086)
        val approxDataSectors = (totalSectors - reservedSectors - rootDirSectors - 2).coerceAtLeast(1)
        val estClusters = (approxDataSectors / sectorsPerCluster).coerceAtLeast(1)
        var isFat16 = estClusters >= 4086
        var fatBytes = if (isFat16) (estClusters + 2) * 2 else ((estClusters + 2) * 3 + 1) / 2
        var sectorsPerFat = ((fatBytes + bytesPerSector - 1) / bytesPerSector).coerceAtLeast(1)

        val totalFatSectors = numFats * sectorsPerFat
        val dataSectors = (totalSectors - reservedSectors - rootDirSectors - totalFatSectors).coerceAtLeast(1)
        val totalClusters = (dataSectors / sectorsPerCluster).coerceAtLeast(1)
        isFat16 = totalClusters >= 4086
        fatBytes = if (isFat16) (totalClusters + 2) * 2 else ((totalClusters + 2) * 3 + 1) / 2
        sectorsPerFat = ((fatBytes + bytesPerSector - 1) / bytesPerSector).coerceAtLeast(1)

        buf[0x00] = 0xEB.toByte()
        buf[0x01] = 0x3C.toByte()
        buf[0x02] = 0x90.toByte()
        System.arraycopy("MSDOS5.0".toByteArray(java.nio.charset.StandardCharsets.US_ASCII), 0, buf, 0x03, 8)
        buf[0x0B] = (bytesPerSector and 0xFF).toByte()
        buf[0x0C] = ((bytesPerSector shr 8) and 0xFF).toByte()
        buf[0x0D] = sectorsPerCluster.toByte()
        buf[0x0E] = (reservedSectors and 0xFF).toByte()
        buf[0x0F] = ((reservedSectors shr 8) and 0xFF).toByte()
        buf[0x10] = numFats.toByte()
        buf[0x11] = (rootDirEntries and 0xFF).toByte()
        buf[0x12] = ((rootDirEntries shr 8) and 0xFF).toByte()
        if (totalSectors < 0x10000) {
            buf[0x13] = (totalSectors and 0xFF).toByte()
            buf[0x14] = ((totalSectors shr 8) and 0xFF).toByte()
        } else {
            buf[0x20] = (totalSectors and 0xFF).toByte()
            buf[0x21] = ((totalSectors shr 8) and 0xFF).toByte()
            buf[0x22] = ((totalSectors shr 16) and 0xFF).toByte()
            buf[0x23] = ((totalSectors shr 24) and 0xFF).toByte()
        }
        buf[0x15] = 0xF8.toByte()
        buf[0x16] = (sectorsPerFat and 0xFF).toByte()
        buf[0x17] = ((sectorsPerFat shr 8) and 0xFF).toByte()
        buf[0x18] = 32.toByte()
        buf[0x19] = 0.toByte()
        buf[0x1A] = 2.toByte()
        buf[0x1B] = 0.toByte()
        buf[0x24] = if (isFat16) 0x80.toByte() else 0x00.toByte()
        buf[0x26] = 0x29.toByte()
        buf[0x27] = 0x78.toByte()
        buf[0x28] = 0x56.toByte()
        buf[0x29] = 0x34.toByte()
        buf[0x2A] = 0x12.toByte()
        System.arraycopy("NO NAME    ".toByteArray(java.nio.charset.StandardCharsets.US_ASCII), 0, buf, 0x2B, 11)
        val fsType = if (isFat16) "FAT16   " else "FAT12   "
        System.arraycopy(fsType.toByteArray(java.nio.charset.StandardCharsets.US_ASCII), 0, buf, 0x36, 8)
        buf[0x1FE] = 0x55.toByte()
        buf[0x1FF] = 0xAA.toByte()

        val fat1Offset = reservedSectors * bytesPerSector
        if (fat1Offset + 3 <= targetSize) {
            buf[fat1Offset + 0] = 0xF8.toByte()
            buf[fat1Offset + 1] = 0xFF.toByte()
            buf[fat1Offset + 2] = 0xFF.toByte()
            if (isFat16 && fat1Offset + 4 <= targetSize) {
                buf[fat1Offset + 3] = 0xFF.toByte()
            }
        }

        val fat2Offset = (reservedSectors + sectorsPerFat) * bytesPerSector
        if (fat2Offset + 3 <= targetSize) {
            buf[fat2Offset + 0] = 0xF8.toByte()
            buf[fat2Offset + 1] = 0xFF.toByte()
            buf[fat2Offset + 2] = 0xFF.toByte()
            if (isFat16 && fat2Offset + 4 <= targetSize) {
                buf[fat2Offset + 3] = 0xFF.toByte()
            }
        }

        return buf
    }

    override suspend fun loadFirmware(consoleType: ConsoleType, dsiProfile: DSiProfile?): FirmwareLaunchResult {
        return withContext(Dispatchers.IO) {
            nativeLifecycleMutex.withLock {
                val effectiveProfile = if (consoleType == ConsoleType.DSi) {
                    dsiProfile ?: settingsRepository.getDsiProfile()
                } else {
                    null
                }
                beginNandSession(effectiveProfile)
                var successful = false
                try {
                    currentCoroutineContext().ensureActive()
                    val emulatorConfiguration = getFirmwareEmulatorConfiguration(consoleType)
                        .withPreparedDldiConfiguration()
                    setupEmulator(emulatorConfiguration, null)
                    val result = MelonEmulator.bootFirmware()
                    currentCoroutineContext().ensureActive()
                    if (result != MelonEmulator.FirmwareLoadResult.SUCCESS) {
                        cameraManager.stopCurrentCameraSource()
                        stopNativeEmulation()
                        FirmwareLaunchResult.LaunchFailed(result)
                    } else {
                        messageQueue.start()
                        if (!precompileVulkanPipelines(emulatorConfiguration)) {
                            val fallbackRenderer = GameCompatibilityManager.resolveSupportedFallbackRenderer(context)
                            messageQueue.stop()
                            stopNativeEmulation()
                            val glConfig = emulatorConfiguration.copy(
                                rendererConfiguration = emulatorConfiguration.rendererConfiguration.copy(renderer = fallbackRenderer)
                            )
                            setupEmulator(glConfig, null)
                            val glResult = MelonEmulator.bootFirmware()
                            if (glResult != MelonEmulator.FirmwareLoadResult.SUCCESS) {
                                cameraManager.stopCurrentCameraSource()
                                stopNativeEmulation()
                                messageQueue.stop()
                                _emulatorEvents.tryEmit(EmulatorEvent.RendererInitFailed(fallbackRenderer))
                                return@withLock FirmwareLaunchResult.LaunchFailed(glResult)
                            }
                            messageQueue.start()
                            _emulatorEvents.tryEmit(EmulatorEvent.RendererInitFailed(VideoRenderer.VULKAN))
                        }
                        startNativeEmulation(startPaused = true)
                        successful = true
                        FirmwareLaunchResult.LaunchSuccessful
                    }
                } catch (exception: Throwable) {
                    if (exception is CancellationException) {
                        throw exception
                    }
                    Log.e(TAG, "Failed to load firmware", exception)
                    cameraManager.stopCurrentCameraSource()
                    stopNativeEmulation()
                    messageQueue.stop()
                    FirmwareLaunchResult.LaunchFailed(MelonEmulator.FirmwareLoadResult.FIRMWARE_BAD)
                } finally {
                    if (!successful) {
                        releaseNandSession()
                    }
                }
            }
        }
    }

    override suspend fun updateRomEmulatorConfiguration(rom: Rom) {
        nativeLifecycleMutex.withLock {
            val configuration = getRomEmulatorConfiguration(rom)
            MelonEmulator.updateEmulatorConfiguration(configuration)
        }
    }

    private fun logRetroArchShaderLaunchState(configuration: EmulatorConfiguration) {
        val renderer = configuration.rendererConfiguration
        val retroShader = renderer.retroArchShader
        Log.i(
            TAG,
            "RetroArchShaderLaunch: renderer=${renderer.renderer} " +
                "filter=${renderer.videoFiltering} " +
                "preset=${retroShader.presetPath ?: "<none>"} " +
                "source=${retroShader.sourceResolution} " +
                "passes=${retroShader.passCount} " +
                "sourceBytes=${retroShader.sourceBytes} " +
                "clearHistory=${retroShader.clearHistory}",
        )
    }

    private suspend fun ensureVulkanOrFallbackToGl(
        rom: Rom,
        logTarget: String,
        logContext: String,
        currentConfig: EmulatorConfiguration,
        includeDiagnosticOnFallback: Boolean = false,
        reloadAction: () -> MelonEmulator.LoadResult,
    ): MelonEmulator.LoadResult? {
        if (precompileVulkanPipelines(currentConfig)) {
            return null
        }
        val fallbackRenderer = GameCompatibilityManager.stepDownForLoadFailure(
            context = context,
            gameCode = rom.gameCode,
            romName = rom.config.customName ?: rom.name,
            fileName = rom.fileName,
            failedRenderer = VideoRenderer.VULKAN,
        ) ?: GameCompatibilityManager.resolveSupportedFallbackRenderer(context)

        val logDetails = if (includeDiagnosticOnFallback) {
            val nativeDiag = MelonEmulator.stopAndGetBootDiagnostic()
            val cpuDiag = MelonEmulator.getDetailedEmulationDiagnostic()
            "Vulkan pipeline precompilation failed; automatically falling back to ${fallbackRenderer.name}\n--- Native Boot Diagnostic ---\n$nativeDiag\n--- Emulation CPU and Hardware Diagnostic ---\n$cpuDiag"
        } else {
            "Vulkan pipeline precompilation failed; switching renderer to ${fallbackRenderer.name}"
        }
        writeGameExecutionLog(rom, logTarget, true, logDetails, logContext)

        messageQueue.stop()
        stopNativeEmulation()

        val glConfig = currentConfig.copy(
            rendererConfiguration = currentConfig.rendererConfiguration.copy(renderer = fallbackRenderer)
        )
        setupEmulator(glConfig, rom.config.customVulkanDriverName)
        val glRetryResult = reloadAction()
        if (glRetryResult.isTerminal || !kotlin.coroutines.coroutineContext.isActive) {
            runCatching { MelonEmulator.stopAndGetBootDiagnostic() }
            cameraManager.stopCurrentCameraSource()
            stopNativeEmulation()
            messageQueue.stop()
            _emulatorEvents.tryEmit(EmulatorEvent.RendererInitFailed(fallbackRenderer))
            return glRetryResult
        }
        messageQueue.start()
        _emulatorEvents.tryEmit(EmulatorEvent.RendererInitFailed(VideoRenderer.VULKAN))
        return null
    }

    private fun precompileVulkanPipelines(configuration: EmulatorConfiguration): Boolean {
        logRetroArchShaderLaunchState(configuration)
        if (configuration.rendererConfiguration.renderer != VideoRenderer.VULKAN) {
            return true
        }

        val retroShader = configuration.rendererConfiguration.retroArchShader
        val startedAt = SystemClock.elapsedRealtime()
        val succeeded = MelonEmulator.precompileVulkanPipelines(
            videoFilteringOrdinal = configuration.rendererConfiguration.videoFiltering.ordinal,
            retroShaderPresetPath = retroShader.presetPath,
            retroShaderSourceResolution = retroShader.sourceResolution.name.lowercase(),
            retroShaderPassCount = retroShader.passCount,
            retroShaderParameterOverrides = retroShader.parameterOverrides,
        )
        val presetPath = retroShader.presetPath
        if (succeeded && presetPath != null) {
            shaderCompileTimeStore.record(
                presetPath = presetPath,
                backend = ShaderCompileTimeStore.Backend.VULKAN,
                millis = SystemClock.elapsedRealtime() - startedAt,
            )
        }
        return succeeded
    }

    override suspend fun updateFirmwareEmulatorConfiguration(consoleType: ConsoleType) {
        nativeLifecycleMutex.withLock {
            val configuration = getFirmwareEmulatorConfiguration(consoleType)
            MelonEmulator.updateEmulatorConfiguration(configuration)
        }
    }

    override suspend fun getRewindWindow(): RewindWindow {
        return MelonEmulator.getRewindWindow()
    }

    override fun getFps(): Float {
        return MelonEmulator.getFPS()
    }

    override suspend fun pauseEmulator() {
        isEmulationPaused = true
        MelonEmulator.pauseEmulation()
    }

    override suspend fun resumeEmulator() {
        isEmulationPaused = false
        MelonEmulator.resumeEmulation()
    }

    override fun isEmulatorPaused(): Boolean = isEmulationPaused

    override suspend fun debugStepFrame(): Boolean = withContext(Dispatchers.Default) {
        MelonEmulator.debugStepFrame()
    }

    override suspend fun resetEmulator() = withContext(Dispatchers.Default) {
        MelonEmulator.resetEmulation()
    }

    override suspend fun updateCheats(cheats: List<Cheat>) {
        MelonEmulator.setupCheats(cheats.toTypedArray())
    }

    override suspend fun setupRetroAchievements(achievementData: GameAchievementData, runtimeConfig: RARuntimeBridgeConfig?) {
        leaderboardTrackerUpdateLogLimiter.resetAll()
        leaderboardDiagnosticsEnabled = settingsRepository.isRendererDebugToolsEnabled().firstOrNull() == true
        val richPresencePath = if (settingsRepository.isRetroAchievementsRichPresenceEnabled()) {
            achievementData.richPresencePatch
        } else {
            null
        }

        withContext(Dispatchers.Default) {
            val setupSucceeded = MelonEmulator.setupAchievements(
                achievements = achievementData.lockedAchievements.toTypedArray(),
                leaderboards = achievementData.leaderboards.toTypedArray(),
                richPresenceScript = richPresencePath,
                runtimeConfig = runtimeConfig,
            )
            if (!setupSucceeded) {
                throw RetroAchievementsSetupException(MelonEmulator.getRetroAchievementsSetupFailureReason())
            }
        }
    }

    override suspend fun retryPendingRetroAchievementsSubmissions(
        expectedNativeSubmissionIds: List<Long>,
    ): RaNativePendingRetryResult {
        return withContext(Dispatchers.Default) {
            RetroAchievementsEventDecoder.readPendingRetryResult(
                MelonEmulator.retryPendingRetroAchievementsSubmissions(
                    expectedNativeSubmissionIds.toLongArray(),
                ),
            )
        }
    }

    override suspend fun refreshPendingRetroAchievementsSubmissions(): Long {
        return withContext(Dispatchers.Default) {
            MelonEmulator.refreshPendingRetroAchievementsSubmissions()
        }
    }

    override suspend fun discardPendingRetroAchievementsSubmissions(
        expectedNativeSubmissionIds: List<Long>,
    ): Int {
        return withContext(Dispatchers.Default) {
            MelonEmulator.discardPendingRetroAchievementsSubmissions(
                expectedNativeSubmissionIds.toLongArray(),
            )
        }
    }

    override suspend fun setRetroAchievementsSubmissionTransportSuspended(suspended: Boolean) {
        withContext(Dispatchers.Default) {
            MelonEmulator.setRetroAchievementsSubmissionTransportSuspended(suspended)
        }
    }

    override fun setFrameskipConfiguration(configuration: FrameskipConfiguration) {
        MelonEmulator.setFrameskipMode(configuration.mode.nativeValue, configuration.manualValue)
    }

    override fun setVulkanDrsEnabled(enabled: Boolean) {
        MelonEmulator.setVulkanDrsEnabled(enabled)
    }

    override fun getVulkanRenderedInternalResolution(): Int {
        return MelonEmulator.getVulkanRenderedInternalResolution()
    }

    override fun unloadRetroAchievementsData() {
        leaderboardDiagnosticsEnabled = false
        leaderboardTrackerUpdateLogLimiter.resetAll()
        MelonEmulator.unloadRetroAchievementsData()
    }

    override suspend fun loadRewindState(rewindSaveState: RewindSaveState): Boolean {
        return MelonEmulator.loadRewindState(rewindSaveState)
    }

    override suspend fun saveState(saveStateFileUri: Uri): Boolean = withContext(Dispatchers.IO) {
        MelonEmulator.saveState(saveStateFileUri)
    }

    override suspend fun loadState(saveStateFileUri: Uri): Boolean = withContext(Dispatchers.IO) {
        MelonEmulator.loadState(saveStateFileUri)
    }

    override suspend fun takeScreenshot(): Boolean = withContext(Dispatchers.IO) {
        val pixels = MelonEmulator.takeScreenshot() ?: return@withContext false
        val buffer = screenshotFrameBufferProvider.frameBuffer()
        if (buffer.capacity() < pixels.size * 4) {
            return@withContext false
        }
        buffer.position(0)
        buffer.asIntBuffer().put(pixels)
        true
    }

    override fun stopEmulator() {
        coroutineScope.launch {
            stopEmulatorSuspend()
        }
    }

    suspend fun stopEmulatorSuspend() {
        withContext(Dispatchers.IO) {
            nativeLifecycleMutex.withLock {
                stopEmulatorLocked()
            }
        }
    }

    fun stopAndCleanEmulator() {
        coroutineScope.launch {
            stopAndCleanEmulatorSuspend()
        }
    }

    suspend fun stopAndCleanEmulatorSuspend() {
        withContext(Dispatchers.IO) {
            nativeLifecycleMutex.withLock {
                stopEmulatorLocked()
                cameraManager.dispose()
                messageQueue.cleanup()
            }
        }
    }

    private suspend fun stopEmulatorLocked() {
        try {
            stopNativeEmulation()
            val session = takeActiveDsiWareSession()
            if (session != null) {
                syncDsiWareSessionSaveAndCleanup(session)
            }
            cameraManager.stopCurrentCameraSource()
            messageQueue.stop()
        } finally {
            releaseNandSession()
        }
    }

    private fun openTruncatedOutputStream(uri: Uri): java.io.OutputStream? {
        runCatching { context.contentResolver.openOutputStream(uri, "wt") }.getOrNull()?.let { return it }
        runCatching { context.contentResolver.openOutputStream(uri, "rwt") }.getOrNull()?.let { return it }
        return runCatching {
            val pfd = context.contentResolver.openFileDescriptor(uri, "rw") ?: return@runCatching null
            try {
                android.system.Os.ftruncate(pfd.fileDescriptor, 0L)
                ParcelFileDescriptor.AutoCloseOutputStream(pfd)
            } catch (t: Throwable) {
                runCatching { pfd.close() }
                throw t
            }
        }.getOrNull()
    }

    private fun takeActiveDsiWareSession(): ActiveDsiWareSession? {
        return synchronized(dsiWareSessionLock) {
            activeDsiWareSession.also { activeDsiWareSession = null }
        }
    }

    private fun computeFileCrc32(file: File?): Long? {
        if (file == null || !file.exists() || file.length() == 0L) return null
        return runCatching {
            val crc = java.util.zip.CRC32()
            file.inputStream().use { input ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    crc.update(buf, 0, read)
                }
            }
            crc.value
        }.getOrNull()
    }

    private suspend fun syncDsiWareSessionSaveAndCleanup(session: ActiveDsiWareSession) {
        val cacheSave = session.cachePublicSaveFile
        val currentCrc = computeFileCrc32(cacheSave)
        val cacheSaveWasModified = cacheSave != null &&
            cacheSave.exists() &&
            cacheSave.length() > 0L &&
            (cacheSave.lastModified() > session.cacheSaveInitialModified ||
                (currentCrc != null && currentCrc != session.cacheSaveInitialCrc32))

        try {
            // Step 1: If the emulator updated the cache .sav file directly during the session, copy it to user's save folder
            if (cacheSaveWasModified && cacheSave != null) {
                runCatching {
                    val outStream = runCatching { context.contentResolver.openOutputStream(session.sramUri, "wt") }.getOrNull()
                        ?: runCatching { context.contentResolver.openOutputStream(session.sramUri, "rwt") }.getOrNull()
                        ?: runCatching { context.contentResolver.openOutputStream(session.sramUri, "w") }.getOrNull()
                    outStream?.use { output ->
                        cacheSave.inputStream().use { input ->
                            input.copyTo(output)
                        }
                    }
                    Log.i(TAG, "DSiWare session: synced updated cache save to user save folder (${session.sramUri})")
                }.onFailure {
                    Log.w(TAG, "DSiWare session: failed to sync save to user save folder", it)
                }
            }

            // Step 2: Sync save with NAND
            val synced = withNandSession(session.configuration) {
                try {
                    if (cacheSaveWasModified && cacheSave != null) {
                        val imported = importTitleFileFromPath(
                            titleId = session.titleId,
                            fileType = session.fileType,
                            filePath = cacheSave.absolutePath,
                        )
                        Log.i(TAG, "DSiWare session: synced updated cache save into NAND title=${session.titleIdHex} fileType=${session.fileType} result=$imported")
                    } else {
                        val exported = exportTitleFile(
                            titleId = session.titleId,
                            fileType = session.fileType,
                            fileUri = session.sramUri,
                        )
                        Log.i(TAG, "DSiWare session: exported NAND save to user sramUri (${session.fileType}) result=$exported")
                    }
                } catch (e: Throwable) {
                    Log.w(TAG, "DSiWare session: error during save sync title=${session.titleIdHex}", e)
                }
                true
            } == true
            if (!synced) {
                Log.w(TAG, "DSiWare session: failed to reopen NAND for save sync title=${session.titleIdHex}")
            }
        } finally {
            runCatching { session.cacheExecutableFile?.delete() }
            runCatching { session.cachePublicSaveFile?.delete() }
        }
    }

    override fun cleanEmulator() {
        cameraManager.dispose()
        messageQueue.cleanup()
    }

    override fun observeRetroAchievementEvents(): Flow<RAEvent> {
        return achievementsSharedFlow.asSharedFlow()
    }

    private fun getVulkanDriverConfigurationForRom(customDriverName: String?): me.magnum.melonds.domain.model.VulkanDriverConfiguration {
        val defaultConfiguration = settingsRepository.getVulkanDriverConfiguration(context.applicationInfo.nativeLibraryDir)
        if (customDriverName == null) {
            return defaultConfiguration
        }
        val tmpDir = File(context.cacheDir, "adrenotools/tmp").apply { mkdirs() }
        if (customDriverName == "__SYSTEM__") {
            return me.magnum.melonds.domain.model.VulkanDriverConfiguration(
                mode = me.magnum.melonds.domain.model.VulkanDriverMode.SYSTEM,
                tmpLibDir = tmpDir.absolutePath,
                hookLibDir = context.applicationInfo.nativeLibraryDir,
                customDriverDir = null,
                customDriverName = null,
                customDriverDisplayName = null,
            )
        }
        val installedDrivers = settingsRepository.getInstalledVulkanDrivers()
        val matchingDriver = installedDrivers.firstOrNull {
            it.id == customDriverName || it.displayName == customDriverName || it.driverName == customDriverName
        }
        if (matchingDriver != null && me.magnum.melonds.impl.AdrenoVulkanDriverSupport.isSupported(context)) {
            val resolvedDriver = if (File(matchingDriver.driverDir, matchingDriver.driverName).isFile) {
                matchingDriver
            } else {
                File(context.filesDir, "adreno-drivers")
                    .walkTopDown()
                    .firstOrNull { it.isFile && it.name == matchingDriver.driverName }
                    ?.let { matchingDriver.copy(driverDir = it.parentFile?.absolutePath ?: matchingDriver.driverDir) }
                    ?: matchingDriver
            }
            val driverDirWithSlash = if (resolvedDriver.driverDir.endsWith(File.separator)) {
                resolvedDriver.driverDir
            } else {
                resolvedDriver.driverDir + File.separator
            }
            return me.magnum.melonds.domain.model.VulkanDriverConfiguration(
                mode = me.magnum.melonds.domain.model.VulkanDriverMode.CUSTOM,
                tmpLibDir = tmpDir.absolutePath,
                hookLibDir = context.applicationInfo.nativeLibraryDir,
                customDriverDir = driverDirWithSlash,
                customDriverName = resolvedDriver.driverName,
                customDriverDisplayName = resolvedDriver.displayName,
            )
        }
        return defaultConfiguration
    }

    private fun setupEmulator(emulatorConfiguration: EmulatorConfiguration, customVulkanDriverName: String? = null) {
        runCatching { stopNativeEmulation() }
        if (emulatorConfiguration.rendererConfiguration.renderer == VideoRenderer.VULKAN) {
            val driverMgr = me.magnum.melonds.impl.AdrenoVulkanDriverManager(context, settingsRepository)
            val rawConfig = getVulkanDriverConfigurationForRom(customVulkanDriverName)
            val driverConfig = driverMgr.resolveSafeDriverConfiguration(rawConfig)
            runCatching {
                driverMgr.updatePipelineCachePathForConfig(driverConfig)
            }
            MelonDSAndroidInterface.configureVulkanDriver(driverConfig)
        }
        MelonEmulator.setupEmulator(
            emulatorConfiguration = emulatorConfiguration,
            dsiCameraSource = cameraManager,
            screenshotBuffer = screenshotFrameBufferProvider.frameBuffer(),
        )
    }

    private suspend fun getRomEmulatorConfiguration(
        rom: Rom,
        precheckedIsDsiWare: Boolean? = null,
        precheckedDsiBiosValid: Boolean? = null,
    ): EmulatorConfiguration {
        settingsRepository.setActiveRomContext(
            gameCode = rom.gameCode,
            romName = rom.config.customName ?: rom.name,
            fileName = rom.fileName,
        )
        val baseConfiguration = settingsRepository.getEmulatorConfiguration(rom.config, activeDsiProfile)
        val isDsiWare = precheckedIsDsiWare ?: (rom.isDsiWareTitle || isRealDsiWareTitle(rom))
        val dsiBiosValid = precheckedDsiBiosValid
            ?: (configurationDirectoryVerifier.checkDsiConfigurationDirectory(activeDsiProfile).status == ConfigurationDirResult.Status.VALID)
        val candidateConsoleType = if (isDsiWare) {
            ConsoleType.DSi
        } else if (rom.config.runtimeConsoleType != RuntimeConsoleType.DEFAULT) {
            getRomOptionOrDefault(rom.config.runtimeConsoleType, baseConfiguration.consoleType)
        } else {
            baseConfiguration.consoleType
        }
        val consoleType = if (candidateConsoleType == ConsoleType.DSi && !dsiBiosValid && !isDsiWare) {
            ConsoleType.DS
        } else {
            candidateConsoleType
        }
        val mustUseCustomBios = shouldUseCustomBios(baseConfiguration.useCustomBios, consoleType)

        val hardcoreActive = emulatorSession.isRetroAchievementsHardcoreModeEnabled
        val rawFf = (rom.config.fastForwardSpeedMultiplier ?: baseConfiguration.fastForwardSpeedMultiplier)
            .let { if (it == 0f || it.isNaN()) 1.0f else it }
        val compliantFf = if (hardcoreActive && rawFf > 0f && rawFf < 1.0f) 1.0f else rawFf

        return baseConfiguration.copy(
            useCustomBios = mustUseCustomBios,
            showBootScreen = if (consoleType == ConsoleType.DSi) false else baseConfiguration.showBootScreen && mustUseCustomBios,
            fastForwardSpeedMultiplier = compliantFf,
            frameLimitSpeedMultiplier = (
                if (hardcoreActive) {
                    1.0f
                } else {
                    activeSlowMotionMultiplier ?: baseConfiguration.frameLimitSpeedMultiplier
                }
            ).let { if (it <= 0f) 1.0f else it },
            arm9OverclockMultiplier = if (hardcoreActive) 1 else (rom.config.arm9Overclock ?: baseConfiguration.arm9OverclockMultiplier).coerceAtLeast(1),
            rewindEnabled = if (hardcoreActive) false else baseConfiguration.rewindEnabled,
            rtcOffsetMinutes = if (hardcoreActive) 0 else baseConfiguration.rtcOffsetMinutes,
            hgEngineFixEnabled = rom.config.useHgEngineFix,
            consoleType = consoleType,
            micSource = getRomOptionOrDefault(rom.config.runtimeMicSource, baseConfiguration.micSource),
            dsiWareAutoloadTitleId = 0L,
        ).run { getPermissionAdjustedConfiguration(this) }
    }

    private suspend fun getFirmwareEmulatorConfiguration(consoleType: ConsoleType): EmulatorConfiguration {
        settingsRepository.setActiveRomContext(gameCode = null, romName = null, fileName = null)
        return settingsRepository.getEmulatorConfiguration(activeDsiProfile).copy(
            consoleType = consoleType,
            useCustomBios = true,
            showBootScreen = true,
            dsiWareAutoloadTitleId = 0L,
        ).run { getPermissionAdjustedConfiguration(this) }
    }

    private fun <T, U> getRomOptionOrDefault(romOption: T, default: U): U where T : RuntimeEnum<T, U> {
        return if (romOption.getDefault() == romOption) {
            default
        } else {
            romOption.getValue()
        }
    }

    private suspend fun getPermissionAdjustedConfiguration(originalConfiguration: EmulatorConfiguration): EmulatorConfiguration {
        val source = PhantomPlayer.current?.configuration(originalConfiguration) ?: originalConfiguration
        val configuration = source.copy(
            rendererConfiguration = MultiplayerSession.configureRenderer(source.rendererConfiguration),
            lowLatencyEnabled = source.lowLatencyEnabled && !MultiplayerSession.active,
        )
        if (configuration.micSource == MicSource.DEVICE) {
            if (!permissionHandler.checkPermission(android.Manifest.permission.RECORD_AUDIO)) {
                return configuration.copy(micSource = MicSource.NONE)
            }
        }

        return configuration
    }

    private fun EmulatorConfiguration.withPreparedDldiConfiguration(): EmulatorConfiguration {
        val imagePath = dldiSdCardConfiguration.imagePath
        if (!dldiSdCardConfiguration.enabled || imagePath.isNullOrBlank()) {
            return copy(dldiSdCardConfiguration = dldiSdCardConfiguration.copy(enabled = false))
        }
        runCatching {
            File(imagePath).parentFile?.mkdirs()
        }
        return this
    }

    private fun logLeaderboardJni(
        eventType: String,
        leaderboardId: Long,
        attemptId: Long,
        eventSequence: Long,
        details: String = "",
    ) {
        if (!leaderboardDiagnosticsEnabled) return

        Log.i(
            RA_SUBMISSION_TAG,
            "event_type=jni_event_received jni_event=$eventType leaderboard_id=$leaderboardId " +
                "attempt_id=$attemptId event_sequence=$eventSequence ${details.trim()}",
        )
    }

    private fun getStopReason(internalReason: Int): EmulatorEvent.Stop.Reason? {
        return when (internalReason) {
            GBAModeNotSupported -> EmulatorEvent.Stop.Reason.GBAModeNotSupported
            BadExceptionRegion -> EmulatorEvent.Stop.Reason.BadExceptionRegion
            WirelessUnsupported -> EmulatorEvent.Stop.Reason.WirelessUnsupported
            PowerOff -> EmulatorEvent.Stop.Reason.PowerOff
            else -> null
        }
    }

    private fun getRenderer(internalRenderer: Int): VideoRenderer? {
        return VideoRenderer.entries.firstOrNull { it.renderer == internalRenderer }
    }
}
