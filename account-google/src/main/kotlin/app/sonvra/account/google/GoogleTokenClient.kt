package app.sonvra.account.google

import java.io.IOException
import java.net.SocketTimeoutException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request

/** Result of a token endpoint call. No token is ever put in a message. */
sealed interface TokenResult {
    data class Success(
        val accessToken: String,
        val refreshToken: String?,
        val expiresAtMs: Long,
        val scope: String?,
    ) : TokenResult

    /** The grant is gone: the user must grant access again. */
    data object InvalidGrant : TokenResult

    /** The client id is wrong for this build; treated as "sign in again". */
    data object InvalidClient : TokenResult

    data class HttpError(val code: Int) : TokenResult
    data object Malformed : TokenResult
    data object Timeout : TokenResult
    data object Network : TokenResult
}

interface GoogleTokenApi {
    suspend fun exchange(code: String, codeVerifier: String): TokenResult
    suspend fun refresh(refreshToken: String): TokenResult

    /** Best-effort revocation; false means "Google could not be told". */
    suspend fun revoke(token: String): Boolean
}

/**
 * The token endpoints over the app's shared OkHttp client. Uses the standard
 * form POST and deliberately sends no client secret: an installed app cannot
 * keep one, and PKCE is the proof for this flow.
 */
class GoogleTokenClient(
    private val client: OkHttpClient,
    private val config: GoogleOAuthConfig,
    private val clock: () -> Long = System::currentTimeMillis,
) : GoogleTokenApi {

    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun exchange(code: String, codeVerifier: String): TokenResult =
        post(
            FormBody.Builder()
                .add("grant_type", "authorization_code")
                .add("code", code)
                .add("redirect_uri", config.redirectUri)
                .add("client_id", config.clientId)
                .add("code_verifier", codeVerifier)
                .build(),
            previousRefreshToken = null,
        )

    override suspend fun refresh(refreshToken: String): TokenResult =
        post(
            FormBody.Builder()
                .add("grant_type", "refresh_token")
                .add("refresh_token", refreshToken)
                .add("client_id", config.clientId)
                .build(),
            previousRefreshToken = refreshToken,
        )

    override suspend fun revoke(token: String): Boolean = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(config.revocationEndpoint)
            .post(
                FormBody.Builder()
                    .add("token", token)
                    .build(),
            )
            .build()
        runCatching {
            client.newCall(request).execute().use { response -> response.isSuccessful }
        }.getOrDefault(false)
    }

    private suspend fun post(
        body: FormBody,
        previousRefreshToken: String?,
    ): TokenResult = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(config.tokenEndpoint)
            .post(body)
            .build()
        try {
            client.newCall(request).execute().use { response ->
                val text = response.body.string()
                if (!response.isSuccessful) {
                    return@use failure(response.code, text)
                }
                parseSuccess(text, previousRefreshToken)
            }
        } catch (e: SocketTimeoutException) {
            TokenResult.Timeout
        } catch (e: IOException) {
            TokenResult.Network
        }
    }

    private fun failure(code: Int, body: String): TokenResult {
        val error = runCatching {
            json.parseToJsonElement(body).jsonObject["error"]?.jsonPrimitive?.contentOrNull
        }.getOrNull()
        return when {
            error == "invalid_grant" -> TokenResult.InvalidGrant
            error == "invalid_client" -> TokenResult.InvalidClient
            code == 401 -> TokenResult.InvalidClient
            else -> TokenResult.HttpError(code)
        }
    }

    private fun parseSuccess(body: String, previousRefreshToken: String?): TokenResult {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
            ?: return TokenResult.Malformed
        val access = root.string("access_token") ?: return TokenResult.Malformed
        val expiresIn = root.long("expires_in")
        val expiresAt = if (expiresIn != null && expiresIn > 0) {
            clock() + expiresIn * 1_000L
        } else {
            clock() + DEFAULT_LIFETIME_MS
        }
        return TokenResult.Success(
            accessToken = access,
            refreshToken = root.string("refresh_token") ?: previousRefreshToken,
            expiresAtMs = expiresAt,
            scope = root.string("scope"),
        )
    }

    private fun JsonObject.string(name: String): String? =
        this[name]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }

    private fun JsonObject.long(name: String): Long? =
        runCatching { this[name]?.jsonPrimitive?.longOrNull }.getOrNull()

    private companion object {
        const val DEFAULT_LIFETIME_MS = 3_600_000L
    }
}
