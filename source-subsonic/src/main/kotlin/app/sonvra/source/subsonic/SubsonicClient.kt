package app.sonvra.source.subsonic

import app.sonvra.core.data.network.SourceTag
import app.sonvra.core.domain.SourceError
import app.sonvra.core.domain.SourceResult
import java.io.IOException
import java.io.InterruptedIOException
import java.security.SecureRandom
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Thin Subsonic 1.16.1 client. JSON only (`f=json`), token + per-request salt
 * authentication, and every error mapped to [SourceError] at this boundary so
 * nothing above ever sees an [IOException] or a raw server string.
 */
class SubsonicClient(
    baseUrl: String,
    private val username: String,
    private val password: String,
    private val client: OkHttpClient,
    private val sourceId: String,
    private val random: SecureRandom = SecureRandom(),
) {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val base: HttpUrl = baseUrl.trimEnd('/').toHttpUrl()

    internal suspend fun ping(): SourceResult<SubsonicResponse> = call("ping")

    internal suspend fun call(
        endpoint: String,
        params: Map<String, String?> = emptyMap(),
    ): SourceResult<SubsonicResponse> = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url(endpoint, params))
            .tag(SourceTag::class.java, SourceTag(sourceId))
            .header("Accept", "application/json")
            .header("User-Agent", "Sonvra/0.1 (Android)")
            .get()
            .build()

        val response = try {
            client.newCall(request).execute()
        } catch (_: InterruptedIOException) {
            return@withContext SourceResult.Failed(SourceError.Timeout())
        } catch (error: IOException) {
            return@withContext SourceResult.Failed(SourceError.Network(error.message))
        }

        response.use { res ->
            val code = res.code
            if (code == 401) return@use SourceResult.Failed(SourceError.Unauthorized())
            if (code == 403) return@use SourceResult.Failed(SourceError.Forbidden())
            if (code == 404) return@use SourceResult.Missing("endpoint")
            if (code >= 500) return@use SourceResult.Failed(SourceError.Server(code))
            if (!res.isSuccessful) return@use SourceResult.Failed(SourceError.Server(code))

            val body = runCatching { res.body.string() }.getOrNull()
                ?: return@use SourceResult.Failed(SourceError.MalformedResponse("empty body"))
            val envelope = try {
                json.decodeFromString<SubsonicEnvelope>(body)
            } catch (error: SerializationException) {
                return@use SourceResult.Failed(SourceError.MalformedResponse(error.message))
            } catch (error: IllegalArgumentException) {
                return@use SourceResult.Failed(SourceError.MalformedResponse(error.message))
            }
            val payload = envelope.response
            if (payload.ok) {
                SourceResult.Success(payload)
            } else {
                val error = payload.error
                when (error?.code) {
                    40, 41, 42, 43, 44 -> SourceResult.Failed(
                        SourceError.Unauthorized(error?.message),
                    )
                    50, 60 -> SourceResult.Failed(SourceError.Forbidden(error?.message))
                    70 -> SourceResult.Missing("item")
                    else -> SourceResult.Failed(
                        SourceError.Server(error?.code ?: 0, error?.message),
                    )
                }
            }
        }
    }

    suspend fun coverArt(id: String, sizePx: Int?): SourceResult<ByteArray> =
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url(
                    url(
                        "getCoverArt",
                        mapOf(
                            "id" to id,
                            "size" to sizePx?.toString(),
                        ),
                    ),
                )
                .tag(SourceTag::class.java, SourceTag(sourceId))
                .get()
                .build()
            val response = try {
                client.newCall(request).execute()
            } catch (_: InterruptedIOException) {
                return@withContext SourceResult.Failed(SourceError.Timeout())
            } catch (error: IOException) {
                return@withContext SourceResult.Failed(SourceError.Network(error.message))
            }
            response.use { res ->
                when {
                    res.code == 401 -> SourceResult.Failed(SourceError.Unauthorized())
                    res.code == 403 -> SourceResult.Failed(SourceError.Forbidden())
                    res.code == 404 -> SourceResult.Missing("artwork")
                    res.code >= 500 -> SourceResult.Failed(SourceError.Server(res.code))
                    !res.isSuccessful -> SourceResult.Failed(SourceError.Server(res.code))
                    else -> {
                        val bytes = runCatching { res.body.bytes() }.getOrNull()
                        if (bytes == null || bytes.isEmpty()) {
                            SourceResult.Failed(SourceError.MalformedResponse("empty artwork"))
                        } else {
                            SourceResult.Success(bytes)
                        }
                    }
                }
            }
        }

    fun streamUrl(id: String, format: String, maxBitRate: Int?): String =
        url(
            "stream",
            mapOf(
                "id" to id,
                "format" to format,
                "maxBitRate" to maxBitRate?.toString(),
            ),
        ).toString()

    private fun url(endpoint: String, params: Map<String, String?>): HttpUrl {
        val salt = SubsonicAuth.newSalt(random)
        val builder = base.newBuilder()
            .addPathSegments("rest/$endpoint.view")
            .addQueryParameter("u", username)
            .addQueryParameter("t", SubsonicAuth.token(password, salt))
            .addQueryParameter("s", salt)
            .addQueryParameter("v", SubsonicAuth.API_VERSION)
            .addQueryParameter("c", SubsonicAuth.CLIENT_NAME)
            .addQueryParameter("f", "json")
        params.forEach { (name, value) ->
            if (!value.isNullOrBlank()) builder.addQueryParameter(name, value)
        }
        return builder.build()
    }
}
