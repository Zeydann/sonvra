package app.sonvra.lyrics.kugou

import app.sonvra.core.domain.LrcParser
import app.sonvra.core.domain.Lyrics
import app.sonvra.core.domain.LyricsCandidate
import app.sonvra.core.domain.LyricsMatcher
import app.sonvra.core.domain.LyricsProvider
import app.sonvra.core.domain.LyricsProviderResult
import app.sonvra.core.domain.LyricsQuery
import java.io.IOException
import java.util.Base64
import javax.inject.Inject
import javax.inject.Qualifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class KugouBaseUrl

/**
 * Synced lyrics fallback using KuGou's public HTTPS lyrics search/download
 * endpoints (`https://lyrics.kugou.com`). Sends only cleaned title, artist,
 * and track duration through the shared HTTPS-only [OkHttpClient]; no account,
 * cookie, or device identifier is sent.
 */
class KugouLyricsProvider @Inject constructor(
    @param:KugouBaseUrl private val baseUrl: String,
    private val client: OkHttpClient,
) : LyricsProvider {

    override val id: String = PROVIDER_ID
    override val priority: Int = 20

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    override suspend fun lookup(query: LyricsQuery): LyricsProviderResult = withContext(Dispatchers.IO) {
        val cleanTitle = LyricsMatcher.cleanTitle(query.title)
        val cleanArtist = LyricsMatcher.cleanArtist(query.artist)
        if (cleanTitle.isBlank()) return@withContext LyricsProviderResult.NotFound

        val keyword = if (cleanArtist.isNotBlank()) "$cleanArtist - $cleanTitle" else cleanTitle
        val searchUrl = baseUrl.toHttpUrl().newBuilder()
            .addPathSegment("search")
            .addQueryParameter("ver", "1")
            .addQueryParameter("man", "yes")
            .addQueryParameter("client", "mobi")
            .addQueryParameter("keyword", keyword)
            .apply {
                if (query.durationMs > 0L) {
                    addQueryParameter("duration", query.durationMs.toString())
                }
            }
            .build()

        val searchBody = executeGet(searchUrl)
            ?: return@withContext LyricsProviderResult.NotFound
        val searchResponse = runCatching {
            json.decodeFromString<KugouSearchResponse>(searchBody)
        }.getOrNull() ?: return@withContext LyricsProviderResult.Failure("Malformed KuGou response")

        val validCandidates = searchResponse.candidates.filter {
            it.id.isNotBlank() && it.accesskey.isNotBlank()
        }
        if (validCandidates.isEmpty()) return@withContext LyricsProviderResult.NotFound

        val cleanedQuery = query.copy(title = cleanTitle, artist = cleanArtist)
        val scored = validCandidates.map { candidate ->
            val synthetic = LyricsCandidate(
                title = candidate.song.ifBlank { cleanTitle },
                artist = candidate.singer,
                durationMs = candidate.duration,
                lyrics = Lyrics(providerId = PROVIDER_ID),
            )
            candidate to LyricsMatcher.score(cleanedQuery, synthetic)
        }.filter { (_, score) -> score >= MIN_SCORE }
            .sortedByDescending { (_, score) -> score }

        val best = scored.firstOrNull()?.first ?: return@withContext LyricsProviderResult.NotFound

        val downloadUrl = baseUrl.toHttpUrl().newBuilder()
            .addPathSegment("download")
            .addQueryParameter("ver", "1")
            .addQueryParameter("client", "mobi")
            .addQueryParameter("id", best.id)
            .addQueryParameter("accesskey", best.accesskey)
            .addQueryParameter("fmt", "lrc")
            .addQueryParameter("charset", "utf8")
            .build()

        val downloadBody = executeGet(downloadUrl)
            ?: return@withContext LyricsProviderResult.NotFound
        val downloadResponse = runCatching {
            json.decodeFromString<KugouDownloadResponse>(downloadBody)
        }.getOrNull() ?: return@withContext LyricsProviderResult.Failure("Malformed KuGou download")

        val encoded = downloadResponse.content.trim()
        if (encoded.isEmpty()) return@withContext LyricsProviderResult.NotFound

        val decodedLrc = runCatching {
            String(Base64.getMimeDecoder().decode(encoded), Charsets.UTF_8)
        }.getOrNull() ?: return@withContext LyricsProviderResult.Failure("Invalid Base64 lyrics")

        val parsed = LrcParser.parse(decodedLrc)
        val lyrics = when {
            parsed.lines.isNotEmpty() -> Lyrics(
                lines = parsed.lines,
                plainText = parsed.lines.joinToString("\n") { it.text },
                providerId = PROVIDER_ID,
            )
            !parsed.plainFallback.isNullOrBlank() -> Lyrics(
                plainText = parsed.plainFallback,
                providerId = PROVIDER_ID,
            )
            else -> return@withContext LyricsProviderResult.NotFound
        }
        LyricsProviderResult.Found(lyrics)
    }

    private fun executeGet(url: okhttp3.HttpUrl): String? {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .get()
            .build()
        return try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                response.body.string().takeIf { it.isNotBlank() }
            }
        } catch (_: IOException) {
            null
        }
    }

    @Serializable
    private data class KugouSearchResponse(
        @SerialName("candidates") val candidates: List<KugouCandidate> = emptyList(),
    )

    @Serializable
    private data class KugouCandidate(
        @SerialName("id") val id: String = "",
        @SerialName("accesskey") val accesskey: String = "",
        @SerialName("song") val song: String = "",
        @SerialName("singer") val singer: String = "",
        @SerialName("duration") val duration: Long = 0L,
    )

    @Serializable
    private data class KugouDownloadResponse(
        @SerialName("content") val content: String = "",
    )

    companion object {
        const val PROVIDER_ID = "kugou"
        const val DEFAULT_BASE_URL = "https://lyrics.kugou.com"
        private const val USER_AGENT = "Sonvra v0.1.0"
        private const val MIN_SCORE = 0.55
    }
}
