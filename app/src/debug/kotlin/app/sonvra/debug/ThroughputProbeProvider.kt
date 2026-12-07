package app.sonvra.debug

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Debug-only link benchmark. It is intentionally not reachable from the app UI:
 *
 * ```
 * adb shell content call --uri content://app.sonvra.debug.probe --method link1
 * adb shell content call --uri content://app.sonvra.debug.probe --method link4
 * ```
 *
 * The target is a fixed Cloudflare speed-test URL, so this cannot be pointed at
 * arbitrary hosts. It measures the phone's link with the same OkHttp client
 * settings the downloader uses, which separates "our downloader is slow" from
 * "the connection is slow". [link1] and [link4] run one or four independent
 * connections so per-connection server throttling is visible.
 */
class ThroughputProbeProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle = try {
        when (method) {
            "link1" -> measure(connections = 1, totalBytes = 4L * 1024L * 1024L)
            "link4" -> measure(connections = 4, totalBytes = 4L * 1024L * 1024L)
            "ttfb" -> timeToFirstByte()
            else -> Bundle().apply { putString("error", "unknown method") }
        }
    } catch (error: Exception) {
        Bundle().apply { putString("error", "${error.javaClass.simpleName}: ${error.message}") }
    }

    private fun measure(connections: Int, totalBytes: Long): Bundle {
        val perConnection = totalBytes / connections
        val pool = Executors.newFixedThreadPool(connections)
        val started = System.nanoTime()
        val counts = try {
            pool.invokeAll(
                (0 until connections).map { index ->
                    Callable {
                        // A fresh client per worker means a fresh connection
                        // pool, so one slow connection cannot hide behind reuse.
                        client().newCall(
                            Request.Builder()
                                .url("https://speed.cloudflare.com/__down?bytes=$perConnection&i=$index")
                                .build(),
                        ).execute().use { response ->
                            check(response.isSuccessful) { "HTTP ${response.code}" }
                            val buffer = ByteArray(64 * 1024)
                            var total = 0L
                            response.body.source().use { source ->
                                while (true) {
                                    val read = source.read(buffer)
                                    if (read == -1) break
                                    total += read
                                }
                            }
                            total
                        }
                    }
                },
            ).map { it.get() }
        } finally {
            pool.shutdownNow()
        }
        val elapsedMs = (System.nanoTime() - started) / 1_000_000L
        val bytes = counts.sum()
        return Bundle().apply {
            putInt("connections", connections)
            putLong("bytes", bytes)
            putLong("elapsedMs", elapsedMs)
            putInt("kbps", (bytes / 1024.0 / (elapsedMs / 1000.0)).roundToInt())
        }
    }

    private fun timeToFirstByte(): Bundle {
        val started = System.nanoTime()
        client().newCall(
            Request.Builder()
                .url("https://speed.cloudflare.com/__down?bytes=1")
                .build(),
        ).execute().use { response ->
            val firstByteAt = System.nanoTime()
            response.body.bytes()
            return Bundle().apply {
                putInt("status", response.code)
                putLong("ttfbMs", (firstByteAt - started) / 1_000_000L)
            }
        }
    }

    private fun client(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0
}
