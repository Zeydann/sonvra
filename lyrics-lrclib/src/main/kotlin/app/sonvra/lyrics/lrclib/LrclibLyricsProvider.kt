package app.sonvra.lyrics.lrclib

import app.sonvra.core.domain.LyricsProvider
import app.sonvra.core.domain.LyricsProviderResult
import app.sonvra.core.domain.LyricsQuery
import app.sonvra.core.domain.LrcParser
import app.sonvra.core.domain.Lyrics
import app.sonvra.core.domain.LyricsMatcher
import app.sonvra.core.domain.LyricsCandidate
import android.util.Log
import java.io.IOException
import javax.inject.Inject
import javax.inject.Qualifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import kotlin.random.Random

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class LrclibBaseUrl

/**
 * LRCLIB client. Contract: https://lrclib.net/docs
 *
 * Lookup order is the documented exact endpoint first, then the search
 * endpoint with a matcher. Requests are spaced out and never fire in parallel,
 * as the API asks clients to be polite. A 429 is surfaced instead of retried
 * immediately; the next request waits out the server's Retry-After.
 */
class LrclibLyricsProvider @Inject constructor(
    @param:LrclibBaseUrl private val baseUrl: String,
    private val client: OkHttpClient,
) : LyricsProvider {

    override val id: String = PROVIDER_ID
    override val priority: Int = 10

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val pacer = RequestPacer()

    override suspend fun lookup(query: LyricsQuery): LyricsProviderResult {
        if (query.title.isBlank() || query.artist.isBlank()) return LyricsProviderResult.NotFound

        val exact = lookupExact(query)
        when (exact) {
            is LyricsProviderResult.Found, is LyricsProviderResult.RateLimited -> return exact
            else -> Unit
        }

        val rawSearch = lookupSearch(query, query)
        if (rawSearch is LyricsProviderResult.Found || rawSearch is LyricsProviderResult.RateLimited) {
            return rawSearch
        }

        val cleanedTitle = LyricsMatcher.cleanTitle(query.title)
        val cleanedArtist = LyricsMatcher.cleanArtist(query.artist)
        if (cleanedTitle != query.title.trim() || cleanedArtist != query.artist.trim()) {
            val cleaned = query.copy(title = cleanedTitle, artist = cleanedArtist)
            val cleanedExact = lookupExact(cleaned)
            if (cleanedExact is LyricsProviderResult.Found || cleanedExact is LyricsProviderResult.RateLimited) {
                return cleanedExact
            }
            return lookupSearch(cleaned, query)
        }
        return rawSearch
    }

    private suspend fun lookupExact(query: LyricsQuery): LyricsProviderResult {
        val url = baseUrl.toHttpUrl().newBuilder()
            .addPathSegment("api")
            .addPathSegment("get")
            .addQueryParameter("artist_name", query.artist.trim())
            .addQueryParameter("track_name", query.title.trim())
            .apply {
                query.album?.trim()?.takeIf { it.isNotEmpty() }?.let {
                    addQueryParameter("album_name", it)
                }
                val durationSeconds = query.durationMs / 1_000
                if (durationSeconds in MIN_DURATION_SECONDS..MAX_DURATION_SECONDS) {
                    addQueryParameter("duration", durationSeconds.toString())
                }
            }
            .build()

        return requestJson(url) { body ->
            val record = json.decodeFromString<LrclibRecord>(body)
            record.toResult()
        }
    }

    private suspend fun lookupSearch(
        searchQuery: LyricsQuery,
        scoringQuery: LyricsQuery = searchQuery,
    ): LyricsProviderResult {
        val url = baseUrl.toHttpUrl().newBuilder()
            .addPathSegment("api")
            .addPathSegment("search")
            .addQueryParameter("q", "${searchQuery.artist.trim()} ${searchQuery.title.trim()}")
            .build()

        return requestJson(url) { body ->
            val records = json.decodeFromString<List<LrclibRecord>>(body)
            val candidates = records.mapNotNull { record ->
                record.toLyricsOrNull()?.let { lyrics ->
                    LyricsCandidate(
                        title = record.trackName,
                        artist = record.artistName,
                        album = record.albumName,
                        durationMs = record.durationSeconds * 1_000,
                        lyrics = lyrics,
                    )
                }
            }
            val best = LyricsMatcher.best(scoringQuery, candidates)
                ?: LyricsMatcher.best(searchQuery, candidates)
            if (best == null) LyricsProviderResult.NotFound
            else LyricsProviderResult.Found(best.lyrics)
        }
    }

    private suspend fun requestJson(
        url: HttpUrl,
        parse: (String) -> LyricsProviderResult,
    ): LyricsProviderResult = withContext(Dispatchers.IO) {
        pacer.awaitTurn()
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .get()
            .build()

        // Debug-only trace: logcat with `log.tag.SonvraLyrics` set to DEBUG.
        // Release builds never have that tag enabled, so nothing is logged.
        if (Log.isLoggable(LOG_TAG, Log.DEBUG)) {
            Log.d(LOG_TAG, "GET ${url.encodedPath}?${url.encodedQuery.orEmpty()}")
        }

        try {
            client.newCall(request).execute().use { response ->
                when (response.code) {
                    200 -> {
                        val body = response.body.string()
                        if (body.isBlank()) return@use LyricsProviderResult.Failure("Empty response")
                        runCatching { parse(body) }
                            .getOrElse { LyricsProviderResult.Failure("Malformed response") }
                    }
                    404 -> LyricsProviderResult.NotFound
                    429 -> {
                        val waitMs = retryAfterMs(response)
                        if (waitMs > 0) pacer.blockFor(waitMs)
                        LyricsProviderResult.RateLimited(waitMs)
                    }
                    400 -> LyricsProviderResult.NotFound
                    in 500..599 -> LyricsProviderResult.Failure("Server error ${response.code}")
                    else -> LyricsProviderResult.Failure("Unexpected HTTP ${response.code}")
                }
            }
        } catch (error: IOException) {
            LyricsProviderResult.Failure(error.message ?: "Network error")
        } catch (error: kotlinx.coroutines.CancellationException) {
            throw error
        } catch (error: RuntimeException) {
            LyricsProviderResult.Failure(error.message ?: "Request failed")
        }
    }

    private fun retryAfterMs(response: Response): Long {
        val header = response.header("Retry-After") ?: return 0L
        val seconds = header.trim().toLongOrNull()
        val base = if (seconds != null) seconds * 1_000L else 0L
        if (base <= 0L) return 0L
        val jitter = Random.nextLong(0L, (base * 3 / 10).coerceAtLeast(1L))
        return base + jitter
    }

    private fun LrclibRecord.toResult(): LyricsProviderResult {
        if (instrumental) {
            return LyricsProviderResult.Found(
                Lyrics(instrumental = true, providerId = PROVIDER_ID),
            )
        }
        val lyrics = toLyricsOrNull() ?: return LyricsProviderResult.NotFound
        return LyricsProviderResult.Found(lyrics)
    }

    private fun LrclibRecord.toLyricsOrNull(): Lyrics? {
        if (instrumental) return Lyrics(instrumental = true, providerId = PROVIDER_ID)
        val parsed = LrcParser.parse(syncedLyrics)
        if (parsed.lines.isNotEmpty()) {
            return Lyrics(lines = parsed.lines, providerId = PROVIDER_ID)
        }
        val plain = plainLyrics?.takeIf { it.isNotBlank() }
            ?: parsed.plainFallback
            ?: return null
        return Lyrics(plainText = plain, providerId = PROVIDER_ID)
    }

    @Serializable
    private data class LrclibRecord(
        @SerialName("trackName") val trackName: String = "",
        @SerialName("artistName") val artistName: String = "",
        @SerialName("albumName") val albumName: String? = null,
        @SerialName("duration") val duration: Double? = null,
        @SerialName("instrumental") val instrumental: Boolean = false,
        @SerialName("plainLyrics") val plainLyrics: String? = null,
        @SerialName("syncedLyrics") val syncedLyrics: String? = null,
    ) {
        val durationSeconds: Long get() = (duration ?: 0.0).toLong()
    }

    /** Serializes requests and keeps a 200-500 ms gap between them. */
    private class RequestPacer {
        private val mutex = Mutex()
        private var lastRequestAt = 0L
        private var blockedUntil = 0L

        suspend fun awaitTurn() = mutex.withLock {
            val now = System.currentTimeMillis()
            val spacing = Random.nextLong(200L, 501L)
            val earliest = maxOf(blockedUntil, lastRequestAt + spacing)
            if (earliest > now) delay(earliest - now)
            lastRequestAt = System.currentTimeMillis()
        }

        fun blockFor(durationMs: Long) {
            blockedUntil = maxOf(blockedUntil, System.currentTimeMillis() + durationMs)
        }
    }

    companion object {
        const val PROVIDER_ID = "lrclib"
        const val USER_AGENT = "Sonvra v0.1.0 (https://github.com/placeholder/sonvra)"
        private const val LOG_TAG = "SonvraLyrics"
        private const val MIN_DURATION_SECONDS = 1L
        private const val MAX_DURATION_SECONDS = 3_600L
    }
}
