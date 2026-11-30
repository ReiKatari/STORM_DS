package me.magnum.melonds.github.services

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import me.magnum.melonds.common.providers.UpdateContentProvider
import me.magnum.melonds.domain.model.DownloadProgress
import me.magnum.melonds.domain.model.appupdate.AppUpdate
import me.magnum.melonds.domain.services.UpdateInstallManager
import me.magnum.melonds.github.GITHUB_RELEASE_URL_PREFIX
import me.magnum.melonds.github.STORM_GAMES_WORLD_ALT_DOWNLOAD_URL_PREFIX
import me.magnum.melonds.github.STORM_GAMES_WORLD_ALT_RELEASE_URL_PREFIX
import me.magnum.melonds.github.STORM_GAMES_WORLD_DOWNLOAD_URL_PREFIX
import me.magnum.melonds.github.STORM_GAMES_WORLD_RELEASE_URL_PREFIX
import me.magnum.melonds.sgw.ParallelRangeDownloader
import me.magnum.melonds.sgw.SgwSmartDns
import me.magnum.melonds.utils.PackageManagerCompat
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class GitHubUpdateInstallManager(private val context: Context) : UpdateInstallManager {
    private val updateHttpClient: OkHttpClient by lazy {
        SgwSmartDns.createFastHttpClient(
            connectTimeoutSec = 15L,
            readTimeoutSec = 45L,
            writeTimeoutSec = 30L,
            callTimeoutSec = 0L,
            maxRequestsPerHost = 16,
        )
    }

    private fun getUpdatesDirectory(): File {
        return File(context.cacheDir, "updates").apply { mkdirs() }
    }

    fun canRequestPackageInstalls(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(true)
    }

    private val notificationHelper by lazy { UpdateNotificationHelper(context) }

    override fun downloadAndInstallUpdate(update: AppUpdate): Flow<DownloadProgress> = channelFlow {
        val versionLabel = update.releaseTag.ifBlank { update.newVersion.toString() }
        var finishedCleanly = false
        try {
            val updatesFolder = getUpdatesDirectory()
            if (!updatesFolder.isDirectory && !updatesFolder.mkdirs()) {
                notificationHelper.showFailed(versionLabel)
                finishedCleanly = true
                send(DownloadProgress.DownloadFailed)
                return@channelFlow
            }

            val destinationFile = File(updatesFolder, "update.apk")
            if (destinationFile.isFile && !destinationFile.delete()) {
                notificationHelper.showFailed(versionLabel)
                finishedCleanly = true
                send(DownloadProgress.DownloadFailed)
                return@channelFlow
            }

            if (!hasTrustedOrigin(update)) {
                Log.w(TAG, "Rejected update with an unexpected release origin: ${update.sourceReleaseUrl}")
                notificationHelper.showFailed(versionLabel)
                finishedCleanly = true
                send(DownloadProgress.DownloadFailed)
                return@channelFlow
            }

            val primaryUrl = update.downloadUri.toString()
            val candidateUrls = buildCandidateDownloadUrls(update)
            val (rankedUrls, probeMap) = if (candidateUrls.size > 1) {
                ParallelRangeDownloader.rankMirrorsBySpeed(
                    client = updateHttpClient,
                    urls = candidateUrls,
                    userAgent = UPDATER_USER_AGENT,
                    acceptHeader = APK_ACCEPT_HEADER,
                )
            } else {
                candidateUrls to emptyMap()
            }
            var verifiedApkReady = false

            for (candidateUrl in rankedUrls) {
                if (!isActive) break
                try {
                    if (destinationFile.isFile) {
                        destinationFile.delete()
                    }
                    val probe = probeMap[candidateUrl]
                        ?: ParallelRangeDownloader.probeUrl(
                            client = updateHttpClient,
                            url = candidateUrl,
                            userAgent = UPDATER_USER_AGENT,
                            acceptHeader = APK_ACCEPT_HEADER,
                        )
                    if (!probe.ok && probe.httpCode == 404) {
                        continue
                    }

                    val expectedTotal = probe.totalBytes.takeIf { it > 0L }
                        ?: update.binarySize.takeIf { it > 0L }
                        ?: 0L
                    val lastNotifyMs = AtomicLong(0L)
                    val lastPct = AtomicInteger(-1)
                    fun reportUpdateProgress(downloaded: Long, total: Long) {
                        val effectiveTotal = total.takeIf { it > 0L } ?: expectedTotal
                        trySend(DownloadProgress.DownloadUpdate(effectiveTotal, downloaded))
                        val nowMs = SystemClock.elapsedRealtime()
                        val pct = if (effectiveTotal > 0L) {
                            ((downloaded * 100L) / effectiveTotal).toInt().coerceIn(0, 100)
                        } else {
                            -1
                        }
                        val prevPct = lastPct.get()
                        if (downloaded == 0L ||
                            (nowMs - lastNotifyMs.get()) >= 400L ||
                            (pct >= 0 && pct >= prevPct + 5) ||
                            (effectiveTotal > 0L && downloaded >= effectiveTotal)
                        ) {
                            lastNotifyMs.set(nowMs)
                            if (pct >= 0) lastPct.set(pct)
                            notificationHelper.showProgress(versionLabel, downloaded, effectiveTotal)
                        }
                    }

                    var streamCompleted = false
                    if (probe.ok && probe.supportsRange && probe.totalBytes >= MIN_PARALLEL_APK_BYTES) {
                        streamCompleted = ParallelRangeDownloader.downloadParallelToFile(
                            client = updateHttpClient,
                            url = candidateUrl,
                            targetFile = destinationFile,
                            totalBytes = probe.totalBytes,
                            maxChunks = ParallelRangeDownloader.DEFAULT_MAX_CHUNKS,
                            userAgent = UPDATER_USER_AGENT,
                            acceptHeader = APK_ACCEPT_HEADER,
                            onProgress = ::reportUpdateProgress,
                            isCancelled = { !isActive },
                        )
                    }

                    if (!streamCompleted && isActive) {
                        if (destinationFile.isFile) {
                            destinationFile.delete()
                        }
                        streamCompleted = downloadApkSingleStream(
                            candidateUrl = candidateUrl,
                            destinationFile = destinationFile,
                            fallbackTotalSize = expectedTotal,
                            isActive = { isActive },
                            onProgress = ::reportUpdateProgress,
                        )
                    }

                    if (streamCompleted) {
                        val enforceExactSize = (candidateUrl == primaryUrl) && update.binarySize > 0L
                        if (validateDownloadedApk(update, destinationFile, enforceExactSize)) {
                            verifiedApkReady = true
                            break
                        } else {
                            Log.w(TAG, "Downloaded APK from $candidateUrl failed validation, deleting and trying next mirror")
                            runCatching { destinationFile.delete() }
                        }
                    }
                } catch (e: CancellationException) {
                    runCatching { if (destinationFile.isFile) destinationFile.delete() }
                    throw e
                } catch (e: Throwable) {
                    Log.w(TAG, "Download attempt failed from $candidateUrl, trying next mirror if available", e)
                    runCatching { if (destinationFile.isFile) destinationFile.delete() }
                }
            }

            if (!verifiedApkReady) {
                runCatching { if (destinationFile.isFile) destinationFile.delete() }
                notificationHelper.showFailed(versionLabel)
                finishedCleanly = true
                send(DownloadProgress.DownloadFailed)
                return@channelFlow
            }

            if (!canRequestPackageInstalls()) {
                notificationHelper.showInstallPermissionRequired(versionLabel)
                finishedCleanly = true
                send(DownloadProgress.InstallPermissionRequired(destinationFile.absolutePath))
                return@channelFlow
            }

            val installIntent = buildInstallIntent(destinationFile)
            if (installIntent != null && openInstaller(destinationFile)) {
                notificationHelper.cancel()
                finishedCleanly = true
                send(DownloadProgress.DownloadComplete)
            } else {
                if (installIntent != null) {
                    notificationHelper.showReadyToInstall(versionLabel, installIntent)
                } else {
                    notificationHelper.showFailed(versionLabel)
                }
                finishedCleanly = true
                send(DownloadProgress.DownloadFailed)
            }
        } finally {
            if (!finishedCleanly) {
                notificationHelper.cancel()
            }
        }
    }.flowOn(Dispatchers.IO)

    private fun downloadApkSingleStream(
        candidateUrl: String,
        destinationFile: File,
        fallbackTotalSize: Long,
        isActive: () -> Boolean,
        onProgress: (downloaded: Long, total: Long) -> Unit,
    ): Boolean {
        val request = Request.Builder()
            .url(candidateUrl)
            .header("User-Agent", UPDATER_USER_AGENT)
            .header("Accept", APK_ACCEPT_HEADER)
            .header("Accept-Encoding", "identity")
            .build()
        val call = updateHttpClient.newCall(request)
        call.execute().use { response ->
            if (!response.isSuccessful) return false
            val body = response.body ?: return false
            val headerSize = body.contentLength().takeIf { it > 0L } ?: 0L
            val totalSize = headerSize.takeIf { it > 0L } ?: fallbackTotalSize
            var downloaded = 0L
            var lastEmitMs = SystemClock.elapsedRealtime()
            var lastPct = -1
            onProgress(0L, totalSize)

            body.byteStream().use { input ->
                BufferedOutputStream(
                    destinationFile.outputStream(),
                    ParallelRangeDownloader.IO_BUFFER_BYTES,
                ).use { output ->
                    val buffer = ByteArray(ParallelRangeDownloader.IO_BUFFER_BYTES)
                    while (true) {
                        if (!isActive()) {
                            call.cancel()
                            throw CancellationException("Cancelled")
                        }
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read == 0) continue
                        output.write(buffer, 0, read)
                        downloaded += read
                        val nowMs = SystemClock.elapsedRealtime()
                        val pct = if (totalSize > 0L) ((downloaded * 100L) / totalSize).toInt().coerceIn(0, 100) else -1
                        if ((nowMs - lastEmitMs) >= 60L || (pct >= 0 && pct > lastPct) || (totalSize > 0L && downloaded >= totalSize)) {
                            onProgress(downloaded, totalSize)
                            lastEmitMs = nowMs
                            lastPct = pct
                        }
                    }
                    output.flush()
                }
            }
            if (totalSize > 0L && downloaded > 0L) {
                onProgress(downloaded, totalSize)
            }
            return destinationFile.isFile && destinationFile.length() > 0L
        }
    }

    private fun buildCandidateDownloadUrls(update: AppUpdate): List<String> {
        val primary = update.downloadUri.toString()
        val fileName = primary.substringAfterLast('/').substringBefore('?')
        val urls = linkedSetOf(primary)
        // Preserve user's selected mirror first; add opposite mirror URLs only as fallback
        update.mirrorSources.values.forEach { option ->
            val altUrl = option.downloadUri.toString()
            if (altUrl != primary) {
                urls.add(altUrl)
            }
        }
        if (fileName.endsWith(".apk", ignoreCase = true)) {
            if (!primary.contains("stormgamesworld.ru", ignoreCase = true)) {
                urls.add("$STORM_GAMES_WORLD_DOWNLOAD_URL_PREFIX$fileName")
            }
            if (!primary.contains("storm-games.world", ignoreCase = true)) {
                urls.add("$STORM_GAMES_WORLD_ALT_DOWNLOAD_URL_PREFIX$fileName")
            }
            if (update.releaseTag.isNotBlank() && !primary.contains("github.com", ignoreCase = true)) {
                urls.add("${GITHUB_RELEASE_URL_PREFIX}download/${update.releaseTag}/$fileName")
            }
        }
        return urls.toList()
    }

    @Suppress("DEPRECATION")
    internal fun validateDownloadedApk(
        update: AppUpdate,
        apkFile: File,
        enforceExactSize: Boolean = true,
    ): Boolean {
        if (!apkFile.isFile || apkFile.length() <= 0L) return reject("missing_apk")
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        val archive = getArchivePackageInfo(apkFile, flags) ?: return reject("unreadable_apk")
        val installed = PackageManagerCompat.getPackageInfo(
            context.packageManager,
            context.packageName,
            flags,
        )

        val rejection = UpdateApkValidationPolicy.validate(
            candidate = archive.toValidationMetadata(),
            installed = installed.toValidationMetadata(),
            expectedVersion = update.newVersion,
            requireSemanticVersionMatch = update.type == AppUpdate.Type.PRODUCTION,
            expectedSize = if (enforceExactSize) update.binarySize else 0L,
            actualSize = apkFile.length(),
        )
        return rejection == null || reject(rejection.name.lowercase())
    }

    private fun hasTrustedOrigin(update: AppUpdate): Boolean {
        val validReleaseOrigin = update.sourceReleaseUrl.startsWith("${GITHUB_RELEASE_URL_PREFIX}tag/", ignoreCase = true) ||
            update.sourceReleaseUrl.startsWith(STORM_GAMES_WORLD_RELEASE_URL_PREFIX, ignoreCase = true) ||
            update.sourceReleaseUrl.startsWith(STORM_GAMES_WORLD_ALT_RELEASE_URL_PREFIX, ignoreCase = true)
        val downloadUrl = update.downloadUri.toString()
        val validDownloadOrigin = downloadUrl.startsWith("${GITHUB_RELEASE_URL_PREFIX}download/", ignoreCase = true) ||
            downloadUrl.startsWith(STORM_GAMES_WORLD_DOWNLOAD_URL_PREFIX, ignoreCase = true) ||
            downloadUrl.startsWith(STORM_GAMES_WORLD_ALT_DOWNLOAD_URL_PREFIX, ignoreCase = true)
        return validReleaseOrigin && validDownloadOrigin
    }

    fun buildInstallIntent(destinationFile: File): Intent? {
        if (!destinationFile.isFile || destinationFile.length() <= 0L) {
            return null
        }
        val fileUri = runCatching {
            UpdateContentProvider.getUpdateFileUri(context, destinationFile)
        }.onFailure {
            Log.e(TAG, "Failed to resolve content URI for update APK", it)
        }.getOrNull() ?: return null
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(fileUri, APK_MIME)
            clipData = ClipData.newRawUri("update.apk", fileUri)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION
        }
    }

    fun openInstaller(destinationFile: File): Boolean {
        val installIntent = buildInstallIntent(destinationFile) ?: return false
        return runCatching {
            context.startActivity(installIntent)
            true
        }.onFailure {
            Log.e(TAG, "Failed to launch APK installer intent", it)
        }.getOrDefault(false)
    }

    @Suppress("DEPRECATION")
    private fun getArchivePackageInfo(file: File, flags: Int): PackageInfo? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageArchiveInfo(
                file.absolutePath,
                PackageManager.PackageInfoFlags.of(flags.toLong()),
            )
        } else {
            context.packageManager.getPackageArchiveInfo(file.absolutePath, flags)
        }
    }

    @Suppress("DEPRECATION")
    private fun signerDigests(packageInfo: PackageInfo): Set<String> {
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = packageInfo.signingInfo
            if (signingInfo != null) {
                signingInfo.apkContentsSigners?.takeIf { it.isNotEmpty() }
                    ?: signingInfo.signingCertificateHistory.orEmpty()
            } else {
                emptyArray()
            }
        } else {
            packageInfo.signatures.orEmpty()
        }
        return signatures.mapTo(mutableSetOf()) {
            MessageDigest.getInstance("SHA-256").digest(it.toByteArray()).toHex()
        }
    }

    private fun PackageInfo.toValidationMetadata() = UpdateApkMetadata(
        packageName = packageName,
        versionCode = longVersionCodeCompat(),
        versionName = versionName,
        signerDigests = signerDigests(this),
    )

    @Suppress("DEPRECATION")
    private fun PackageInfo.longVersionCodeCompat(): Long {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) longVersionCode else versionCode.toLong()
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private fun reject(reason: String): Boolean {
        Log.w(TAG, "Downloaded update rejected reason=$reason")
        return false
    }

    private companion object {
        const val TAG = "GitHubUpdateInstall"
        const val APK_MIME = "application/vnd.android.package-archive"
        const val UPDATER_USER_AGENT = "STORM-DS-Updater"
        const val APK_ACCEPT_HEADER = "application/octet-stream, */*"
        const val MIN_PARALLEL_APK_BYTES = 2L * 1024 * 1024
    }
}
