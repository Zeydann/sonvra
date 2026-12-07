package app.sonvra.account.google

import app.sonvra.core.domain.YouTubeChannel
import java.io.IOException
import java.net.SocketTimeoutException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/** One page from the YouTube Data API. */
sealed interface ApiResult<out T> {
    data class Success<T>(val value: T) : ApiResult<T>
    data object Unauthorized : ApiResult<Nothing>
    data object NotConfigured : ApiResult<Nothing>
    data object QuotaExceeded : ApiResult<Nothing>
    data object Missing : ApiResult<Nothing>
    data class Http(val code: Int) : ApiResult<Nothing>
    data object Timeout : ApiResult<Nothing>
    data object Network : ApiResult<Nothing>
    data object Malformed : ApiResult<Nothing>
}

data class PlaylistPage(
    val playlists: List<app.sonvra.core.domain.RemotePlaylistSummary>,
    val nextPageToken: String? = null,
    val totalResults: Int? = null,
)

data class RemotePlaylistEntry(
    val videoId: String,
    val position: Int,
    val title: String,
    val artist: String,
    val thumbnailUrl: String? = null,
)

data class VideoItemPage(
    val items: List<RemotePlaylistEntry>,
    val nextPageToken: String? = null,
)

data class VideoMeta(
    val id: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val categoryId: String? = null,
    val uploadStatus: String? = null,
    val privacyStatus: String? = null,
    val thumbnailUrl: String? = null,
)

/**
 * Reads the YouTube Data API with the shared OkHttp client and the app's
 * access token. A 401 refreshes once and retries; every other failure is
 * reported, never retried, so a quota wall stops at one call.
 */
