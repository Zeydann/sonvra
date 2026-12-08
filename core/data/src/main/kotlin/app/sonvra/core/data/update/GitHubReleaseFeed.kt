package app.sonvra.core.data.update

import app.sonvra.core.domain.ReleaseFeed
import app.sonvra.core.domain.UpdateConfig
import app.sonvra.core.domain.UpdateFetchResult
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Fetches GitHub's `releases/latest` endpoint over HTTPS through the shared
 * OkHttp client, restricted to `api.github.com` with no auth token, a generic
 * `Sonvra/<version>` User-Agent, and `If-None-Match` ETag support.
 */
@Singleton
class GitHubReleaseFeed internal constructor(
    private val client: OkHttpClient,
    private val endpointUrl: String,
    private val allowedHost: String,
    private val requireHttps: Boolean,
) : ReleaseFeed {

    @Inject
    constructor(client: OkHttpClient) : this(
        client = client,
        endpointUrl = UpdateConfig.LATEST_RELEASE_URL,
        allowedHost = UpdateConfig.API_HOST,
        requireHttps = true,
    )

    override suspend fun fetchLatest(
        currentVersion: String,
        etag: String?,
    ): UpdateFetchResult = withContext(Dispatchers.IO) {
        val parsedUrl = endpointUrl.toHttpUrlOrNull() ?: return@withContext UpdateFetchResult.Failed
        if (requireHttps && !parsedUrl.isHttps) return@withContext UpdateFetchResult.Failed
        if (!parsedUrl.host.equals(allowedHost, ignoreCase = true)) {
            return@withContext UpdateFetchResult.Failed
        }

        val request = Request.Builder()
            .url(parsedUrl)
            .header("User-Agent", UpdateConfig.userAgent(currentVersion))
            .header("Accept", "application/vnd.github+json")
            .apply {
                if (!etag.isNullOrBlank()) header("If-None-Match", etag)
            }
            .get()
            .build()

        try {
            client.newCall(request).execute().use { response ->
                val responseEtag = response.header("ETag")?.takeIf { it.isNotBlank() }
                when (response.code) {
                    304 -> UpdateFetchResult.NotModified(responseEtag ?: etag)
                    200 -> {
                        val body = response.body.string()
                        val release = GitHubReleaseParser.parse(body)
                            ?: return@use UpdateFetchResult.None
                        UpdateFetchResult.Available(release, responseEtag)
                    }
                    403, 429 -> UpdateFetchResult.RateLimited
                    404 -> UpdateFetchResult.NotFound
                    else -> UpdateFetchResult.Failed
                }
            }
        } catch (_: IOException) {
            UpdateFetchResult.Offline
        }
    }
}
