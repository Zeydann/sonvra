package app.sonvra.core.data.source.addon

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
import java.net.SocketTimeoutException
import java.net.URLEncoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Generic HTTP Lossless Addon source speaking the open 3-endpoint protocol
 * (`/manifest.json`, `/search`, `/stream/{id}`). Never bundles a server URL;
 * users point it at any compatible addon they host or choose.
 */
class HttpAddonMusicSource(
    private val config: SourceConfig,
    private val client: OkHttpClient,
) : StreamMatchSource {

    override val id: String = config.id
    override val type: SourceType = SourceType.ADDON
    override val displayName: String = config.displayName
    override val capabilities: SourceCapabilities = SourceCapabilities(
        search = false,
        browse = false,
        stream = true,
        coverArt = false,
        lossless = true,
        download = true,
    )

    private val baseUrl: String = AddonUrl.normalizeBase(config.serverUrl)
    private val json = Json {
        isLenient = true
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
    }

    override suspend fun health(): SourceHealth = withContext(Dispatchers.IO) {
        val url = AddonUrl.manifestUrl(baseUrl)
        if (url.isBlank()) return@withContext SourceHealth.Unreachable("Missing addon URL")
        try {
            val req = Request.Builder().url(url).get().build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) {
                    return@withContext when (res.code) {
                        401, 403 -> SourceHealth.Rejected("HTTP ${res.code}")
                        else -> SourceHealth.Unreachable("HTTP ${res.code}")
                    }
                }
                val body = res.body?.string().orEmpty()
                val manifest = runCatching { json.decodeFromString<AddonManifest>(body) }.getOrNull()
                    ?: return@withContext SourceHealth.Unreachable("Invalid manifest.json")
                SourceHealth.Ok(manifest.summaryLine())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: SocketTimeoutException) {
            SourceHealth.Unreachable("Connection timed out")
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
        if (baseUrl.isBlank()) {
            return@withContext SourceResult.Failed(SourceError.InvalidUrl("Empty addon URL"))
        }
        val query = buildString {
            append(AddonTrackMatcher.normalizeTitle(track.title))
            val artist = AddonTrackMatcher.normalizeArtist(track.artist)
            if (artist.isNotBlank()) {
                append(' ')
                append(artist)
            }
        }.trim()
        if (query.isBlank()) return@withContext SourceResult.Missing(track.id)

        val qualityParam = when (level) {
            QualityLevel.LOSSLESS -> "hi_res"
            QualityLevel.HIGH -> "high"
            QualityLevel.MEDIUM -> "high"
            QualityLevel.LOW -> "low"
        }

        val candidates = fetchSearch(query, qualityParam)
            ?: return@withContext SourceResult.Failed(SourceError.Network("Addon search failed"))
        val matched = AddonTrackMatcher.bestMatch(track, candidates)
            ?: return@withContext SourceResult.Missing(track.id)

        val stream = fetchStream(matched.id, qualityParam)
            ?: (if (qualityParam == "hi_res") fetchStream(matched.id, "lossless") else null)
            ?: return@withContext SourceResult.Missing(matched.id)

        val streamUrl = stream.resolvedUrl()
        if (streamUrl.isBlank()) return@withContext SourceResult.Missing(matched.id)

        SourceResult.Success(
            StreamHandle(
                url = streamUrl,
                mimeType = stream.resolvedMimeType(),
                durationMs = matched.durationMs.takeIf { it > 0L } ?: track.durationMs.takeIf { it > 0L },
                bitrateKbps = stream.resolvedBitrateKbps(),
                sampleRateHz = stream.resolvedSampleRateHz(),
                lossless = stream.isLosslessStream(),
                transcoded = false,
                headers = stream.headers,
                sourceName = displayName,
            ),
        )
    }

    private fun fetchSearch(query: String, quality: String): List<AddonTrack>? {
        val encodedQ = URLEncoder.encode(query, "UTF-8")
        val url = "$baseUrl/search?q=$encodedQ&quality=$quality&atmos=none"
        return try {
            val req = Request.Builder().url(url).get().build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return null
                val body = res.body?.string().orEmpty()
                val root = runCatching { json.parseToJsonElement(body) }.getOrNull()
                when (root) {
                    is JsonArray -> decodeTracks(root)
                    is JsonObject -> {
                        val array = root["tracks"] ?: root["data"] ?: root["results"] ?: root["items"]
                        if (array is JsonArray) decodeTracks(array) else emptyList()
                    }
                    else -> runCatching { json.decodeFromString<AddonSearchResponse>(body).tracks }
                        .getOrDefault(emptyList())
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeTracks(items: JsonArray): List<AddonTrack> =
        items.mapNotNull { element ->
            runCatching { json.decodeFromJsonElement<AddonTrack>(element) }
                .getOrNull()
                ?.takeIf { it.id.isNotBlank() && it.title.isNotBlank() }
        }

    private fun fetchStream(trackId: String, quality: String): AddonStream? {
        val encodedId = URLEncoder.encode(trackId.trim(), "UTF-8")
        val url = "$baseUrl/stream/$encodedId?quality=$quality&atmos=none"
        return try {
            val req = Request.Builder().url(url).get().build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return null
                val body = res.body?.string().orEmpty()
                val root = runCatching { json.parseToJsonElement(body) }.getOrNull()
                val target = (root as? JsonObject)?.let { obj ->
                    obj["stream"] ?: obj["data"] ?: obj
                }
                if (target != null) {
                    runCatching { json.decodeFromJsonElement<AddonStream>(target) }.getOrNull()
                } else {
                    runCatching { json.decodeFromString<AddonStream>(body) }.getOrNull()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }
}

class HttpAddonSourceFactory : SourceFactory {
    override val type: SourceType = SourceType.ADDON

    override fun create(
        config: SourceConfig,
        secret: String,
        client: OkHttpClient,
    ): MusicSource = HttpAddonMusicSource(config, client)
}
