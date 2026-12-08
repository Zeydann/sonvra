package app.sonvra.innertube

import app.sonvra.account.google.YouTubeWebAuth
import app.sonvra.core.domain.SourceError
import app.sonvra.core.domain.SourceResult
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * HTTP transport for the YouTube Music web InnerTube API.
 *
 * Uses the app's single shared [OkHttpClient] (with the cleartext default-deny
 * interceptor) and enforces [InnerTubeConfig.urlAllowed] so requests can only
 * reach `music.youtube.com` or `youtube.com` over HTTPS.
 *
 * Authenticated calls compute `SAPISIDHASH` per request using the unit-tested
 * [YouTubeWebAuth.authorizationHeader] vector and never log cookies or tokens.
 */
@Singleton
class InnerTubeClient internal constructor(
    private val client: OkHttpClient,
    private val baseUrl: String,
    private val enforceProductionHost: Boolean,
    private val localeProvider: () -> Locale,
    private val clockSeconds: () -> Long,
) {

    @Inject
    constructor(client: OkHttpClient) : this(
        client = client,
        baseUrl = InnerTubeConfig.BASE_URL,
        enforceProductionHost = true,
        localeProvider = Locale::getDefault,
        clockSeconds = { System.currentTimeMillis() / 1_000L },
    )

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Public (unauthenticated) browse call. Never attaches Cookie or
     * Authorization headers.
     */
    suspend fun browsePublic(
        browseId: String? = null,
        continuation: String? = null,
    ): SourceResult<JsonObject> {
        val body = buildJsonObject {
            put("context", InnerTubeConfig.clientContext(localeProvider()))
            if (!browseId.isNullOrBlank()) put("browseId", browseId)
            if (!continuation.isNullOrBlank()) put("continuation", continuation)
        }
        return post(
            path = "/youtubei/v1/browse?prettyPrint=false",
            payload = body,
            extraHeaders = emptyMap(),
            authenticated = false,
        )
    }

    /**
     * Authenticated read-only browse call. Computes `SAPISIDHASH` per request
     * and passes any `Set-Cookie` response headers to [onSetCookies] for
     * silent rotation merging.
     */
    suspend fun browseAuthenticated(
        cookieHeader: String,
        browseId: String? = null,
        continuation: String? = null,
        onSetCookies: (suspend (List<String>) -> Unit)? = null,
    ): SourceResult<JsonObject> {
        val headers = authHeaders(cookieHeader)
            ?: return SourceResult.Failed(SourceError.Unauthorized("Missing session cookies"))
        val body = buildJsonObject {
            put("context", InnerTubeConfig.clientContext(localeProvider()))
            if (!browseId.isNullOrBlank()) put("browseId", browseId)
            if (!continuation.isNullOrBlank()) put("continuation", continuation)
        }
        return post(
            path = "/youtubei/v1/browse?prettyPrint=false",
            payload = body,
            extraHeaders = headers,
            authenticated = true,
            onSetCookies = onSetCookies,
        )
    }

    /**
     * Cheap session check and account display-name lookup (`account_menu`).
     * Read-only: never modifies account state.
     */
    suspend fun accountMenu(
        cookieHeader: String,
        onSetCookies: (suspend (List<String>) -> Unit)? = null,
    ): SourceResult<JsonObject> {
        val headers = authHeaders(cookieHeader)
            ?: return SourceResult.Failed(SourceError.Unauthorized("Missing session cookies"))
        val body = buildJsonObject {
            put("context", InnerTubeConfig.clientContext(localeProvider()))
            put("deviceTheme", "DEVICE_THEME_SUPPORTED")
            put("userInterfaceTheme", "USER_INTERFACE_THEME_DARK")
        }
        return post(
            path = "/youtubei/v1/account/account_menu?prettyPrint=false",
            payload = body,
            extraHeaders = headers,
            authenticated = true,
            onSetCookies = onSetCookies,
        )
    }

    /**
     * Public watch-next call used for unauthenticated Up Next radio and track
     * lyrics tab discovery. Never attaches Cookie or Authorization headers.
     */
    suspend fun nextPublic(
        videoId: String,
        playlistId: String? = null,
    ): SourceResult<JsonObject> {
        val body = buildNextPayload(videoId, playlistId)
        return post(
            path = "/youtubei/v1/next?prettyPrint=false",
            payload = body,
            extraHeaders = emptyMap(),
            authenticated = false,
        )
    }

    /**
     * Authenticated read-only watch-next call. Returns YouTube Music's
     * account-personalized Up Next / radio queue (`RDAMVM<videoId>`) and
     * Lyrics browse tab id (`MPLYt_...`).
     */
    suspend fun nextAuthenticated(
        cookieHeader: String,
        videoId: String,
        playlistId: String? = null,
        onSetCookies: (suspend (List<String>) -> Unit)? = null,
    ): SourceResult<JsonObject> {
        val headers = authHeaders(cookieHeader)
            ?: return SourceResult.Failed(SourceError.Unauthorized("Missing session cookies"))
        val body = buildNextPayload(videoId, playlistId)
        return post(
            path = "/youtubei/v1/next?prettyPrint=false",
            payload = body,
            extraHeaders = headers,
            authenticated = true,
            onSetCookies = onSetCookies,
        )
    }

    private fun buildNextPayload(videoId: String, playlistId: String?): JsonObject = buildJsonObject {
        put("context", InnerTubeConfig.clientContext(localeProvider()))
        put("videoId", videoId)
        put("playlistId", playlistId?.takeIf { it.isNotBlank() } ?: "RDAMVM$videoId")
        put("isAudioOnly", true)
        put("enablePersistentPlaylistPanel", true)
    }

    private fun authHeaders(cookieHeader: String): Map<String, String>? {
        if (!YouTubeWebAuth.hasSession(cookieHeader)) return null
        val authorization = YouTubeWebAuth.authorizationHeader(
            cookieHeader = cookieHeader,
            timestampSeconds = clockSeconds(),
            origin = InnerTubeConfig.ORIGIN,
        ) ?: return null
        return mapOf(
            "Cookie" to cookieHeader,
            "Authorization" to authorization,
            "X-Origin" to InnerTubeConfig.ORIGIN,
            "X-Goog-AuthUser" to "0",
        )
    }

    internal suspend fun post(
        path: String,
        payload: JsonObject,
        extraHeaders: Map<String, String>,
        authenticated: Boolean,
        onSetCookies: (suspend (List<String>) -> Unit)? = null,
    ): SourceResult<JsonObject> = withContext(Dispatchers.IO) {
        val url = "${baseUrl.trimEnd('/')}$path"
        if (enforceProductionHost && !InnerTubeConfig.urlAllowed(url)) {
            return@withContext SourceResult.Failed(
                SourceError.InvalidInput("Disallowed InnerTube host"),
            )
        }
        val requestBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", InnerTubeConfig.USER_AGENT)
            .header("Origin", InnerTubeConfig.ORIGIN)
            .header("Referer", InnerTubeConfig.REFERER)
            .header("X-YouTube-Client-Name", InnerTubeConfig.CLIENT_NAME_ID)
            .header("X-YouTube-Client-Version", InnerTubeConfig.CLIENT_VERSION)
            .header("Accept-Language", localeProvider().toLanguageTag().ifBlank { "en-US,en;q=0.9" })
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))

        extraHeaders.forEach { (name, value) ->
            requestBuilder.header(name, value)
        }

        try {
            client.newCall(requestBuilder.build()).execute().use { response ->
                val setCookies = response.headers("Set-Cookie")
                if (setCookies.isNotEmpty() && onSetCookies != null) {
                    onSetCookies(setCookies)
                }
                val code = response.code
                if (code == 401 || code == 403) {
                    return@withContext SourceResult.Failed(
                        SourceError.Unauthorized("YouTube Music session expired"),
                    )
                }
                if (!response.isSuccessful) {
                    return@withContext SourceResult.Failed(SourceError.Server(code))
                }
                val raw = response.body.string()
                if (raw.isBlank()) {
                    return@withContext SourceResult.Failed(
                        SourceError.MalformedResponse("Empty InnerTube response"),
                    )
                }
                val parsed = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
                    ?: return@withContext SourceResult.Failed(
                        SourceError.MalformedResponse("Invalid InnerTube JSON"),
                    )
                if (authenticated && InnerTubeParsers.isLoggedOutResponse(parsed)) {
                    return@withContext SourceResult.Failed(
                        SourceError.Unauthorized("YouTube Music reported logged-out session"),
                    )
                }
                SourceResult.Success(parsed)
            }
        } catch (_: SocketTimeoutException) {
            SourceResult.Failed(SourceError.Timeout("YouTube Music timed out"))
        } catch (_: IOException) {
            SourceResult.Failed(SourceError.Network("No connection to YouTube Music"))
        }
    }

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