class YouTubeDataClient(
    private val client: OkHttpClient,
    private val tokens: AccessTokenProvider,
    private val baseUrl: String = DEFAULT_BASE_URL,
) {

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun channel(): ApiResult<YouTubeChannel> {
        val result = get(
            "channels",
            listOf(
                "part" to "snippet",
                "mine" to "true",
                "fields" to "items(id,snippet(title,thumbnails))",
            ),
        )
        return when (result) {
            is ApiResult.Success -> parseChannel(result.value)
            else -> result.cast<YouTubeChannel>()
        }
    }

    suspend fun myPlaylists(pageToken: String? = null): ApiResult<PlaylistPage> {
        val params = mutableListOf(
            "part" to "snippet,contentDetails",
            "mine" to "true",
            "maxResults" to "50",
            "fields" to
                "nextPageToken,pageInfo/totalResults," +
                "items(id,snippet(title,thumbnails),contentDetails/itemCount)",
        )
        pageToken?.let { params += "pageToken" to it }
        return when (val result = get("playlists", params)) {
            is ApiResult.Success -> ApiResult.Success(parsePlaylists(result.value))
            else -> result.cast<PlaylistPage>()
        }
    }

    suspend fun playlistInfo(playlistId: String): ApiResult<app.sonvra.core.domain.RemotePlaylistSummary> {
        val result = get(
            "playlists",
            listOf(
                "part" to "snippet,contentDetails",
                "id" to playlistId,
                "fields" to "items(id,snippet(title,description,thumbnails),contentDetails/itemCount)",
            ),
        )
        return when (result) {
            is ApiResult.Success -> {
                val item = result.value.array("items").firstOrNull()
                if (item == null) ApiResult.Missing else ApiResult.Success(parsePlaylist(item))
            }
            else -> result.cast<app.sonvra.core.domain.RemotePlaylistSummary>()
        }
    }

    suspend fun playlistItems(
        playlistId: String,
        pageToken: String? = null,
    ): ApiResult<VideoItemPage> {
        val params = mutableListOf(
            "part" to "snippet,contentDetails",
            "playlistId" to playlistId,
            "maxResults" to "50",
            "fields" to
                "nextPageToken," +
                "items(snippet(title,position,thumbnails,resourceId/videoId,videoOwnerChannelTitle)," +
                "contentDetails(videoId))",
        )
        pageToken?.let { params += "pageToken" to it }
        return when (val result = get("playlistItems", params)) {
            is ApiResult.Success -> ApiResult.Success(parseItems(result.value))
            else -> result.cast<VideoItemPage>()
        }
    }

    /** Up to 50 ids per call, as the API allows. */
    suspend fun videos(ids: List<String>): ApiResult<Map<String, VideoMeta>> {
        if (ids.isEmpty()) return ApiResult.Success(emptyMap())
        val result = get(
            "videos",
            listOf(
                "part" to "snippet,contentDetails,status",
                "id" to ids.joinToString(","),
                "maxResults" to "50",
                "fields" to
                    "items(id,snippet(title,channelTitle,categoryId,thumbnails)," +
                    "contentDetails(duration),status(uploadStatus,privacyStatus))",
            ),
        )
        return when (result) {
            is ApiResult.Success -> ApiResult.Success(
                result.value.array("items")
                    .mapNotNull(::parseVideo)
                    .associateBy { it.id },
            )
            else -> result.cast<Map<String, VideoMeta>>()
        }
    }

    private suspend fun get(
        path: String,
        params: List<Pair<String, String>>,
    ): ApiResult<JsonObject> {
        var forceRefresh = false
        repeat(MAX_ATTEMPTS) { attempt ->
            val token = when (val result = tokens.accessToken(forceRefresh)) {
                is AccessTokenResult.Token -> result.value
                AccessTokenResult.Reauth -> return ApiResult.Unauthorized
                AccessTokenResult.NotConfigured -> return ApiResult.NotConfigured
                AccessTokenResult.Offline -> return ApiResult.Network
            }
            val url = buildUrl(path, params)
            val request = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .build()
            val response = try {
                withContext(Dispatchers.IO) { client.newCall(request).execute() }
            } catch (e: SocketTimeoutException) {
                return ApiResult.Timeout
            } catch (e: IOException) {
                return ApiResult.Network
            }
            response.use {
                val body = it.body.string()
                if (it.isSuccessful) {
                    return runCatching {
                        ApiResult.Success(json.parseToJsonElement(body).jsonObject)
                    }.getOrDefault(ApiResult.Malformed)
                }
                if (it.code == 401) {
                    if (!forceRefresh) {
                        forceRefresh = true
                        return@repeat
                    }
                    return ApiResult.Unauthorized
                }
                if (it.code == 403 && isQuota(body)) return ApiResult.QuotaExceeded
                if (it.code == 404) return ApiResult.Missing
                return ApiResult.Http(it.code)
            }
        }
        return ApiResult.Unauthorized
    }

    private fun buildUrl(path: String, params: List<Pair<String, String>>): HttpUrl {
        val builder = baseUrl.toHttpUrl().newBuilder().addPathSegment(path)
        params.forEach { (name, value) -> builder.addQueryParameter(name, value) }
        return builder.build()
    }

    private fun isQuota(body: String): Boolean =
        body.contains("quotaExceeded") || body.contains("rateLimitExceeded")

    private fun parseChannel(root: JsonObject): ApiResult<YouTubeChannel> {
        val item = root.array("items").firstOrNull() ?: return ApiResult.Missing
        val snippet = item.objectOrNull("snippet") ?: return ApiResult.Malformed
        return ApiResult.Success(
            YouTubeChannel(
                id = item.string("id").orEmpty(),
                title = snippet.string("title").orEmpty(),
                thumbnailUri = Thumbnails.pick(snippet.objectOrNull("thumbnails")),
            ),
        )
    }

    private fun parsePlaylists(root: JsonObject): PlaylistPage = PlaylistPage(
        playlists = root.array("items").mapNotNull { item ->
            runCatching { parsePlaylist(item) }.getOrNull()
        },
        nextPageToken = root.string("nextPageToken"),
        totalResults = root.objectOrNull("pageInfo")?.int("totalResults"),
    )

    private fun parsePlaylist(item: JsonObject): app.sonvra.core.domain.RemotePlaylistSummary {
        val snippet = item.objectOrNull("snippet")
        return app.sonvra.core.domain.RemotePlaylistSummary(
            id = item.string("id").orEmpty(),
            title = snippet?.string("title").orEmpty(),
            trackCount = item.objectOrNull("contentDetails")?.int("itemCount") ?: 0,
            artworkUri = Thumbnails.pick(snippet?.objectOrNull("thumbnails")),
        )
    }

    private fun parseItems(root: JsonObject): VideoItemPage = VideoItemPage(
        items = root.array("items").mapIndexedNotNull { index, item ->
            val snippet = item.objectOrNull("snippet") ?: return@mapIndexedNotNull null
            val videoId = snippet.objectOrNull("resourceId")?.string("videoId")
                ?: item.objectOrNull("contentDetails")?.string("videoId")
                ?: return@mapIndexedNotNull null
            RemotePlaylistEntry(
                videoId = videoId,
                position = snippet.int("position") ?: index,
                title = snippet.string("title").orEmpty(),
                artist = snippet.string("videoOwnerChannelTitle").orEmpty(),
                thumbnailUrl = Thumbnails.pick(snippet.objectOrNull("thumbnails")),
            )
        },
        nextPageToken = root.string("nextPageToken"),
    )

    private fun parseVideo(item: JsonObject): VideoMeta? {
        val id = item.string("id") ?: return null
        val snippet = item.objectOrNull("snippet")
        val status = item.objectOrNull("status")
        return VideoMeta(
            id = id,
            title = snippet?.string("title").orEmpty(),
            artist = snippet?.string("channelTitle").orEmpty(),
            durationMs = parseDurationMs(item.objectOrNull("contentDetails")?.string("duration")),
            categoryId = snippet?.string("categoryId"),
            uploadStatus = status?.string("uploadStatus"),
            privacyStatus = status?.string("privacyStatus"),
            thumbnailUrl = Thumbnails.pick(snippet?.objectOrNull("thumbnails")),
        )
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> ApiResult<*>.cast(): ApiResult<T> = when (this) {
        is ApiResult.Success -> ApiResult.Success(value as T)
        ApiResult.Unauthorized -> ApiResult.Unauthorized
        ApiResult.NotConfigured -> ApiResult.NotConfigured
        ApiResult.QuotaExceeded -> ApiResult.QuotaExceeded
        ApiResult.Missing -> ApiResult.Missing
        is ApiResult.Http -> ApiResult.Http(code)
        ApiResult.Timeout -> ApiResult.Timeout
        ApiResult.Network -> ApiResult.Network
        ApiResult.Malformed -> ApiResult.Malformed
    }

    private fun JsonObject.array(name: String): List<JsonObject> = runCatching {
        (this[name] as JsonArray).map { it.jsonObject }
    }.getOrDefault(emptyList())

    private fun JsonObject.objectOrNull(name: String): JsonObject? =
        runCatching { this[name]?.jsonObject }.getOrNull()

    private fun JsonObject.string(name: String): String? =
        runCatching { this[name]?.jsonPrimitive?.contentOrNull }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }

    private fun JsonObject.int(name: String): Int? =
        runCatching { this[name]?.jsonPrimitive?.contentOrNull?.toInt() }.getOrNull()

    private companion object {
        const val DEFAULT_BASE_URL = "https://www.googleapis.com/youtube/v3"
        const val MAX_ATTEMPTS = 2
    }
}

