package me.magnum.melonds.impl

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import me.magnum.melonds.common.retroarch.RetroArchShaderArchive
import me.magnum.melonds.domain.model.DownloadProgress
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RetroArchShaderLibraryManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sharedPreferences: SharedPreferences,
) {

    companion object {
        private const val TAG = "RetroArchShaderLibrary"

        const val SHADER_PACKAGE_URL = "https://buildbot.libretro.com/assets/frontend/shaders_slang.zip"

        const val KEY_LIBRARY_VERSION = "video_retroarch_shader_library_version"

        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 30_000
        private const val USER_AGENT = "melonDS-android-shaders"

        private const val SPACE_HEADROOM_BYTES = 32L * 1024 * 1024

        private const val EXTRACTED_SIZE_FACTOR = 4L
        private const val BUNDLED_SHADER_REVISION = 2
    }

    class ShaderInstallException(val reason: Reason, val requiredBytes: Long = 0) : Exception(reason.name) {
        enum class Reason {
            NoNetwork,
            NotEnoughSpace,
            HttpError,
            Truncated,
            CorruptArchive,
        }
    }

    data class RemoteShaderPackage(
        val contentLength: Long,
        val lastModified: String?,
    )

    data class ShaderLibraryManifest(
        val sourceUrl: String,
        val remoteLastModified: String?,
        val remoteContentLength: Long,
        val installedAtMillis: Long,
        val installedBytes: Long,
        val fileCount: Int,
        val rootSubdirectory: String?,
    )

    sealed interface InstallProgress {
        data class Downloading(val update: DownloadProgress.DownloadUpdate) : InstallProgress
        data class Extracting(val entriesDone: Int, val entriesTotal: Int) : InstallProgress
        data object Finalizing : InstallProgress
    }

    private fun isDirectoryWritable(dir: File): Boolean {
        return runCatching {
            if (!dir.exists() && !dir.mkdirs()) return@runCatching false
            if (!dir.isDirectory) return@runCatching false
            val probe = File(dir, ".write_probe_${UUID.randomUUID()}")
            val created = probe.createNewFile()
            if (created) probe.delete()
            created
        }.getOrDefault(false)
    }

    private val shaderRoot: File by lazy {
        val extRoot = runCatching { android.os.Environment.getExternalStorageDirectory() }.getOrNull()
        val extDir = extRoot?.let { File(it, "STORM DS/shaders/retroarch-shaders") }
        if (extDir != null && isDirectoryWritable(extDir)) {
            extDir
        } else {
            File(context.filesDir, "retroarch-shaders")
        }
    }
    private val installedRoot: File get() = File(shaderRoot, "installed")
    val bundledRoot: File get() = File(shaderRoot, "bundled")
    private val manifestFile: File get() = File(shaderRoot, "installed.json")
    @Volatile private var bundledExtracted: Boolean = false
    private val bundledExtractLock = Any()
    private val downloadFile: File get() {
        val extRoot = runCatching { android.os.Environment.getExternalStorageDirectory() }.getOrNull()
        val extCacheDir = extRoot?.let { File(it, "STORM DS/cache/retroarch-shaders") }
        val cacheDir = if (extCacheDir != null && isDirectoryWritable(extCacheDir)) {
            extCacheDir
        } else {
            File(context.cacheDir, "retroarch-shaders")
        }
        return File(cacheDir, "shaders_slang.zip.part")
    }

    val libraryRoot: File?
        get() {
            if (!installedRoot.isDirectory) {
                return null
            }
            val subdirectory = readManifest()?.rootSubdirectory
            val root = if (subdirectory.isNullOrBlank()) installedRoot else File(installedRoot, subdirectory)
            return root.takeIf { it.isDirectory }
        }

    fun isInstalled(): Boolean = libraryRoot != null

    fun ensureBundledShadersExtracted(): File {
        val target = bundledRoot
        val revFile = File(target, ".bundled_revision")
        val revMatches = revFile.isFile && runCatching { revFile.readText().trim().toInt() }.getOrNull() == BUNDLED_SHADER_REVISION
        if (bundledExtracted && target.isDirectory && revMatches) {
            return target
        }
        synchronized(bundledExtractLock) {
            val lockedRevMatches = revFile.isFile && runCatching { revFile.readText().trim().toInt() }.getOrNull() == BUNDLED_SHADER_REVISION
            if (bundledExtracted && target.isDirectory && lockedRevMatches) {
                return target
            }
            runCatching {
                target.mkdirs()
                extractAssetTree("shaders", target, forceOverwrite = !lockedRevMatches)
                revFile.writeText(BUNDLED_SHADER_REVISION.toString())
                bundledExtracted = true
            }.onFailure {
                Log.w(TAG, "Failed to extract bundled shaders", it)
            }
        }
        return target
    }

    fun resolveBundledOrInstalledRoot(relativePath: String? = null): File {
        val installed = libraryRoot
        if (installed != null) {
            if (relativePath.isNullOrBlank() || File(installed, relativePath).isFile) {
                return installed
            }
        }
        return ensureBundledShadersExtracted()
    }

    private fun extractAssetTree(assetPath: String, destFile: File, forceOverwrite: Boolean = false) {
        val children = runCatching { context.assets.list(assetPath) }.getOrNull()
        if (!children.isNullOrEmpty()) {
            if (!destFile.exists()) {
                destFile.mkdirs()
            }
            for (child in children) {
                extractAssetTree("$assetPath/$child", File(destFile, child), forceOverwrite)
            }
            return
        }

        runCatching {
            context.assets.open(assetPath).use { input ->
                val bytes = input.readBytes()
                if (!forceOverwrite && destFile.isFile && destFile.length() == bytes.size.toLong()) {
                    return@runCatching
                }
                destFile.parentFile?.mkdirs()
                FileOutputStream(destFile).use { output ->
                    output.write(bytes)
                }
            }
        }
    }

    fun readManifest(): ShaderLibraryManifest? {
        if (!manifestFile.isFile) {
            return null
        }

        return runCatching {
            val json = JSONObject(manifestFile.readText())
            fun optNullableString(name: String): String? {
                return if (json.isNull(name)) null else json.optString(name).takeIf { it.isNotBlank() }
            }

            ShaderLibraryManifest(
                sourceUrl = json.optString("sourceUrl", SHADER_PACKAGE_URL),
                remoteLastModified = optNullableString("remoteLastModified"),
                remoteContentLength = json.optLong("remoteContentLength"),
                installedAtMillis = json.optLong("installedAtMillis"),
                installedBytes = json.optLong("installedBytes"),
                fileCount = json.optInt("fileCount"),
                rootSubdirectory = optNullableString("rootSubdirectory"),
            )
        }.getOrNull()
    }

    fun fetchRemoteInfo(): RemoteShaderPackage {
        val connection = openConnection("HEAD")
        try {
            val responseCode = connection.responseCode
            if (responseCode !in 200..299) {
                throw ShaderInstallException(ShaderInstallException.Reason.HttpError)
            }
            return RemoteShaderPackage(
                contentLength = connection.contentLengthLong,
                lastModified = connection.getHeaderField("Last-Modified"),
            )
        } catch (e: ShaderInstallException) {
            throw e
        } catch (e: Exception) {
            throw ShaderInstallException(ShaderInstallException.Reason.NoNetwork)
        } finally {
            connection.disconnect()
        }
    }

    fun isUpdateAvailable(remote: RemoteShaderPackage): Boolean {
        val manifest = readManifest() ?: return true
        if (remote.lastModified != null && manifest.remoteLastModified != null) {
            return remote.lastModified != manifest.remoteLastModified
        }
        return remote.contentLength > 0 && remote.contentLength != manifest.remoteContentLength
    }

    suspend fun install(onProgress: (InstallProgress) -> Unit) {
        val remote = fetchRemoteInfo()
        ensureEnoughFreeSpace(remote.contentLength)

        val pendingRoot = File(shaderRoot, "pending-${UUID.randomUUID()}")
        try {
            download(remote, onProgress)
            extract(pendingRoot, onProgress)

            onProgress(InstallProgress.Finalizing)
            val rootSubdirectory = RetroArchShaderArchive.detectRootSubdirectory(pendingRoot)

            installedRoot.deleteRecursively()
            installedRoot.parentFile?.mkdirs()
            if (!pendingRoot.renameTo(installedRoot)) {
                throw ShaderInstallException(ShaderInstallException.Reason.CorruptArchive)
            }

            writeManifest(remote, rootSubdirectory)
            bumpLibraryVersion()
        } catch (e: Throwable) {
            pendingRoot.deleteRecursively()
            throw e
        } finally {
            downloadFile.delete()
        }
    }

    fun importLocalDirectory(sourceDir: File): Result<Int> {
        if (!sourceDir.exists() || !sourceDir.isDirectory) {
            return Result.failure(IllegalArgumentException("Source shader directory does not exist"))
        }

        val pendingRoot = File(shaderRoot, "pending-${UUID.randomUUID()}")
        return runCatching {
            pendingRoot.mkdirs()
            if (!sourceDir.copyRecursively(pendingRoot, overwrite = true)) {
                throw IllegalStateException("Failed to copy shader files from ${sourceDir.absolutePath}")
            }

            val rootSubdirectory = RetroArchShaderArchive.detectRootSubdirectory(pendingRoot)
            installedRoot.deleteRecursively()
            installedRoot.parentFile?.mkdirs()
            if (!pendingRoot.renameTo(installedRoot)) {
                installedRoot.mkdirs()
                pendingRoot.copyRecursively(installedRoot, overwrite = true)
                pendingRoot.deleteRecursively()
            }

            val effectiveRoot = if (rootSubdirectory.isNullOrBlank()) {
                installedRoot
            } else {
                File(installedRoot, rootSubdirectory)
            }
            val presetCount = effectiveRoot.walkTopDown()
                .count { it.isFile && it.extension.equals("slangp", ignoreCase = true) }

            var installedBytes = 0L
            var fileCount = 0
            installedRoot.walkTopDown().forEach {
                if (it.isFile) {
                    installedBytes += it.length()
                    fileCount++
                }
            }

            val json = JSONObject().apply {
                put("sourceUrl", sourceDir.absolutePath)
                put("remoteContentLength", installedBytes)
                put("installedAtMillis", System.currentTimeMillis())
                put("installedBytes", installedBytes)
                put("fileCount", fileCount)
                rootSubdirectory?.let { put("rootSubdirectory", it) }
            }
            manifestFile.parentFile?.mkdirs()
            manifestFile.writeText(json.toString())
            bumpLibraryVersion()
            presetCount
        }.onFailure {
            pendingRoot.deleteRecursively()
        }
    }

    fun uninstall() {
        installedRoot.deleteRecursively()
        manifestFile.delete()
        File(shaderRoot, "current").deleteRecursively()
        downloadFile.delete()
        sharedPreferences.edit()
            .remove("video_retroarch_shader_preset")
            .apply()
        bumpLibraryVersion()
    }

    fun installedSizeBytes(): Long {
        if (!installedRoot.isDirectory) {
            return 0
        }
        return readManifest()?.installedBytes?.takeIf { it > 0 }
            ?: installedRoot.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    private fun ensureEnoughFreeSpace(contentLength: Long) {
        if (contentLength <= 0) {
            return
        }

        val required = contentLength + contentLength * EXTRACTED_SIZE_FACTOR + SPACE_HEADROOM_BYTES
        shaderRoot.mkdirs()
        val spaceTarget = if (shaderRoot.exists()) shaderRoot else context.filesDir
        val usable = spaceTarget.usableSpace
        if (usable < required) {
            Log.w(TAG, "Not enough space for shader install: need $required, have $usable")
            throw ShaderInstallException(ShaderInstallException.Reason.NotEnoughSpace, required)
        }
    }

    private suspend fun download(remote: RemoteShaderPackage, onProgress: (InstallProgress) -> Unit) {
        downloadFile.parentFile?.mkdirs()
        downloadFile.delete()

        val connection = openConnection("GET")
        try {
            val responseCode = try {
                connection.responseCode
            } catch (e: Exception) {
                throw ShaderInstallException(ShaderInstallException.Reason.NoNetwork)
            }
            if (responseCode !in 200..299) {
                throw ShaderInstallException(ShaderInstallException.Reason.HttpError)
            }

            val totalSize = connection.contentLengthLong.takeIf { it > 0 } ?: remote.contentLength
            var downloaded = 0L
            connection.inputStream.use { input ->
                FileOutputStream(downloadFile).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) {
                            break
                        }
                        output.write(buffer, 0, read)
                        downloaded += read
                        onProgress(InstallProgress.Downloading(DownloadProgress.DownloadUpdate(totalSize, downloaded)))
                    }
                }
            }

            if (totalSize > 0 && downloadFile.length() != totalSize) {
                throw ShaderInstallException(ShaderInstallException.Reason.Truncated)
            }
        } catch (e: ShaderInstallException) {
            throw e
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            throw ShaderInstallException(ShaderInstallException.Reason.NoNetwork)
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun extract(pendingRoot: File, onProgress: (InstallProgress) -> Unit) {
        try {
            RetroArchShaderArchive.extract(downloadFile, pendingRoot) { done, total ->
                onProgress(InstallProgress.Extracting(done, total))
            }
        } catch (e: RetroArchShaderArchive.InvalidArchiveException) {
            throw ShaderInstallException(ShaderInstallException.Reason.CorruptArchive)
        }
    }

    private fun writeManifest(remote: RemoteShaderPackage, rootSubdirectory: String?) {
        var installedBytes = 0L
        var fileCount = 0
        installedRoot.walkTopDown().forEach {
            if (it.isFile) {
                installedBytes += it.length()
                fileCount++
            }
        }

        val json = JSONObject().apply {
            put("sourceUrl", SHADER_PACKAGE_URL)
            put("remoteContentLength", remote.contentLength)
            put("installedAtMillis", System.currentTimeMillis())
            put("installedBytes", installedBytes)
            put("fileCount", fileCount)
            remote.lastModified?.let { put("remoteLastModified", it) }
            rootSubdirectory?.let { put("rootSubdirectory", it) }
        }
        manifestFile.parentFile?.mkdirs()
        manifestFile.writeText(json.toString())
    }

    private fun bumpLibraryVersion() {
        sharedPreferences.edit()
            .putLong(KEY_LIBRARY_VERSION, System.currentTimeMillis())
            .apply()
    }

    private fun openConnection(method: String): HttpURLConnection {
        return (URL(SHADER_PACKAGE_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("User-Agent", USER_AGENT)
        }
    }
}
