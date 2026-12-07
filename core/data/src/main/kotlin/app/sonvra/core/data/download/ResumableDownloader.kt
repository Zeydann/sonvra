package app.sonvra.core.data.download

import app.sonvra.core.data.network.CleartextBlockedException
import app.sonvra.core.data.network.SourceTag
import app.sonvra.core.domain.DownloadFailure
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.SSLException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ResponseBody

/**
 * What to fetch into which `.part` file. The URL may be a signed stream URL;
 * it is never logged, stored in the database or put into a failure message.
 */
data class DownloadRequest(
    val sourceId: String,
    val url: String,
    val partFile: File,
    val headers: Map<String, String> = emptyMap(),
    val expectedBytes: Long? = null,
)

sealed interface DownloadOutcome {
    /** [file] is the finalized file, already renamed off its `.part` name. */
    data class Success(
        val file: File,
        val bytes: Long,
        val mimeType: String?,
    ) : DownloadOutcome

    data class Failure(
        val failure: DownloadFailure,
        val detail: String?,
        val bytesDone: Long,
    ) : DownloadOutcome
}

/**
 * The transport the engine drives. A seam for tests: the real implementation is
 * [ResumableDownloader], and a test can cancel or fail without a socket.
 */
fun interface DownloadTransport {
    suspend fun download(
        client: OkHttpClient,
        request: DownloadRequest,
        refresh: suspend () -> DownloadRequest?,
        onProgress: suspend (bytesDone: Long, bytesTotal: Long) -> Unit,
    ): DownloadOutcome
}

/**
 * Range-resumable HTTP download onto a `.part` file, with an atomic rename at
 * the end.
 *
 * Resuming reads the bytes already on disk and asks for `Range: bytes=N-`.
 * Every answer the server can give is handled explicitly:
 *
 * - `206` appends, but only when `Content-Range` starts at exactly N;
 * - `200` means the range was ignored, so the part is truncated and the file
 *   is fetched from zero rather than spliced;
 * - `416` either confirms the part is already the whole file, or restarts;
 * - a short body keeps the part so the next run resumes instead of failing;
 * - `401/403/410` asks the caller for a fresh signed URL and restarts on it,
 *   because a new URL is a different stream and bytes must not be spliced;
 * - a cleartext redirect is blocked by the shared client's tag gate.
 *
 * Once the total size is known and the remainder is large, the bytes are
 * fetched as parallel range requests. Per-connection servers (YouTube's
 * googlevideo caps a single stream at roughly the media bitrate) then scale
 * with the number of connections instead of taking minutes per track. Chunks
 * land in sibling files and are appended to the `.part` in order, so a crash
 * still leaves a contiguous prefix that resumes normally.
 *
 * No progress or URL ever reaches a log. [onProgress] gets (done, total) with
 * total `0` while unknown.
 */
class ResumableDownloader : DownloadTransport {

    /** Convenience for callers that have neither a refresh nor progress. */
    suspend fun download(
        client: OkHttpClient,
        request: DownloadRequest,
    ): DownloadOutcome = download(client, request, { null }, { _, _ -> })

    /** Progress-reporting form without a refresh callback. */
    suspend fun download(
        client: OkHttpClient,
        request: DownloadRequest,
        onProgress: suspend (bytesDone: Long, bytesTotal: Long) -> Unit,
    ): DownloadOutcome = download(client, request, { null }, onProgress)

    /** Refresh-reporting form without progress. */
    suspend fun download(
        client: OkHttpClient,
        request: DownloadRequest,
        refresh: suspend () -> DownloadRequest?,
    ): DownloadOutcome = download(client, request, refresh, { _, _ -> })

    override suspend fun download(
        client: OkHttpClient,
        request: DownloadRequest,
        refresh: suspend () -> DownloadRequest?,
        onProgress: suspend (bytesDone: Long, bytesTotal: Long) -> Unit,
    ): DownloadOutcome = withContext(Dispatchers.IO) {
        fetch(client, request, refresh, onProgress)
    }

