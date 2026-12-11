package app.sonvra.core.data.source.addon

import android.util.Base64
import app.sonvra.core.data.source.SourceFactory
import app.sonvra.core.domain.BrowseNode
import app.sonvra.core.domain.BrowsePage
import app.sonvra.core.domain.MusicSource
import app.sonvra.core.domain.QualityLevel
import app.sonvra.core.domain.SearchPage
import app.sonvra.core.domain.SourceCapabilities
import app.sonvra.core.domain.SourceConfig
import app.sonvra.core.domain.SourceError
import app.sonvra.core.domain.SourceHealth
import app.sonvra.core.domain.SourceResult
import app.sonvra.core.domain.SourceType
import app.sonvra.core.domain.StreamHandle
import app.sonvra.core.domain.StreamMatchSource
import app.sonvra.core.domain.Track
import java.io.IOException
import java.net.URLEncoder
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Optional JioSaavn 320 kbps AAC fallback source (lossy, disabled by default).
 * Never labelled lossless.
 */
class JioSaavnMusicSource(
    private val config: SourceConfig,
    private val client: OkHttpClient,
) : StreamMatchSource {

    override val id: String = config.id
    override val type: SourceType = SourceType.JIOSAAVN
    override val displayName: String = config.displayName
    override val capabilities: SourceCapabilities = SourceCapabilities(
        search = false,
        browse = false,
        stream = true,
        coverArt = false,
        lossless = false,
        download = true,
        maxBitrateKbps = 320,
    )

    private val json = Json {
        isLenient = true
        ignoreUnknownKeys = true
    }

    override suspend fun health(): SourceHealth = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url("$API_BASE?__call=search.getResults&_format=json&_marker=0&api_version=4&ctx=web6dot0&n=1&q=test")
                .get()
                .build()
            client.newCall(req).execute().use { res ->
                if (res.isSuccessful) {
                    SourceHealth.Ok("JioSaavn · 320 kbps AAC")
                } else {
                    SourceHealth.Unreachable("HTTP ${res.code}")
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            SourceHealth.Unreachable(e.message ?: "Network error")
        }
    }

    override suspend fun stream(track: Track, level: QualityLevel): SourceResult<StreamHandle> =
        resolveMatch(track, level)

    override suspend fun search(query: String, limit: Int, cursor: String?): SourceResult<SearchPage> =
        SourceResult.Failed(SourceError.Unsupported("Search"))

    override suspend fun browse(node: BrowseNode): SourceResult<BrowsePage> =
        SourceResult.Failed(SourceError.Unsupported("Browse"))

    override suspend fun coverArt(coverArtId: String, sizePx: Int?): SourceResult<ByteArray> =
        SourceResult.Failed(SourceError.Unsupported("Cover art"))

    override suspend fun star(trackId: String, starred: Boolean): SourceResult<Unit> =
        SourceResult.Failed(SourceError.Unsupported("Starring"))

    override suspend fun resolveMatch(
        track: Track,
        level: QualityLevel,
    ): SourceResult<StreamHandle> = withContext(Dispatchers.IO) {
        val query = buildString {
            append(AddonTrackMatcher.normalizeTitle(track.title))
            val artist = AddonTrackMatcher.normalizeArtist(track.artist)
            if (artist.isNotBlank()) {
                append(' ')
                append(artist)
            }
        }.trim()
        if (query.isBlank()) return@withContext SourceResult.Missing(track.id)

        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "$API_BASE?__call=search.getResults&_format=json&_marker=0&api_version=4&ctx=web6dot0&n=10&q=$encoded"
        val items = try {
            val req = Request.Builder().url(url).get().build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@withContext SourceResult.Missing(track.id)
                val body = res.body?.string().orEmpty()
                val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
                root?.get("results") as? JsonArray ?: return@withContext SourceResult.Missing(track.id)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return@withContext SourceResult.Missing(track.id)
        }

        val candidates = mutableListOf<Pair<AddonTrack, String>>()
        for (el in items) {
            val obj = el as? JsonObject ?: continue
            val more = obj["more_info"] as? JsonObject ?: continue
            val encrypted = more["encrypted_media_url"]?.jsonPrimitive?.contentOrNull ?: continue
            val id = obj["id"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val title = decodeHtmlEntities(obj["title"]?.jsonPrimitive?.contentOrNull.orEmpty())
            val primaryArtists = (more["artistMap"] as? JsonObject)
                ?.get("primary_artists") as? JsonArray
            val artist = primaryArtists
                ?.mapNotNull { (it as? JsonObject)?.get("name")?.jsonPrimitive?.contentOrNull }
                ?.filter { it.isNotBlank() }
                ?.joinToString(", ")
                ?.takeIf { it.isNotBlank() }
                ?.let(::decodeHtmlEntities)
                ?: decodeHtmlEntities(obj["subtitle"]?.jsonPrimitive?.contentOrNull.orEmpty())
            val durationSec = more["duration"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull() ?: 0.0
            val has320 = more["320kbps"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true)
            val decrypted = decryptMediaUrl(encrypted, prefer320 = has320 && level != QualityLevel.LOW)
                ?: continue
            candidates += AddonTrack(
                id = id,
                title = title,
                artist = artist,
                duration = durationSec,
                format = "aac",
            ) to decrypted
        }

        val matched = AddonTrackMatcher.bestMatch(track, candidates.map { it.first })
            ?: return@withContext SourceResult.Missing(track.id)
        val mediaUrl = candidates.firstOrNull { it.first.id == matched.id }?.second
            ?: return@withContext SourceResult.Missing(track.id)

        val bitrate = if (mediaUrl.contains("_320.")) 320 else 160
        SourceResult.Success(
            StreamHandle(
                url = mediaUrl,
                mimeType = "audio/mp4",
                durationMs = matched.durationMs.takeIf { it > 0L } ?: track.durationMs.takeIf { it > 0L },
                bitrateKbps = bitrate,
                sampleRateHz = 44_100,
                lossless = false,
                transcoded = false,
                sourceName = displayName,
            ),
        )
    }

    private fun decryptMediaUrl(encrypted: String, prefer320: Boolean): String? = runCatching {
        val decoded = Base64.decode(encrypted, Base64.DEFAULT)
        val cipher = Cipher.getInstance("DES/ECB/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(DES_KEY.toByteArray(Charsets.UTF_8), "DES"))
        val plain = String(cipher.doFinal(decoded), Charsets.UTF_8).trim()
        val https = plain.replaceFirst("http://", "https://")
        if (prefer320) https.replace("_96.mp4", "_320.mp4") else https.replace("_96.mp4", "_160.mp4")
    }.getOrNull()?.takeIf { it.startsWith("https://") }

    private fun decodeHtmlEntities(raw: String): String = raw
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#039;", "'")
        .replace("&apos;", "'")

    private companion object {
        const val API_BASE = "https://www.jiosaavn.com/api.php"
        const val DES_KEY = "38346591"
    }
}

class JioSaavnSourceFactory : SourceFactory {
    override val type: SourceType = SourceType.JIOSAAVN

    override fun create(
        config: SourceConfig,
        secret: String,
        client: OkHttpClient,
    ): MusicSource = JioSaavnMusicSource(config, client)
}
