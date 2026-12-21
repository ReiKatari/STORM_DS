package me.magnum.melonds

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import me.magnum.melonds.common.UriFileHandler
import me.magnum.melonds.common.uridelegates.UriHandler
import me.magnum.melonds.domain.repositories.SettingsRepository
import me.magnum.melonds.ui.common.views.ButtonThemeManager
import me.magnum.melonds.ui.romlist.RomDisplayNameManager
import me.magnum.melonds.ui.theme.AppOrientationManager
import me.magnum.melonds.ui.theme.AppThemeManager
import me.magnum.melonds.impl.AppLogFileRecorder
import me.magnum.melonds.impl.SettingsBackupManager
import me.magnum.melonds.impl.retroachievements.offline.HardcoreOfflineLossTracker
import android.system.Os
import android.util.Log
import java.io.File
import me.magnum.melonds.migrations.Migrator
import javax.inject.Inject

@HiltAndroidApp
class MelonDSApplication : Application(), Configuration.Provider {
    companion object {
        var appContext: Context? = null
            private set
        const val NOTIFICATION_CHANNEL_ID_BACKGROUND_TASKS = "channel_cheat_importing"
        const val NOTIFICATION_CHANNEL_ID_APP_UPDATES = "channel_app_updates"
        private const val NOTIFICATION_ID_HARDCORE_OFFLINE_LOSS = 2002
        private val isMigrating = java.util.concurrent.atomic.AtomicBoolean(false)
        @Volatile
        private var lastMigrationTime = 0L
        private val migrationScope = kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.Dispatchers.IO + kotlinx.coroutines.SupervisorJob()
        )

        private fun isDirectoryWritable(dir: File): Boolean {
            return runCatching {
                if (!dir.exists() && !dir.mkdirs()) return@runCatching false
                if (!dir.isDirectory || !dir.canWrite()) return@runCatching false
                val probe = File.createTempFile(".storm_write_probe_", null, dir)
                probe.delete()
                true
            }.getOrDefault(false)
        }

