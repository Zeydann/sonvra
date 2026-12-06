package app.sonvra.core.data.network

import java.io.IOException
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response

/**
 * Which source may talk plaintext to which host. The manifest has to allow
 * cleartext process-wide (Android's gate is app-wide and cannot be scoped to a
 * runtime host list), so this is the real policy: a request must carry a
 * [SourceTag] for a source that opted in, and the URL's host must be that
 * source's own host. Everything else — lyrics, artwork loaders, anything
 * untagged — stays HTTPS-only even when a source is allowed HTTP.
 */
class CleartextPolicy {

    @Volatile
    private var allowed: Map<String, Set<String>> = emptyMap()

    fun update(entries: Map<String, Set<String>>) {
        allowed = entries.mapValues { (_, hosts) -> hosts.map { it.lowercase() }.toSet() }
    }

    fun isAllowed(sourceId: String?, host: String): Boolean {
        if (sourceId == null) return false
        return host.lowercase() in allowed[sourceId].orEmpty()
    }

    /**
     * Used by the playback data source, which cannot carry a [SourceTag]
     * through Media3. It still only permits hosts an opted-in source owns, so
     * no cleartext leaves the app for a server the user did not configure.
     */
    fun isAllowedHost(host: String): Boolean =
        allowed.values.any { host.lowercase() in it }
}

/** Applied to every request a source makes; never present on app requests. */
data class SourceTag(val sourceId: String)

/** Raised when a request would leave the app in plaintext against a host the source did not opt in to. */
class CleartextBlockedException(host: String) : IOException("Cleartext HTTP is not permitted for $host")

/**
 * One check used by an application *and* a network interceptor. The network
 * interceptor matters: OkHttp follows redirects after application interceptors
 * have run, so only the network chain sees the redirect target.
 */
object CleartextGate {
    fun requirePermitted(url: HttpUrl, tag: SourceTag?, policy: CleartextPolicy) {
        if (url.isHttps) return
        if (policy.isAllowed(tag?.sourceId, url.host)) return
        throw CleartextBlockedException(url.host)
    }
}

class CleartextInterceptor(private val policy: CleartextPolicy) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request: Request = chain.request()
        CleartextGate.requirePermitted(
            url = request.url,
            tag = request.tag(SourceTag::class.java),
            policy = policy,
        )
        return chain.proceed(request)
    }
}

/**
 * Playback requests arrive as bare URLs from Media3, so the source id is not
 * available. They may use plain HTTP only when the host belongs to a source
 * the user explicitly opted into cleartext for.
 */
class CleartextHostInterceptor(private val policy: CleartextPolicy) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (!request.url.isHttps && !policy.isAllowedHost(request.url.host)) {
            throw CleartextBlockedException(request.url.host)
        }
        return chain.proceed(request)
    }
}
