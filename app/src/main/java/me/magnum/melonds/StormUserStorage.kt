package me.magnum.melonds

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

object StormUserStorage {
    const val ROOT_FOLDER_NAME = "STORM DS"
    val STANDARD_SUBDIRS = listOf(
        "bios", "saves", "states", "cheats", "covers", "screenshots",
        "shaders", "bezels", "roms", "logs", "settings", "drivers", "cache",
    )

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val inFlight = AtomicBoolean(false)
    private val lastRunMs = AtomicLong(0L)
    private const val DEBOUNCE_MS = 15_000L

    fun hasStoragePermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    private fun isDirectoryWritable(dir: File): Boolean {
        return runCatching {
            if (!dir.exists() && !dir.mkdirs()) return false
            if (!dir.isDirectory) return false
            val probe = File(dir, ".storm_write_probe")
            probe.writeText("ok")
            val ok = probe.exists()
            probe.delete()
            ok
        }.getOrDefault(false)
    }

    fun resolveRootDir(context: Context): File {
        if (hasStoragePermission(context)) {
            val ext = File(Environment.getExternalStorageDirectory(), ROOT_FOLDER_NAME)
            if (isDirectoryWritable(ext)) return ext
        }
        return (context.getExternalFilesDir(null) ?: context.filesDir).apply { mkdirs() }
    }

    fun resolveSubdir(context: Context, name: String): File =
        File(resolveRootDir(context), name).apply { mkdirs() }

    fun ensureAndMigrateAsync(context: Context, force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastRunMs.get() < DEBOUNCE_MS) return
        if (!inFlight.compareAndSet(false, true)) return
        val appCtx = context.applicationContext
        scope.launch {
            try {
                lastRunMs.set(System.currentTimeMillis())
                val root = resolveRootDir(appCtx)
                for (sub in STANDARD_SUBDIRS) {
                    File(root, sub).mkdirs()
                }
                File(root, "covers/custom").mkdirs()
                if (hasStoragePermission(appCtx) && root.absolutePath.contains(ROOT_FOLDER_NAME)) {
                    val sources = listOfNotNull(appCtx.getExternalFilesDir(null), appCtx.filesDir)
                    val copyMap = mapOf(
                        "saves" to "saves",
                        "states" to "states",
                        "bios" to "bios",
                        "shaders" to "shaders",
                        "bezels" to "bezels",
                        "custom_covers" to "covers/custom",
                        "screenshots" to "screenshots",
                    )
                    for (srcBase in sources) {
                        if (srcBase.absolutePath == root.absolutePath) continue
                        for ((srcSub, dstSub) in copyMap) {
                            val srcDir = File(srcBase, srcSub)
                            if (!srcDir.isDirectory) continue
                            copyIfMissingOrNewer(srcDir, File(root, dstSub))
                        }
                    }
                }
            } finally {
                inFlight.set(false)
            }
        }
    }

    private fun copyIfMissingOrNewer(src: File, dst: File) {
        dst.mkdirs()
        val children = src.listFiles() ?: return
        for (item in children) {
            val target = File(dst, item.name)
            if (item.isDirectory) {
                copyIfMissingOrNewer(item, target)
            } else if (item.isFile) {
                runCatching {
                    if (!target.exists() || item.lastModified() > target.lastModified() + 1000L) {
                        item.inputStream().use { inp ->
                            target.outputStream().use { out -> inp.copyTo(out) }
                        }
                    }
                }
            }
        }
    }
}
