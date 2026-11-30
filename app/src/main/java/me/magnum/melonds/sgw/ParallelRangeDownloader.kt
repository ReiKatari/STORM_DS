package me.magnum.melonds.sgw

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.URLDecoder
import java.util.Collections
import java.util.concurrent.atomic.AtomicLong

object ParallelRangeDownloader {
    const val IO_BUFFER_BYTES = 256 * 1024
    const val DEFAULT_PARALLEL_THRESHOLD_BYTES = 4L * 1024 * 1024
    const val DEFAULT_MAX_CHUNKS = 4
    const val PROGRESS_THROTTLE_MS = 80L

    private val CONTENT_RANGE_TOTAL_REGEX = Regex("""bytes\s+\d+-\d+/(\d+)""", RegexOption.IGNORE_CASE)

    private fun monotonicMillis(): Long = System.nanoTime() / 1_000_000L

    data class ByteRange(
        val start: Long,
        val end: Long,
    ) {
        val length: Long get() = (end - start) + 1L
    }

    data class ProbeResult(
        val url: String,
        val ok: Boolean,
        val httpCode: Int?,
        val supportsRange: Boolean,
        val totalBytes: Long,
        val contentType: String,
        val suggestedFileName: String?,
        val elapsedMs: Long,
        val errorMessage: String? = null,
    )

    internal fun parseTotalBytesFromContentRange(header: String?): Long? {
        if (header.isNullOrBlank()) return null
        val match = CONTENT_RANGE_TOTAL_REGEX.find(header.trim()) ?: return null
        return match.groupValues.getOrNull(1)?.toLongOrNull()?.takeIf { it > 0L }
    }

    internal fun computeChunkRanges(
        totalBytes: Long,
        maxChunks: Int = DEFAULT_MAX_CHUNKS,
        minBytesPerChunk: Long = 2L * 1024 * 1024,
    ): List<ByteRange> {
        if (totalBytes <= 0L) return emptyList()
        val maxBySize = (totalBytes / minBytesPerChunk.coerceAtLeast(1L)).toInt().coerceAtLeast(1)
        val chunks = maxChunks.coerceAtLeast(1).coerceAtMost(maxBySize)
        if (chunks == 1) {
            return listOf(ByteRange(0L, totalBytes - 1L))
        }
        val baseSize = totalBytes / chunks
        val remainder = totalBytes % chunks
        val out = ArrayList<ByteRange>(chunks)
        var offset = 0L
        for (i in 0 until chunks) {
            val size = baseSize + if (i < remainder) 1L else 0L
            val end = offset + size - 1L
            out.add(ByteRange(offset, end))
            offset = end + 1L
        }
        return out
    }