    private suspend fun fetch(
        client: OkHttpClient,
        request: DownloadRequest,
        refresh: suspend () -> DownloadRequest?,
        onProgress: suspend (Long, Long) -> Unit,
    ): DownloadOutcome {
        var current = request
        var restarts = 0
        var refreshes = 0

        while (true) {
            currentCoroutineContext().ensureActive()
            when (val attempt = attempt(client, current, onProgress)) {
                is Attempt.Done -> return attempt.outcome

                is Attempt.Retry -> {
                    restarts++
                    if (restarts > MAX_RESTARTS) {
                        return DownloadOutcome.Failure(
                            failure = DownloadFailure.INTEGRITY,
                            detail = attempt.detail,
                            bytesDone = current.partFile.lengthOrZero(),
                        )
                    }
                }

                is Attempt.Expired -> {
                    refreshes++
                    if (refreshes > MAX_REFRESHES) {
                        return DownloadOutcome.Failure(
                            failure = DownloadFailure.UNAUTHORIZED,
                            detail = attempt.detail,
                            bytesDone = current.partFile.lengthOrZero(),
                        )
                    }
                    val refreshed = refresh()
                        ?: return DownloadOutcome.Failure(
                            failure = DownloadFailure.UNAUTHORIZED,
                            detail = attempt.detail,
                            bytesDone = current.partFile.lengthOrZero(),
                        )
                    // A fresh signed URL points at a fresh stream; keep the
                    // bytes only when the URL is the same one we were using.
                    if (refreshed.url != current.url) refreshed.partFile.delete()
                    current = refreshed
                }
            }
        }
    }

    private suspend fun attempt(
        client: OkHttpClient,
        request: DownloadRequest,
        onProgress: suspend (Long, Long) -> Unit,
    ): Attempt {
        val part = request.partFile
        part.parentFile?.mkdirs()
        var start = if (part.isFile) part.length() else 0L
        val expected = request.expectedBytes

        if (expected != null && expected > 0L) {
            if (start > expected) {
                part.delete()
                start = 0L
            }
            if (start == expected) {
                return Attempt.Done(finalize(part, start, null))
            }
        }

        // The queued row sometimes already knows the size. Skip the probe and
        // go straight to chunks; a range-less server falls back below.
        if (expected != null && expected > 0L && expected - start >= PARALLEL_THRESHOLD_BYTES) {
            when (val chunked = chunked(client, request, start, expected, null, part, onProgress)) {
                is Chunked.Done -> return chunked.attempt
                is Chunked.Ignored -> Unit
            }
        }

        return sequential(client, request, start, onProgress)
    }