/** Small, pure thumbnail selector; only Google image hosts are accepted. */
internal object Thumbnails {

    private val ALLOWED_HOSTS = listOf("ytimg.com", "ggpht.com", "googleusercontent.com")

    fun pick(thumbnails: JsonObject?): String? {
        if (thumbnails == null) return null
        return listOf("maxres", "standard", "high", "medium", "default")
            .asSequence()
            .mapNotNull { key -> thumbnails[key]?.let { entry -> runCatching { entry.jsonObject }.getOrNull() } }
            .mapNotNull { entry -> runCatching { entry["url"]?.jsonPrimitive?.contentOrNull }.getOrNull() }
            .firstOrNull(::allowed)
    }

    private fun allowed(raw: String): Boolean {
        val uri = runCatching { java.net.URI(raw) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        val host = uri.host?.lowercase() ?: return false
        return ALLOWED_HOSTS.any { host == it || host.endsWith(".$it") }
    }
}

private val ISO_DURATION = Regex(
    "P(?:(\\d+)D)?T(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+(?:\\.\\d+)?)S)?",
)

/** ISO 8601 duration as used by `contentDetails.duration`, in milliseconds. */
fun parseDurationMs(raw: String?): Long {
    if (raw.isNullOrBlank()) return 0L
    val match = ISO_DURATION.matchEntire(raw) ?: return 0L
    val days = match.groupValues[1].toLongOrNull() ?: 0L
    val hours = match.groupValues[2].toLongOrNull() ?: 0L
    val minutes = match.groupValues[3].toLongOrNull() ?: 0L
    val seconds = match.groupValues[4].toDoubleOrNull() ?: 0.0
    return (((days * 24 + hours) * 60 + minutes) * 60 + seconds.toLong()) * 1_000L
}