        private fun hasExternalStorageWriteAccess(context: Context): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                android.os.Environment.isExternalStorageManager()
            } else {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE,
                ) == PackageManager.PERMISSION_GRANTED
            }
        }

        private val CONFIG_JSON_FILES = listOf(
            "rom_data.json",
            "rom_directory_state.json",
            "rom_metadata_mirror.json",
            "layouts.json",
            "controller_config.json",
            "backgrounds.json",
            "STORM_DS.opts",
            "settings.json",
        )

        fun migrateConfigJsonFilesSynchronously(context: Context) {
            if (!hasExternalStorageWriteAccess(context)) return
            val rootBase = File(android.os.Environment.getExternalStorageDirectory(), "STORM DS")
            val settingsDir = File(rootBase, "settings")
            if (!isDirectoryWritable(settingsDir)) return

            CONFIG_JSON_FILES.forEach { jsonName ->
                val src = File(context.filesDir, jsonName)
                val dst = File(settingsDir, jsonName)
                if (src.isFile && src.length() > 0L && (!dst.exists() || dst.length() == 0L)) {
                    runCatching { src.copyTo(dst, overwrite = true) }
                }
                if (src.exists() && dst.isFile && dst.length() > 0L) {
                    runCatching { src.delete() }
                }
            }
        }

        fun migrateStorageToRoot(context: Context, force: Boolean = false) {
            val now = System.currentTimeMillis()
            if (!force && (now - lastMigrationTime < 30_000L)) return
            if (!isMigrating.compareAndSet(false, true)) return

            migrationScope.launch {
                if (!hasExternalStorageWriteAccess(context)) return@launch
                try {
                    val rootBase = File(android.os.Environment.getExternalStorageDirectory(), "STORM DS")
                    if (!rootBase.exists()) rootBase.mkdirs()
                    val savesDir = File(rootBase, "saves").apply { mkdirs() }
                    val quicksavesDir = File(rootBase, "quicksaves").apply { mkdirs() }
                    val texturesDir = File(rootBase, "textures").apply { mkdirs() }
                    val logsDir = File(rootBase, "logs").apply { mkdirs() }
                    val cheatsDir = File(rootBase, "cheats").apply { mkdirs() }
                    val screenshotsDir = File(rootBase, "screenshots").apply { mkdirs() }
                    val dldiDir = File(rootBase, "dldi").apply { mkdirs() }

                    // Clean up old /Download/STORM DS LOGS folder
                    val downloadDir = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)
                    val oldLogsDir = File(downloadDir, "STORM DS LOGS")
                    if (oldLogsDir.exists()) {
                        oldLogsDir.deleteRecursively()
                    }

                    val copyDir = { src: File, dst: File ->
                        if (src.exists() && src.isDirectory) {
                            src.listFiles()?.forEach { file ->
                                // Clean up duplicate SAF artifact files like "firmware (1).bin"
                                if (file.name.contains(" (") && file.name.endsWith(").bin")) {
                                    file.delete()
                                    return@forEach
                                }
                                // Skip 0-byte corrupt files
                                if (file.isFile && file.length() == 0L) {
                                    file.delete()
                                    return@forEach
                                }
                                val target = File(dst, file.name)
                                if (!target.exists() || (target.length() == 0L && file.length() > 0L) || (target.length() > 0L && file.length() > 0L && target.lastModified() < file.lastModified())) {
                                    runCatching { file.copyTo(target, overwrite = true) }
                                }
                            }
                        }
                    }

                    // Clean up duplicate/stray files in all bios directories if they exist
                    val dsDir = File(rootBase, "bios/ds")
                    val dsiDir = File(rootBase, "bios/dsi")
                    val biosDir = File(rootBase, "bios")
                    listOf(dsDir, dsiDir, biosDir).forEach { bDir ->
                        if (bDir.exists() && bDir.isDirectory) {
                            bDir.listFiles()?.forEach { f ->
                                if (f.name.contains(" (") && f.name.endsWith(").bin")) {
                                    f.delete()
                                }
                            }
                        }
                    }

                    // Migrate remaining JSON and cache directories to /storage/emulated/0/STORM DS/ before purging
                    val settingsDir = File(rootBase, "settings").apply { mkdirs() }
                    val iconsDir = File(rootBase, "icons").apply { mkdirs() }
                    val saveStateScreenshotsDir = File(screenshotsDir, "savestates").apply { mkdirs() }
                    val cacheRootDir = File(rootBase, "cache").apply { mkdirs() }
                    val translationCacheDir = File(cacheRootDir, "translation_cache").apply { mkdirs() }
                    val shadersDir = File(rootBase, "shaders/retroarch-shaders").apply { mkdirs() }

                    if (isDirectoryWritable(settingsDir)) {
                        CONFIG_JSON_FILES.forEach { jsonName ->
                            val src = File(context.filesDir, jsonName)
                            val dst = File(settingsDir, jsonName)
                            if (src.isFile && src.length() > 0L && (!dst.exists() || dst.length() == 0L)) {
                                runCatching { src.copyTo(dst, overwrite = true) }
                            }
                            if (src.exists() && dst.isFile && dst.length() > 0L) {
                                runCatching { src.delete() }
                            }
                        }
                    }

                    runCatching {
                        val oldIcons = File(context.filesDir, "rom_icons")
                        if (oldIcons.isDirectory) {
                            copyDir(oldIcons, iconsDir)
                            oldIcons.deleteRecursively()
                        }
                        val oldScreenshots = File(context.filesDir, "ss_screenshots")
                        if (oldScreenshots.isDirectory) {
                            oldScreenshots.copyRecursively(saveStateScreenshotsDir, overwrite = false)
                            oldScreenshots.deleteRecursively()
                        }
                        val oldTranslations = File(context.filesDir, "translation_cache")
                        if (oldTranslations.isDirectory) {
                            copyDir(oldTranslations, translationCacheDir)
                            oldTranslations.deleteRecursively()
                        }
                        val oldShaders = File(context.filesDir, "retroarch-shaders")
                        if (oldShaders.isDirectory) {
                            oldShaders.copyRecursively(shadersDir, overwrite = false)
                            oldShaders.deleteRecursively()
                        }
                        val oldNandBackup = File(context.filesDir, "nand_golden_backup.bin")
                        val newNandBackup = File(dsiDir, "nand_golden_backup.bin")
                        if (oldNandBackup.isFile && oldNandBackup.length() > 0L && !newNandBackup.exists()) {
                            dsiDir.mkdirs()
                            oldNandBackup.copyTo(newNandBackup, overwrite = false)
                        }
                        if (oldNandBackup.exists()) oldNandBackup.delete()
                    }

                    // Purge legacy internal system directories so deleted files are NEVER resurrected
                    val externalCoversWritable = isDirectoryWritable(File(rootBase, "cache/covers_cache"))
                    val internalCoversCache = File(context.cacheDir, "covers_cache")
                    val legacyInternalDirs = mutableListOf(
                        File(context.filesDir, "bios"),
                        File(context.filesDir, "quicksaves"),
                        File(context.filesDir, "cheats"),
                        File(context.filesDir, "textures"),
                        File(context.filesDir, "dldi"),
                        File(context.filesDir, "saves"),
                        File(context.filesDir, "dsi_sd"),
                        File(context.filesDir, "logs"),
                        File(context.filesDir, "cache"),
                        File(context.cacheDir, "installed_dsiware"),
                        File(context.cacheDir, "save_backups"),
                        File(context.cacheDir, "retroarch-shaders"),
                    )
                    if (externalCoversWritable && !me.magnum.melonds.di.CoilModule.isLiveDiskCacheAt(internalCoversCache)) {
                        legacyInternalDirs.add(internalCoversCache)
                    }
                    legacyInternalDirs.forEach { legacyDir ->
                        runCatching { if (legacyDir.exists()) legacyDir.deleteRecursively() }
                    }
                    runCatching {
                        File(rootBase, "cache/installed_dsiware").deleteRecursively()
                    }
                    context.getExternalFilesDir(null)?.let { extFiles ->
                        listOf(
                            File(extFiles, "bios"),
                            File(extFiles, "quicksaves"),
                            File(extFiles, "cheats"),
                            File(extFiles, "textures"),
                            File(extFiles, "dldi"),
                            File(extFiles, "saves"),
                            File(extFiles, "dsi_sd"),
                            File(extFiles, "boxart"),
                            File(extFiles, "tts_models"),
                        ).forEach { legacyDir ->
                            runCatching { if (legacyDir.exists()) legacyDir.deleteRecursively() }
                        }
                    }
                    context.externalCacheDir?.let { extCache ->
                        listOf(
                            File(extCache, "rom_icons"),
                            File(extCache, "extracted_roms"),
                            File(extCache, "background_thumbnails"),
                            File(extCache, "updates"),
                        ).forEach { legacyDir ->
                            runCatching { if (legacyDir.exists()) legacyDir.deleteRecursively() }
                        }
                    }

                    // Migrate legacy custom covers from internal storage to /STORM DS/covers/
                    val coversDir = File(rootBase, "covers").apply { mkdirs() }
                    val internalCustomCovers = File(context.filesDir, "custom_covers")
                    if (internalCustomCovers.exists() && internalCustomCovers.isDirectory) {
                        internalCustomCovers.listFiles()?.forEach { f ->
                            if (f.isFile && f.length() > 0L && f.name.endsWith(".png", ignoreCase = true)) {
                                val target = File(coversDir, f.name)
                                runCatching { f.copyTo(target, overwrite = true) }
                            }
                        }
                        runCatching { internalCustomCovers.deleteRecursively() }
                    }

                    // Auto-cleanup corrupted save files in root saves folder (0-byte stubs, .bak clutter, stray 0-byte public saves)
                    if (savesDir.exists() && savesDir.isDirectory) {
                        savesDir.listFiles()?.forEach { f ->
                            if (!f.isFile) return@forEach
                            if (f.length() == 0L) {
                                Log.i("MelonDSApplication", "Auto-cleaned 0-byte corrupt save artifact: ${f.name}")
                                f.delete()
                                return@forEach
                            }
                            if (f.name.endsWith(".sav.bak", ignoreCase = true) || f.name.endsWith(".srm.bak", ignoreCase = true)) {
                                f.delete()
                                return@forEach
                            }
                            if (f.name.endsWith(".public.sav", ignoreCase = true) && f.length() == 0L) {
                                f.delete()
                                return@forEach
                            }
                        }
                    }

                    // Auto-cleanup stale nds-bootstrap error/offset caches on external storage without touching saves
                    val externalStorage = android.os.Environment.getExternalStorageDirectory()
                    val ndsBootstrapDir = File(externalStorage, "_nds/nds-bootstrap")
                    if (ndsBootstrapDir.exists() && ndsBootstrapDir.isDirectory) {
                        listOf(File(ndsBootstrapDir, "fatTableCache"), File(ndsBootstrapDir, "patchOffsetCache"), File(ndsBootstrapDir, "ramDumps")).forEach { cacheFolder ->
                            if (cacheFolder.exists() && cacheFolder.isDirectory) {
                                cacheFolder.listFiles()?.forEach { cFile ->
                                    if (cFile.isFile && (cFile.length() == 0L || cFile.lastModified() < now - 86_400_000L)) {
                                        cFile.delete()
                                    }
                                }
                            }
                        }
                    }

                    // Extract embedded BIOS files ONLY if user hasn't blocked BIOS downloads and hasn't configured custom BIOS paths
                    val prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
                    val isBiosDownloadBlocked = prefs.getBoolean("block_bios_download", false)
                    val currentDs = prefs.getStringSet("bios_dir", null)?.firstOrNull()
                    val currentDsi = prefs.getStringSet("dsi_bios_dir", null)?.firstOrNull()

                    val isCustomDs = currentDs != null &&
                            !currentDs.contains("data/user/0") &&
                            !currentDs.contains("files/bios") &&
                            !currentDs.contains("STORM%20DS/bios") &&
                            !currentDs.contains("STORM DS/bios")
                    val isCustomDsi = currentDsi != null &&
                            !currentDsi.contains("data/user/0") &&
                            !currentDsi.contains("files/bios") &&
                            !currentDsi.contains("STORM%20DS/bios") &&
                            !currentDsi.contains("STORM DS/bios")

                    if (!isBiosDownloadBlocked && (!isCustomDs || !isCustomDsi) && isDirectoryWritable(rootBase)) {
                        dsDir.mkdirs()
                        dsiDir.mkdirs()
                        biosDir.mkdirs()

                        val copyAssetFile = { assetPath: String, targetFile: File ->
                            if (!targetFile.exists() || targetFile.length() == 0L) {
                                runCatching {
                                    context.assets.open(assetPath).use { input ->
                                        targetFile.outputStream().use { output ->
                                            input.copyTo(output)
                                        }
                                    }
                                }
                            }
                        }

                        if (!isCustomDs) {
                            copyAssetFile("bios/ds/bios7.bin", File(dsDir, "bios7.bin"))
                            copyAssetFile("bios/ds/bios9.bin", File(dsDir, "bios9.bin"))
                            copyAssetFile("bios/ds/firmware.bin", File(dsDir, "firmware.bin"))
                        }

                        if (!isCustomDsi) {
                            copyAssetFile("bios/dsi/bios7.bin", File(dsiDir, "bios7.bin"))
                            copyAssetFile("bios/dsi/bios9.bin", File(dsiDir, "bios9.bin"))
                            copyAssetFile("bios/dsi/firmware.bin", File(dsiDir, "firmware.bin"))
                            copyAssetFile("bios/dsi/TWLFontTable.dat", File(dsiDir, "TWLFontTable.dat"))
                        }

                        val nandFile = File(dsiDir, "nand.bin")
                        if (nandFile.exists() && !me.magnum.melonds.impl.bios.BiosDownloadManager.isValidDsiNandImage(nandFile)) {
                            runCatching { nandFile.delete() }
                        }

                        val hasDsBios = File(dsDir, "bios7.bin").let { it.exists() && it.length() > 0 } &&
                                File(dsDir, "bios9.bin").let { it.exists() && it.length() > 0 } &&
                                File(dsDir, "firmware.bin").let { it.exists() && it.length() > 0 }
                        val hasDsiBios = File(dsiDir, "bios7.bin").let { it.exists() && it.length() > 0 } ||
                                File(dsiDir, "bios7i.bin").let { it.exists() && it.length() > 0 } ||
                                File(dsiDir, "dsi_bios7.bin").let { it.exists() && it.length() > 0 }

                        if (!isCustomDs) {
                            if (hasDsBios && (currentDs == null || currentDs.contains("data/user/0") || currentDs.contains("files/bios"))) {
                                prefs.edit().putStringSet("bios_dir", setOf(android.net.Uri.fromFile(dsDir).toString())).apply()
                            } else if (!hasDsBios && currentDs != null && (currentDs.contains("STORM%20DS/bios") || currentDs.contains("STORM DS/bios") || currentDs.contains("files/bios"))) {
                                prefs.edit().remove("bios_dir").apply()
                            }
                        }

                        if (!isCustomDsi) {
                            if (hasDsiBios && (currentDsi == null || currentDsi.contains("data/user/0") || currentDsi.contains("files/bios"))) {
                                prefs.edit().putStringSet("dsi_bios_dir", setOf(android.net.Uri.fromFile(dsiDir).toString())).apply()
                            } else if (!hasDsiBios && currentDsi != null && (currentDsi.contains("STORM%20DS/bios") || currentDsi.contains("STORM DS/bios") || currentDsi.contains("files/bios"))) {
                                prefs.edit().remove("dsi_bios_dir").apply()
                            }
                        }

                        if (!hasDsBios && !hasDsiBios && !isCustomDs && !isCustomDsi) {
                            prefs.edit().putBoolean("use_custom_bios", false).apply()
                        } else if (!prefs.contains("use_custom_bios")) {
                            prefs.edit().putBoolean("use_custom_bios", hasDsBios || isCustomDs).apply()
                        }
                    }
                    if (isDirectoryWritable(rootBase)) {
                        lastMigrationTime = System.currentTimeMillis()
                    }
                } catch (e: Throwable) {
                    Log.w("MelonDSApplication", "Failed to complete root storage migration", e)
                } finally {
                    isMigrating.set(false)
                }
            }
        }
    }

    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var migrator: Migrator
    @Inject lateinit var uriHandler: UriHandler
    @Inject lateinit var hardcoreOfflineLossTracker: HardcoreOfflineLossTracker
    @Inject lateinit var settingsBackupManager: SettingsBackupManager
    @Inject lateinit var appLogFileRecorder: AppLogFileRecorder

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        runCatching { me.magnum.melonds.impl.FreedrenoSettings.applyAtStartup(base) }
        NativeCoreLoader.load()
    }

    override fun onCreate() {
        appContext = this
        super.onCreate()
        runCatching { StormUserStorage.ensureAndMigrateAsync(this) }
        val processName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) getProcessName() else {
            getSystemService(android.app.ActivityManager::class.java)?.runningAppProcesses
                ?.firstOrNull { it.pid == android.os.Process.myPid() }?.processName
        }
        if (processName == "${packageName}:phantom_primary" || processName == "${packageName}:phantom_peer") {
            runCatching {
                MelonDSAndroidInterface.setup(
                    UriFileHandler(this, uriHandler),
                    settingsRepository.getVulkanDriverConfiguration(applicationInfo.nativeLibraryDir),
                )
            }
            return
        }
        runCatching { me.magnum.melonds.common.AppLocaleSync.syncFromPreferences(this) }
        runCatching { System.setProperty("http.agent", "melonDS/0.9.5") }
        installCrashHandler()
        runCatching { giveLibrashaderACacheDirectory() }
        runCatching { ButtonThemeManager.init(this) }
        runCatching { AppThemeManager.init(this) }
        runCatching { AppOrientationManager.registerLifecycleCallbacks(this) }
        runCatching { RomDisplayNameManager.init(this) }
        runCatching { createNotificationChannels() }
        runCatching { applyTheme() }
        runCatching { performMigrations() }
        migrationScope.launch {
            runCatching { migrateConfigJsonFilesSynchronously(this@MelonDSApplication) }
            runCatching { settingsBackupManager.initializeMirror() }
            runCatching {
                val profile = settingsRepository.getDevicePerformanceProfile()
                Log.i(
                    "StormPerfMode",
                    "mode=${settingsRepository.getPerformanceMode()} activeLite=${settingsRepository.isLiteModeActive()} reason=${profile?.reasonCode} gpu=${profile?.gpuSummary} cpu=${profile?.cpuSummary} 64bit=${profile?.is64Bit} ramMb=${profile?.totalRamMb} gles=${profile?.glEsVersionMajor}.${profile?.glEsVersionMinor}",
                )
            }
            runCatching { me.magnum.melonds.impl.StormDeviceSystemInfoReporter.saveUnifiedReport(this@MelonDSApplication) }
            runCatching { migrateStorageToRoot(this@MelonDSApplication) }
        }
        runCatching { appLogFileRecorder.start() }
        runCatching { recoverUnexpectedHardcoreOfflineLossIfNeeded() }
        runCatching {
            MelonDSAndroidInterface.setup(
                UriFileHandler(this, uriHandler),
                settingsRepository.getVulkanDriverConfiguration(applicationInfo.nativeLibraryDir),
            )
            val prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(this)
            MelonEmulator.setMicrophoneAgcEnabled(prefs.getBoolean("mic_agc_noise_gate_enabled", true))
            MelonEmulator.setMicrophoneNoiseGateThreshold(prefs.getInt("mic_noise_gate_threshold", 25))
            MelonEmulator.setMuteOnFastForwardEnabled(settingsRepository.isMuteOnFastForwardEnabled())
        }
    }

    private fun installCrashHandler() {
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val report = buildString {
                    appendLine("================ STORM DS CRASH REPORT ================")
                    appendLine("Time: ${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS Z", java.util.Locale.US).format(java.util.Date())}")
                    appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, API ${Build.VERSION.SDK_INT})")
                    appendLine("Thread: ${thread.name} (id=${thread.id})")
                    appendLine("Exception: ${throwable.javaClass.name}: ${throwable.message}")
                    appendLine("Stacktrace:")
                    appendLine(Log.getStackTraceString(throwable))
                    appendLine("========================================================")
                }

                // Write crash report into /storage/emulated/0/STORM DS/logs/STORM_INFO.txt when writable,
                // otherwise fall back to app-specific external/internal files directory.
                runCatching {
                    val externalLogsDir = File(android.os.Environment.getExternalStorageDirectory(), "STORM DS/logs")
                    val logsDir = if (isDirectoryWritable(externalLogsDir)) {
                        externalLogsDir
                    } else {
                        val appExternalLogsDir = getExternalFilesDir(null)?.let { File(it, "logs") }
                        if (appExternalLogsDir != null && isDirectoryWritable(appExternalLogsDir)) {
                            appExternalLogsDir
                        } else {
                            File(filesDir, "logs").apply { mkdirs() }
                        }
                    }
                    val crashFile = File(logsDir, me.magnum.melonds.impl.StormDeviceSystemInfoReporter.CRASH_FILE_NAME)
                    crashFile.appendText("\n\n$report")
                }
            }
            previousHandler?.uncaughtException(thread, throwable)
        }
    }

    private fun giveLibrashaderACacheDirectory() {
        runCatching {
            val (homeDir, xdgCacheDir) = if (hasExternalStorageWriteAccess(this)) {
                val externalRoot = File(android.os.Environment.getExternalStorageDirectory(), "STORM DS")
                val externalCacheDir = File(externalRoot, "cache")
                if (isDirectoryWritable(externalRoot) && isDirectoryWritable(externalCacheDir)) {
                    externalRoot to externalCacheDir
                } else {
                    val internalCache = cacheDir.apply { mkdirs() }
                    internalCache to internalCache
                }
            } else {
                val internalCache = cacheDir.apply { mkdirs() }
                internalCache to internalCache
            }
            Os.setenv("HOME", homeDir.absolutePath, false)
            Os.setenv("XDG_CACHE_HOME", xdgCacheDir.absolutePath, false)
        }.onFailure {
            Log.w("MelonDSApplication", "Could not point librashader at a cache directory", it)
        }
    }

    private fun createNotificationChannels() {
        val defaultChannel = NotificationChannelCompat.Builder(NOTIFICATION_CHANNEL_ID_BACKGROUND_TASKS, NotificationManagerCompat.IMPORTANCE_LOW)
            .setName(getString(R.string.notification_channel_background_tasks))
            .build()

        val updatesChannel = NotificationChannelCompat.Builder(NOTIFICATION_CHANNEL_ID_APP_UPDATES, NotificationManagerCompat.IMPORTANCE_LOW)
            .setName(getString(R.string.update_dialog_title_stormds))
            .build()

        val notificationManager = NotificationManagerCompat.from(this)
        notificationManager.createNotificationChannel(defaultChannel)
        notificationManager.createNotificationChannel(updatesChannel)
    }

    @OptIn(DelicateCoroutinesApi::class)
    private fun applyTheme() {
        GlobalScope.launch(Dispatchers.Main) {
            settingsRepository.observeTheme().collect {
                AppCompatDelegate.setDefaultNightMode(it.nightMode)
            }
        }
    }

    private fun performMigrations() {
        migrator.performMigrations()
    }

    private fun recoverUnexpectedHardcoreOfflineLossIfNeeded() {
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val pendingLoss = hardcoreOfflineLossTracker.consumePendingUnlocks() ?: return
        if (pendingLoss.totalCount <= 0) return

        val notification = NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID_BACKGROUND_TASKS)
            .setSmallIcon(R.drawable.ic_melon_small)
            .setContentTitle(getString(R.string.offline_ra_hardcore_loss_notification_title))
            .setContentText(
                getString(
                    R.string.ra_pending_process_loss_notification_message,
                    pendingLoss.totalCount,
                    pendingLoss.achievementCount,
                    pendingLoss.leaderboardCount,
                    pendingLoss.gameTitle,
                )
            )
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()

        try {
            NotificationManagerCompat.from(this).notify(
                NOTIFICATION_ID_HARDCORE_OFFLINE_LOSS,
                notification,
            )
        } catch (_: SecurityException) {
            hardcoreOfflineLossTracker.markPendingSubmissions(
                userId = pendingLoss.userId,
                contentId = pendingLoss.contentId,
                gameTitle = pendingLoss.gameTitle,
                achievementCount = pendingLoss.achievementCount,
                leaderboardCount = pendingLoss.leaderboardCount,
            )
        }
    }

    override fun onTerminate() {
        super.onTerminate()
        appLogFileRecorder.stop()
        MelonDSAndroidInterface.cleanup()
    }

    override val workManagerConfiguration: Configuration get() {
        return Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()
    }
}