    /**
     * The single-request path. It also learns the size from the response and,
     * when the remainder is big, hands the transfer to [chunked] before writing
     * anything; if chunks are refused the same open body is written instead.
     */
    private suspend fun sequential(
        client: OkHttpClient,
        request: DownloadRequest,
        start: Long,
        onProgress: suspend (Long, Long) -> Unit,
    ): Attempt {
        val part = request.partFile
        val expected = request.expectedBytes
        val builder = Request.Builder()
            .url(request.url)
            .tag(SourceTag::class.java, SourceTag(request.sourceId))
        request.headers.forEach { (name, value) -> builder.header(name, value) }
        if (start > 0L) builder.header("Range", "bytes=$start-")

        val response = try {
            client.newCall(builder.build()).execute()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: IOException) {
            return Attempt.Done(
                DownloadOutcome.Failure(
                    failure = error.toDownloadFailure(),
                    detail = error.javaClass.simpleName,
                    bytesDone = start,
                ),
            )
        }

        response.use { resp ->
            val code = resp.code
            if (code == HTTP_RANGE_NOT_SATISFIABLE) {
                val total = ContentRange.unsatisfiedTotal(resp.header("Content-Range"))
                if (total != null && start > 0L && start == total) {
                    return Attempt.Done(finalize(part, start, resp.contentType()))
                }
                part.delete()
                return Attempt.Retry("server rejected the resume range")
            }
            if (code == HTTP_UNAUTHORIZED || code == HTTP_FORBIDDEN || code == HTTP_GONE) {
                return Attempt.Expired("HTTP $code")
            }
            if (code !in 200..299) {
                return Attempt.Done(
                    DownloadOutcome.Failure(
                        failure = httpFailure(code),
                        detail = "HTTP $code",
                        bytesDone = start,
                    ),
                )
            }

            val body = resp.body
            val mime = resp.contentType()
            val append: Boolean
            var base = start
            var total: Long
            if (code == HTTP_PARTIAL) {
                val range = ContentRange.parse(resp.header("Content-Range"))
                if (range == null || range.start != start) {
                    part.delete()
                    return Attempt.Retry("server returned an unexpected range")
                }
                total = range.total ?: run {
                    val length = body.contentLength()
                    if (length >= 0L) start + length else -1L
                }
                append = true
            } else {
                // 200 after a ranged request: the server ignored Range.
                if (start > 0L) {
                    part.delete()
                    base = 0L
                }
                val length = body.contentLength()
                total = if (length >= 0L) length else expected ?: -1L
                append = false
            }

            if (total > 0L && total - base >= PARALLEL_THRESHOLD_BYTES) {
                when (val chunked = chunked(client, request, base, total, mime, part, onProgress)) {
                    is Chunked.Done -> return chunked.attempt
                    is Chunked.Ignored -> Unit // keep reading this body sequentially
                }
            }

            val written = try {
                writeBody(body, part, append, base, total, onProgress)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: IOException) {
                return Attempt.Done(
                    DownloadOutcome.Failure(
                        failure = error.toDownloadFailure(),
                        detail = error.javaClass.simpleName,
                        bytesDone = part.lengthOrZero(),
                    ),
                )
            }

            val received = base + written
            if (total > 0L && received != total) {
                // Keep the part: the next run resumes from here.
                return Attempt.Done(
                    DownloadOutcome.Failure(
                        failure = DownloadFailure.NETWORK,
                        detail = "stream ended at $received of $total bytes",
                        bytesDone = received,
                    ),
                )
            }
            if (received <= 0L) {
                part.delete()
                return Attempt.Done(
                    DownloadOutcome.Failure(
                        failure = DownloadFailure.INTEGRITY,
                        detail = "server sent an empty body",
                        bytesDone = 0L,
                    ),
                )
            }
            return Attempt.Done(finalize(part, received, mime))
        }
    }

    private sealed interface Chunked {
        data class Done(val attempt: Attempt) : Chunked

        /** The server answered a range request with the whole file. */
        data object Ignored : Chunked
    }

    private data class ChunkRange(val start: Long, val end: Long) {
        val length: Long get() = end - start + 1L
    }

