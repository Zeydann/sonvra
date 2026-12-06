package app.sonvra.core.data.download

import app.sonvra.core.data.network.CleartextBlockedException
import app.sonvra.core.data.network.SourceTag
import app.sonvra.core.domain.DownloadFailure
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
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

        val builder = Request.Builder()
            .url(request.url)
            .tag(SourceTag::class.java, SourceTag(request.sourceId))
        request.headers.forEach { (name, value) -> builder.header(name, value) }
        if (start > 0L) builder.header("Range", "bytes=$start-")

        val call = client.newCall(builder.build())
        val response = try {
            call.execute()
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
            start = base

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
