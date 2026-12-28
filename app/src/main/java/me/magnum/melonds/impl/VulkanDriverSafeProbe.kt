package me.magnum.melonds.impl

import android.content.Context
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/**
 * Thread-safe, ref-counted, PID-aware crash-marker guard for custom Vulkan drivers.
 * - Read-only telemetry probes NEVER trigger auto-revert.
 * - Concurrent in-process probes share a ref-count so one thread never deletes another's lock.
 * - Requires 2 consecutive cross-PID uncleaned crash markers on the same driver path before
 *   reverting, so a single swipe-close or OOM kill never wipes a manually activated driver.
 */
object VulkanDriverSafeProbe {
    private const val LOCK_FILE_NAME = "vk_driver_probe.lock"
    private const val CRASH_STATE_FILE_NAME = "vk_driver_crash_state.txt"
    private const val MAX_CONSECUTIVE_CRASHES = 2
    private val probeLock = Any()
    private val activeDepth = AtomicInteger(0)

    internal fun currentProcessPid(): Int =
        runCatching { android.os.Process.myPid() }.getOrDefault(0)

    fun lockFile(context: Context): File = File(context.filesDir, LOCK_FILE_NAME)

    internal fun crashStateFile(lock: File): File = File(lock.parentFile ?: File("."), CRASH_STATE_FILE_NAME)

    internal fun encodeLockPayload(driverPath: String, pid: Int, failCount: Int = 1): String =
        "$pid|$failCount|${driverPath.trim()}"

    internal fun parseLockPayloadExt(raw: String): Triple<Int?, Int, String> {
        val trimmed = raw.trim()
        val parts = trimmed.split('|', limit = 3)
        if (parts.size == 3) {
            val pid = parts[0].trim().toIntOrNull()
            val fails = parts[1].trim().toIntOrNull()
            if (pid != null && fails != null) {
                return Triple(pid, fails.coerceAtLeast(1), parts[2].trim())
            }
        }
        val sep = trimmed.indexOf('|')
        if (sep > 0) {
            val pid = trimmed.substring(0, sep).trim().toIntOrNull()
            val path = trimmed.substring(sep + 1).trim()
            if (pid != null) return Triple(pid, 1, path)
        }
        return Triple(null, 1, trimmed)
    }

    private fun writeTextAtomicSafe(target: File, content: String) {
        runCatching {
            target.parentFile?.mkdirs()
            val tmp = File(target.parentFile, "${target.name}.tmp")
            tmp.writeText(content, Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                target.writeText(content, Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    fun clearDriverState(context: Context, driverPath: String = "") = synchronized(probeLock) {
        val lock = lockFile(context)
        runCatching { lock.delete() }
        runCatching { crashStateFile(lock).delete() }
        activeDepth.set(0)
    }

    fun beginProbe(context: Context, driverPath: String): Boolean =
        beginProbeWithPid(lockFile(context), driverPath, currentProcessPid())

    internal fun beginProbeWithPid(lock: File, driverPath: String, pid: Int): Boolean =
        synchronized(probeLock) {
            val clean = driverPath.trim()
            if (clean.isBlank()) return true
            val stateFile = crashStateFile(lock)
            var nextFails = 1
            if (lock.isFile) {
                val (prevPid, prevFails, prevPath) = parseLockPayloadExt(
                    runCatching { lock.readText(Charsets.UTF_8) }.getOrDefault("")
                )
                if (prevPath == clean && (prevPid == null || (pid > 0 && prevPid != pid))) {
                    val priorRecorded = if (stateFile.isFile) {
                        val (_, sfFails, sfPath) = parseLockPayloadExt(
                            runCatching { stateFile.readText(Charsets.UTF_8) }.getOrDefault("")
                        )
                        if (sfPath == clean) sfFails else 0
                    } else 0
                    val totalFails = maxOf(prevFails, priorRecorded) + 1
                    if (totalFails > MAX_CONSECUTIVE_CRASHES) {
                        runCatching { lock.delete() }
                        runCatching { stateFile.delete() }
                        activeDepth.set(0)
                        return false
                    }
                    nextFails = totalFails
                    writeTextAtomicSafe(stateFile, encodeLockPayload(clean, pid, totalFails))
                } else if (prevPath == clean && prevPid == pid) {
                    activeDepth.incrementAndGet()
                    return true
                }
            }
            activeDepth.incrementAndGet()
            writeTextAtomicSafe(lock, encodeLockPayload(clean, pid, nextFails))
            true
        }

    fun endProbe(context: Context, markSuccess: Boolean = true) = synchronized(probeLock) {
        val rem = activeDepth.decrementAndGet()
        if (rem <= 0) {
            activeDepth.set(0)
            val lock = lockFile(context)
            runCatching { lock.delete() }
            if (markSuccess) {
                runCatching { crashStateFile(lock).delete() }
            }
        }
    }

    inline fun <T> guardReadOnlyProbe(
        context: Context,
        driverPath: String,
        block: (effectiveDriverPath: String) -> T,
    ): T {
        val clean = driverPath.trim()
        if (clean.isBlank()) return block("")
        return if (File(clean).isFile) block(clean) else block("")
    }

    inline fun <T> guardCustomDriver(
        context: Context,
        driverPath: String,
        onCrashReverted: () -> Unit,
        block: (effectiveDriverPath: String) -> T,
    ): T {
        if (driverPath.isBlank()) {
            return block("")
        }
        val safeToTry = beginProbe(context, driverPath)
        if (!safeToTry) {
            onCrashReverted()
            return block("")
        }
        var succeeded = false
        return try {
            val out = block(driverPath)
            succeeded = true
            out
        } finally {
            endProbe(context, markSuccess = succeeded)
        }
    }
}
