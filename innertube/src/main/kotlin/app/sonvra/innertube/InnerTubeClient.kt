package app.sonvra.innertube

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
 */
@Singleton
class InnerTubeClient internal constructor(
    private val client: OkHttpClient,
    private val baseUrl: String,
    private val enforceProductionHost: Boolean,
    private val localeProvider: () -> Locale,
) {

    @Inject
    constructor(client: OkHttpClient) : this(
        client = client,
        baseUrl = InnerTubeConfig.BASE_URL,
        enforceProductionHost = true,
        localeProvider = Locale::getDefault,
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
        )
    }

    internal suspend fun post(
        path: String,
        payload: JsonObject,
        extraHeaders: Map<String, String>,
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