    /**
     * Fetch [total] - [start] bytes with up to [WORKERS] parallel range
     * requests, each into its own temp file. Files are appended to the `.part`
     * in order afterwards, so the part is a valid prefix when anything fails.
     */
    private suspend fun chunked(
        client: OkHttpClient,
        request: DownloadRequest,
        start: Long,
        total: Long,
        mime: String?,
        part: File,
        onProgress: suspend (Long, Long) -> Unit,
    ): Chunked {
        val partLength = part.lengthOrZero()
        if (partLength != start) {
            if (start == 0L) part.delete() else return Chunked.Ignored
        }
        // Size the chunks so a normal 3-5 MB track still opens all four
        // connections: a fixed 2 MiB chunk would leave a 3.6 MB file with only
        // two, and the whole point is that each connection is capped by the
        // server. Big files use up to [MAX_CHUNK_BYTES] per request.
        val chunkBytes = ((total - start + WORKERS - 1) / WORKERS)
            .coerceIn(MIN_CHUNK_BYTES, MAX_CHUNK_BYTES)
        val chunks = buildList {
            var offset = start
            while (offset < total) {
                val end = minOf(total, offset + chunkBytes) - 1L
                add(ChunkRange(offset, end))
                offset = end + 1L
            }
        }
        if (chunks.size < 2) return Chunked.Ignored

        // The range is part of the name, so a run that was killed can hand its
        // bytes to the next attempt, and chunks left over from a different
        // layout (or a different file size) are swept instead of resumed.
        val tempFiles = chunks.map { chunk -> chunkFile(part, chunk) }
        sweepChunks(part, tempFiles.mapTo(HashSet()) { it.name })
        val resumedBytes = chunks.indices.sumOf { index ->
            tempFiles[index].lengthOrZero().coerceAtMost(chunks[index].length)
        }

        val done = AtomicLong(start + resumedBytes)
        val reported = AtomicLong(start + resumedBytes)
        val lastReportAt = AtomicLong(System.currentTimeMillis())
        val reportMutex = Mutex()

        suspend fun reportIfDue(force: Boolean = false) {
            val now = System.currentTimeMillis()
            val current = done.get()
            if (!force &&
                current - reported.get() < REPORT_BYTES &&
                now - lastReportAt.get() < REPORT_INTERVAL_MS
            ) {
                return
            }
            reportMutex.withLock {
                val latest = done.get()
                val at = System.currentTimeMillis()
                if (!force &&
                    latest - reported.get() < REPORT_BYTES &&
                    at - lastReportAt.get() < REPORT_INTERVAL_MS
                ) {
                    return@withLock
                }
                reported.set(latest)
                lastReportAt.set(at)
                onProgress(latest, total)
            }
        }

        try {
            coroutineScope {
                onProgress(start + resumedBytes, total)
                chunks.mapIndexed { index, chunk ->
                    async(Dispatchers.IO) {
                        fetchChunk(client, request, chunk, tempFiles[index]) { bytes ->
                            done.addAndGet(bytes)
                            reportIfDue()
                        }
                    }
                }.awaitAll()

                FileOutputStream(part, true).use { out ->
                    chunks.forEachIndexed { index, chunk ->
                        val temp = tempFiles[index]
                        if (temp.length() != chunk.length) {
                            throw IOException("chunk $index ended short")
                        }
                        temp.inputStream().use { input -> input.copyTo(out, BUFFER_BYTES) }
                        temp.delete()
                    }
                    out.flush()
                    out.fd.sync()
                }
                if (part.length() != total) throw IOException("merged size mismatch")
                onProgress(total, total)
            }
            return Chunked.Done(Attempt.Done(finalize(part, total, mime)))
        } catch (ignored: RangesIgnoredException) {
            // The sequential body has to start at byte zero, so the chunk files
            // of this attempt are dead weight.
            tempFiles.forEach { runCatching { it.delete() } }
            return Chunked.Ignored
        } catch (expired: ChunkExpiredException) {
            return Chunked.Done(Attempt.Expired(expired.detail))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (status: HttpStatusException) {
            return Chunked.Done(
                Attempt.Done(
                    DownloadOutcome.Failure(
                        failure = httpFailure(status.code),
                        detail = "HTTP ${status.code}",
                        bytesDone = part.lengthOrZero(),
                    ),
                ),
            )
        } catch (error: IOException) {
            return Chunked.Done(
                Attempt.Done(
                    DownloadOutcome.Failure(
                        failure = error.toDownloadFailure(),
                        detail = error.javaClass.simpleName,
                        bytesDone = part.lengthOrZero(),
                    ),
                ),
            )
        }
    }

    private fun chunkFile(part: File, chunk: ChunkRange): File =
        File(part.parentFile, "${part.name}.${chunk.start}-${chunk.end}.chunk")

    /** Drops chunks of a layout that no longer matches this file. */
    private fun sweepChunks(part: File, keep: Set<String>) {
        val prefix = part.name + "."
        part.parentFile?.listFiles()?.forEach { file ->
            val name = file.name
            if (name.startsWith(prefix) && name.endsWith(".chunk") && name !in keep) {
                runCatching { file.delete() }
            }
        }
    }

    private suspend fun fetchChunk(
        client: OkHttpClient,
        request: DownloadRequest,
        chunk: ChunkRange,
        target: File,
        advance: suspend (Long) -> Unit,
    ) = withContext(Dispatchers.IO) {
        currentCoroutineContext().ensureActive()
        // A private connection pool guarantees a separate TCP connection, so a
        // per-connection throttle cannot multiplex everything onto one socket.
        val worker = client.newBuilder().connectionPool(ConnectionPool()).build()
        try {
            var attempts = 0
            while (true) {
                currentCoroutineContext().ensureActive()
                var written = target.lengthOrZero()
                if (written > chunk.length) {
                    target.delete()
                    written = 0L
                }
                if (written == chunk.length) return@withContext
                val start = chunk.start + written
                val builder = Request.Builder()
                    .url(request.url)
                    .tag(SourceTag::class.java, SourceTag(request.sourceId))
                    .header("Range", "bytes=$start-${chunk.end}")
                request.headers.forEach { (name, value) -> builder.header(name, value) }
                try {
                    worker.newCall(builder.build()).execute().use { resp ->
                        when (resp.code) {
                            HTTP_PARTIAL -> {
                                val range = ContentRange.parse(resp.header("Content-Range"))
                                if (range == null || range.start != start) {
                                    throw RangesIgnoredException()
                                }
                                FileOutputStream(target, written > 0L).use { out ->
                                    val buffer = ByteArray(BUFFER_BYTES)
                                    var streamed = written
                                    resp.body.source().use { source ->
                                        while (streamed < chunk.length) {
                                            currentCoroutineContext().ensureActive()
                                            val want =
                                                minOf(buffer.size.toLong(), chunk.length - streamed).toInt()
                                            val read = source.read(buffer, 0, want)
                                            if (read == -1) break
                                            out.write(buffer, 0, read)
                                            streamed += read
                                            advance(read.toLong())
                                        }
                                    }
                                    out.flush()
                                    out.fd.sync()
                                }
                                if (target.lengthOrZero() != chunk.length) {
                                    throw IOException("chunk ended short")
                                }
                                return@withContext
                            }
                            HTTP_UNAUTHORIZED, HTTP_FORBIDDEN, HTTP_GONE ->
                                throw ChunkExpiredException("HTTP ${resp.code}")
                            // 200 means Range was ignored; 416 means the range
                            // is no longer valid. Either way fall back to a
                            // plain stream.
                            else -> if (resp.code == 200 || resp.code == HTTP_RANGE_NOT_SATISFIABLE) {
                                throw RangesIgnoredException()
                            } else {
                                throw HttpStatusException(resp.code)
                            }
                        }
                    }
                } catch (ignored: RangesIgnoredException) {
                    throw ignored
                } catch (expired: ChunkExpiredException) {
                    throw expired
                } catch (status: HttpStatusException) {
                    // A 5xx is worth one more try from the same offset; a 4xx
                    // is not, and was already mapped above.
                    if (status.code !in 500..599 || attempts++ >= MAX_CHUNK_ATTEMPTS) throw status
                } catch (error: IOException) {
                    // The connection stalled mid-chunk. Keep the bytes already
                    // written and ask for the rest, instead of failing a file
                    // that is 90 % on disk.
                    if (attempts++ >= MAX_CHUNK_ATTEMPTS) throw error
                }
            }
        } finally {
            runCatching { worker.connectionPool.evictAll() }
        }
    }

    private suspend fun writeBody(
        body: ResponseBody,
        part: File,
        append: Boolean,
        base: Long,
        total: Long,
        onProgress: suspend (Long, Long) -> Unit,
    ): Long {
        onProgress(base, total)
        var written = 0L
        var lastReportBytes = base
        var lastReportAt = System.currentTimeMillis()

        FileOutputStream(part, append).use { out ->
            val buffer = ByteArray(BUFFER_BYTES)
            val source = body.source()
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = source.read(buffer)
                if (read == -1) break
                out.write(buffer, 0, read)
                written += read
                val now = System.currentTimeMillis()
                if (base + written - lastReportBytes >= REPORT_BYTES ||
                    now - lastReportAt >= REPORT_INTERVAL_MS
                ) {
                    onProgress(base + written, total)
                    lastReportBytes = base + written
                    lastReportAt = now
                }
            }
            out.flush()
            out.fd.sync()
        }
        onProgress(base + written, total)
        return written
    }

