package app.sonvra.core.data.download

import app.sonvra.core.data.network.SourceHttp
import app.sonvra.core.data.source.SourceRegistry
import javax.inject.Inject
import javax.inject.Singleton
import okhttp3.OkHttpClient

/**
 * The HTTP client a download should use for a source. Narrow on purpose: the
 * engine needs the pinned, non-call-limited client, not the whole registry, and
 * a test can answer with a plain client without building a real source.
 */
fun interface DownloadClients {

    /** Null when the source was deleted or disabled after the row was queued. */
    suspend fun clientFor(sourceId: String): OkHttpClient?
}

@Singleton
class DefaultDownloadClients @Inject constructor(
    private val registry: SourceRegistry,
    private val http: SourceHttp,
) : DownloadClients {

    override suspend fun clientFor(sourceId: String): OkHttpClient? {
        val config = registry.config(sourceId) ?: return null
        return http.downloadFor(config)
    }
}