    internal fun parseHeaderFileName(
        xFilename: String?,
        contentDisposition: String?,
    ): String? {
        if (!xFilename.isNullOrBlank()) {
            val decoded = runCatching { URLDecoder.decode(xFilename.trim(), "UTF-8") }.getOrDefault(xFilename.trim())
            val clean = decoded.substringAfterLast('/').substringAfterLast('\\').trim()
            if (clean.isNotBlank()) return clean
        }
        if (!contentDisposition.isNullOrBlank()) {
            val utf8Match = Regex("""filename\*\s*=\s*(?:UTF-8''|utf-8'')?([^;\r\n]+)""", RegexOption.IGNORE_CASE)
                .find(contentDisposition)
            if (utf8Match != null) {
                val raw = utf8Match.groupValues[1].trim().trim('"')
                val decoded = runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)
                val clean = decoded.substringAfterLast('/').substringAfterLast('\\').trim()
                if (clean.isNotBlank()) return clean
            }
            val plainMatch = Regex("""filename\s*=\s*"?([^";\r\n]+)"?""", RegexOption.IGNORE_CASE)
                .find(contentDisposition)
            if (plainMatch != null) {
                val clean = plainMatch.groupValues[1].trim().substringAfterLast('/').substringAfterLast('\\').trim()
                if (clean.isNotBlank()) return clean
            }
        }
        return null
    }

    suspend fun probeUrl(
        client: OkHttpClient,
        url: String,
        userAgent: String,
        acceptHeader: String = "*/*",
    ): ProbeResult = withContext(Dispatchers.IO) {
        val startedMs = monotonicMillis()
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .header("Accept", acceptHeader)
            .header("Accept-Encoding", "identity")
            .header("Range", "bytes=0-0")
            .build()
        val call = client.newCall(request)
        val completionHandle = currentCoroutineContext()[Job]?.invokeOnCompletion {
            call.cancel()
        }
        try {
            call.execute().use { response ->
                val elapsedMs = (monotonicMillis() - startedMs).coerceAtLeast(1L)
                val body = response.body
                val contentType = (response.header("Content-Type") ?: body?.contentType()?.toString())
                    .orEmpty()
                    .lowercase()
                if (!response.isSuccessful && response.code != 206) {
                    return@withContext ProbeResult(
                        url = url,
                        ok = false,
                        httpCode = response.code,
                        supportsRange = false,
                        totalBytes = -1L,
                        contentType = contentType,
                        suggestedFileName = null,
                        elapsedMs = elapsedMs,
                        errorMessage = "HTTP ${response.code}",
                    )
                }
                if (contentType.contains("text/html") || contentType.contains("application/json")) {
                    return@withContext ProbeResult(
                        url = url,
                        ok = false,
                        httpCode = response.code,
                        supportsRange = false,
                        totalBytes = -1L,
                        contentType = contentType,
                        suggestedFileName = null,
                        elapsedMs = elapsedMs,
                        errorMessage = "Unexpected content-type: $contentType",
                    )
                }

                val contentRangeTotal = parseTotalBytesFromContentRange(response.header("Content-Range"))
                val acceptRangesBytes = response.header("Accept-Ranges")
                    ?.contains("bytes", ignoreCase = true) == true
                val supportsRange = (response.code == 206 && contentRangeTotal != null) ||
                    (response.code == 200 && acceptRangesBytes && (body?.contentLength() ?: -1L) > 0L)
                val totalBytes = contentRangeTotal
                    ?: body?.contentLength()?.takeIf { it > 0L }
                    ?: response.header("Content-Length")?.toLongOrNull()?.takeIf { it > 0L }
                    ?: -1L
                val dispName = parseHeaderFileName(
                    xFilename = response.header("X-Filename"),
                    contentDisposition = response.header("Content-Disposition"),
                )

                ProbeResult(
                    url = url,
                    ok = true,
                    httpCode = response.code,
                    supportsRange = supportsRange,
                    totalBytes = totalBytes,
                    contentType = contentType,
                    suggestedFileName = dispName,
                    elapsedMs = elapsedMs,
                )
            }
        } catch (e: CancellationException) {
            call.cancel()
            throw e
        } catch (t: Throwable) {
            ProbeResult(
                url = url,
                ok = false,
                httpCode = null,
                supportsRange = false,
                totalBytes = -1L,
                contentType = "",
                suggestedFileName = null,
                elapsedMs = (monotonicMillis() - startedMs).coerceAtLeast(1L),
                errorMessage = t.message ?: t::class.java.simpleName,
            )
        } finally {
            completionHandle?.dispose()
        }
    }

    /**
     * Probes candidate mirror URLs concurrently and returns them ordered fastest-healthy-first,
     * keeping failed/unprobed non-404 fallbacks behind healthy mirrors and pushing 404s last.
     */
    suspend fun rankMirrorsBySpeed(
        client: OkHttpClient,
        urls: List<String>,
        userAgent: String,
        acceptHeader: String = "*/*",
        probeWindowMs: Long = 3_500L,
    ): Pair<List<String>, Map<String, ProbeResult>> {
        if (urls.size <= 1) {
            return urls to emptyMap()
        }
        val probeResults = withTimeoutOrNull(probeWindowMs) {
            coroutineScope {
                urls.map { candidate ->
                    async(Dispatchers.IO) {
                        probeUrl(client, candidate, userAgent, acceptHeader)
                    }
                }.awaitAll()
            }
        } ?: emptyList()

        val resultMap = probeResults.associateBy { it.url }
        val healthy = urls.filter { resultMap[it]?.ok == true }
            .sortedBy { resultMap[it]?.elapsedMs ?: Long.MAX_VALUE }
        val unknownOrTransient = urls.filter { url ->
            val r = resultMap[url]
            r == null || (!r.ok && r.httpCode != 404)
        }
        val notFound = urls.filter { resultMap[it]?.httpCode == 404 }
        return (healthy + unknownOrTransient + notFound).distinct() to resultMap
    }

    /**
     * Downloads [url] in parallel HTTP Range slices into a temporary `.par` file, then moves it to
     * [targetFile] only after 100% of bytes are written. Deletes `.par` on any error or cancellation.
     */
    suspend fun downloadParallelToFile(
        client: OkHttpClient,
        url: String,
        targetFile: File,
        totalBytes: Long,
        maxChunks: Int = DEFAULT_MAX_CHUNKS,
        userAgent: String,
        acceptHeader: String = "*/*",
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
        isCancelled: () -> Boolean,
    ): Boolean = withContext(Dispatchers.IO) {
        if (totalBytes <= 0L) return@withContext false
        val ranges = computeChunkRanges(totalBytes, maxChunks = maxChunks)
        if (ranges.size <= 1) return@withContext false

        targetFile.parentFile?.mkdirs()
        val parFile = File(targetFile.parentFile, "${targetFile.name}.par")
        if (parFile.exists()) {
            parFile.delete()
        }

        val activeCalls = Collections.synchronizedSet(HashSet<Call>())
        val completionHandle = currentCoroutineContext()[Job]?.invokeOnCompletion {
            synchronized(activeCalls) {
                activeCalls.toList().forEach { it.cancel() }
            }
        }

        try {
            RandomAccessFile(parFile, "rw").use { raf ->
                raf.setLength(totalBytes)
            }

            val totalDownloaded = AtomicLong(0L)
            val lastProgressMs = AtomicLong(0L)
            val progressLock = Any()

            fun reportProgress(force: Boolean = false) {
                val now = monotonicMillis()
                val dl = totalDownloaded.get().coerceAtMost(totalBytes)
                if (force || now - lastProgressMs.get() >= PROGRESS_THROTTLE_MS || dl >= totalBytes) {
                    synchronized(progressLock) {
                        val innerNow = monotonicMillis()
                        val innerDl = totalDownloaded.get().coerceAtMost(totalBytes)
                        if (force || innerNow - lastProgressMs.get() >= PROGRESS_THROTTLE_MS || innerDl >= totalBytes) {
                            lastProgressMs.set(innerNow)
                            onProgress(innerDl, totalBytes)
                        }
                    }
                }
            }

            reportProgress(force = true)

            coroutineScope {
                val chunkJobs = ranges.map { range ->
                    async(Dispatchers.IO) {
                        downloadChunkWithRetries(
                            client = client,
                            url = url,
                            parFile = parFile,
                            range = range,
                            userAgent = userAgent,
                            acceptHeader = acceptHeader,
                            activeCalls = activeCalls,
                            isCancelled = { isCancelled() || !isActive },
                            onBytesWritten = { delta ->
                                val nowTotal = totalDownloaded.addAndGet(delta)
                                reportProgress(force = nowTotal >= totalBytes)
                            },
                        )
                    }
                }
                chunkJobs.awaitAll()
            }

            if (isCancelled() || !currentCoroutineContext().isActive) {
                parFile.delete()
                return@withContext false
            }

            if (totalDownloaded.get() != totalBytes || parFile.length() != totalBytes) {
                parFile.delete()
                return@withContext false
            }

            reportProgress(force = true)
            if (targetFile.exists()) {
                targetFile.delete()
            }
            if (!parFile.renameTo(targetFile)) {
                parFile.inputStream().buffered(IO_BUFFER_BYTES).use { input ->
                    targetFile.outputStream().buffered(IO_BUFFER_BYTES).use { output ->
                        val buf = ByteArray(IO_BUFFER_BYTES)
                        while (true) {
                            val r = input.read(buf)
                            if (r < 0) break
                            output.write(buf, 0, r)
                        }
                        output.flush()
                    }
                }
                parFile.delete()
            }
            targetFile.isFile && targetFile.length() == totalBytes
        } catch (e: CancellationException) {
            synchronized(activeCalls) { activeCalls.toList().forEach { it.cancel() } }
            parFile.delete()
            throw e
        } catch (_: Throwable) {
            synchronized(activeCalls) { activeCalls.toList().forEach { it.cancel() } }
            parFile.delete()
            false
        } finally {
            completionHandle?.dispose()
        }
    }

    private fun downloadChunkWithRetries(
        client: OkHttpClient,
        url: String,
        parFile: File,
        range: ByteRange,
        userAgent: String,
        acceptHeader: String,
        activeCalls: MutableSet<Call>,
        isCancelled: () -> Boolean,
        onBytesWritten: (Long) -> Unit,
    ) {
        var chunkWritten = 0L
        val expectedChunkBytes = range.length
        var lastErr: Throwable? = null

        for (attempt in 0..2) {
            if (isCancelled()) {
                throw CancellationException("Cancelled by user")
            }
            if (chunkWritten >= expectedChunkBytes) return

            val reqStart = range.start + chunkWritten
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .header("Accept", acceptHeader)
                .header("Accept-Encoding", "identity")
                .header("Range", "bytes=$reqStart-${range.end}")
                .build()

            val call = client.newCall(request)
            activeCalls.add(call)
            try {
                call.execute().use { response ->
                    if (response.code != 206) {
                        throw IOException("Expected HTTP 206 for Range $reqStart-${range.end}, got ${response.code}")
                    }
                    val body = response.body ?: throw IOException("Empty chunk response body")
                    RandomAccessFile(parFile, "rw").use { raf ->
                        raf.seek(reqStart)
                        body.byteStream().use { input ->
                            val buf = ByteArray(IO_BUFFER_BYTES)
                            while (chunkWritten < expectedChunkBytes) {
                                if (isCancelled()) {
                                    call.cancel()
                                    throw CancellationException("Cancelled by user")
                                }
                                val remaining = expectedChunkBytes - chunkWritten
                                val toRead = minOf(buf.size.toLong(), remaining).toInt()
                                val read = input.read(buf, 0, toRead)
                                if (read < 0) break
                                if (read == 0) continue
                                raf.write(buf, 0, read)
                                chunkWritten += read
                                onBytesWritten(read.toLong())
                            }
                        }
                    }
                }
                if (chunkWritten == expectedChunkBytes) {
                    return
                }
                lastErr = IOException("Truncated chunk ($chunkWritten / $expectedChunkBytes)")
            } catch (e: CancellationException) {
                call.cancel()
                throw e
            } catch (t: Throwable) {
                lastErr = t
                if (isCancelled()) {
                    throw CancellationException("Cancelled by user")
                }
            } finally {
                activeCalls.remove(call)
            }
        }
        throw lastErr ?: IOException("Chunk download failed for range ${range.start}-${range.end}")
    }
}