    /** Renames `.part` to its final name; a rename that fails is a copy. */
    private fun finalize(part: File, size: Long, mimeType: String?): DownloadOutcome.Success {
        val target = File(part.parentFile, part.name.removeSuffix(PART_SUFFIX))
        if (target.exists()) target.delete()
        val renamed = part.renameTo(target)
        if (!renamed) {
            part.copyTo(target, overwrite = true)
            part.delete()
        }
        return DownloadOutcome.Success(
            file = target,
            bytes = if (target.length() > 0L) target.length() else size,
            mimeType = mimeType,
        )
    }

    private sealed interface Attempt {
        data class Done(val outcome: DownloadOutcome) : Attempt
        data class Retry(val detail: String?) : Attempt
        data class Expired(val detail: String?) : Attempt
    }

    private class RangesIgnoredException : IOException("range ignored")
    private class ChunkExpiredException(val detail: String) : Exception(detail)
    private class HttpStatusException(val code: Int) : IOException("HTTP $code")

    private companion object {
        const val BUFFER_BYTES = 64 * 1024
        const val REPORT_BYTES = 256L * 1024L
        const val REPORT_INTERVAL_MS = 250L
        const val MAX_RESTARTS = 2
        const val MAX_REFRESHES = 1
        const val PART_SUFFIX = ".part"
        const val HTTP_PARTIAL = 206
        const val HTTP_RANGE_NOT_SATISFIABLE = 416
        const val HTTP_UNAUTHORIZED = 401
        const val HTTP_FORBIDDEN = 403
        const val HTTP_GONE = 410
        const val WORKERS = 4
        const val MIN_CHUNK_BYTES = 1L * 1024L * 1024L
        const val MAX_CHUNK_BYTES = 10L * 1024L * 1024L
        const val MAX_CHUNK_ATTEMPTS = 2
        const val PARALLEL_THRESHOLD_BYTES = 2L * 1024L * 1024L
    }
}

/** A `Content-Range` such as `bytes 100-199/200`, or the total-only form a 416 sends. */
internal object ContentRange {

    data class Parsed(val start: Long, val end: Long, val total: Long?)

    fun parse(value: String?): Parsed? {
        val raw = value?.trim() ?: return null
        if (!raw.startsWith("bytes", ignoreCase = true)) return null
        val spec = raw.substringAfter(' ', "").trim()
        if (spec.isEmpty() || spec.startsWith("*")) return null
        val rangeText = spec.substringBefore('/')
        val startText = rangeText.substringBefore('-')
        val endText = rangeText.substringAfter('-', "")
        val start = startText.toLongOrNull() ?: return null
        val end = endText.toLongOrNull() ?: return null
        if (start < 0L || end < start) return null
        return Parsed(start = start, end = end, total = spec.substringAfter('/', "").toLongOrNull())
    }

    /** The total from a 416 response header, which carries only `bytes` and a slash-total. */
    fun unsatisfiedTotal(value: String?): Long? {
        val raw = value?.trim() ?: return null
        if (!raw.startsWith("bytes", ignoreCase = true)) return null
        val spec = raw.substringAfter(' ', "").trim()
        if (!spec.startsWith("*/")) return null
        return spec.removePrefix("*/").toLongOrNull()
    }
}

private fun File.lengthOrZero(): Long = if (isFile) length() else 0L

private fun okhttp3.Response.contentType(): String? =
    header("Content-Type")?.substringBefore(';')?.trim()?.ifEmpty { null }

private fun httpFailure(code: Int): DownloadFailure = when (code) {
    401, 407 -> DownloadFailure.UNAUTHORIZED
    403 -> DownloadFailure.FORBIDDEN
    404 -> DownloadFailure.NOT_FOUND
    408 -> DownloadFailure.TIMEOUT
    413 -> DownloadFailure.UNSUPPORTED
    429 -> DownloadFailure.SERVER
    in 500..599 -> DownloadFailure.SERVER
    else -> DownloadFailure.UNKNOWN
}

private fun IOException.toDownloadFailure(): DownloadFailure = when (this) {
    is SocketTimeoutException -> DownloadFailure.TIMEOUT
    is CleartextBlockedException -> DownloadFailure.BLOCKED
    is SSLException -> DownloadFailure.BLOCKED
    is UnknownHostException -> DownloadFailure.NETWORK
    // A full partition surfaces as an IOException mid-write on every API
    // level, with the errno text the JVM copied from the syscall.
    else -> if (isDiskFull()) DownloadFailure.STORAGE_FULL else DownloadFailure.NETWORK
}

private fun IOException.isDiskFull(): Boolean {
    val text = message.orEmpty()
    return text.contains("ENOSPC", ignoreCase = true) ||
        text.contains("No space left", ignoreCase = true) ||
        text.contains("not enough space", ignoreCase = true)
}
