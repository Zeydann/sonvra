package app.sonvra.core.data.network

import android.annotation.SuppressLint
import app.sonvra.core.domain.SourceConfig
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager
import okhttp3.OkHttpClient
import okhttp3.Interceptor

/** SHA-256 certificate fingerprint helpers, shared by the pin UI and client. */
object TlsPinning {

    fun fingerprint(certificate: X509Certificate): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(certificate.encoded)
        return digest.joinToString(":") { byte -> "%02X".format(byte) }
    }

    fun normalize(value: String): String =
        value.replace(":", "").replace(" ", "").lowercase()

    fun matches(pinned: String?, seen: String): Boolean =
        pinned != null && normalize(pinned) == normalize(seen)
}

/** Holds the certificate seen during a TOFU capture run. */
class PinCapture {
    @Volatile
    var fingerprint: String? = null
}

/**
 * Trust manager for an explicitly opted-in self-signed server GCM-style: the
 * first successful connection captures a fingerprint, the user confirms it,
 * and every later connection must match. With no pin and no capture this
 * fails closed rather than trusting everything.
 */
class TofuTrustManager(
    private val expectedPin: String?,
    private val onSeen: ((String) -> Unit)? = null,
) : X509TrustManager {

    override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) {
        val leaf = chain.firstOrNull() ?: throw CertificateException("No server certificate")
        val seen = TlsPinning.fingerprint(leaf)
        onSeen?.invoke(seen)
        if (expectedPin == null) {
            if (onSeen == null) throw CertificateException("No pinned certificate")
            return
        }
        if (!TlsPinning.matches(expectedPin, seen)) {
            throw CertificateException("Server certificate fingerprint changed")
        }
    }

    override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) =
        throw CertificateException("Client certificates are not supported")

    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}

/**
 * Builds every HTTP client in the app. One base client carries the cleartext
 * gate on both the application and the network interceptor chain, so a
 * redirect target is checked too. Per-source clients only add TLS pinning.
 */
@Singleton
class SourceHttp @Inject constructor(
    val policy: CleartextPolicy,
) {

    val base: OkHttpClient = build(CleartextInterceptor(policy))

    /**
     * Media3 hands the data source a URL without our tag, so playback gets the
     * host-scoped gate instead. Progressive streams stay open longer than 30 s,
     * so whole-call timeout is disabled while per-read timeouts remain.
     */
    val playback: OkHttpClient = build(CleartextHostInterceptor(policy))
        .newBuilder()
        .callTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    /**
     * Downloads read for minutes, so the base client's 30 s whole-call cap
     * would cut a large file off mid-stream. The per-read and write timeouts
     * stay, so a stalled server is still noticed instead of hanging a worker.
     */
    val download: OkHttpClient = base.newBuilder()
        .callTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    private fun build(gate: Interceptor): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .addInterceptor(gate)
        .addNetworkInterceptor(gate)
        .build()

    fun clientFor(config: SourceConfig, capture: PinCapture? = null): OkHttpClient =
        pinned(base, config, capture)

    /** [clientFor] without the whole-call cap, for the bytes themselves. */
    fun downloadFor(config: SourceConfig): OkHttpClient = pinned(download, config, capture = null)

    @SuppressLint("CustomX509TrustManager")
    private fun pinned(
        client: OkHttpClient,
        config: SourceConfig,
        capture: PinCapture?,
    ): OkHttpClient {
        if (!config.allowSelfSigned) return client

        val trustManager = TofuTrustManager(
            expectedPin = if (capture != null) null else config.certificatePin,
            onSeen = capture?.let { target -> { fingerprint -> target.fingerprint = fingerprint } },
        )
        val context = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf(trustManager), SecureRandom())
        }
        return client.newBuilder()
            .sslSocketFactory(context.socketFactory, trustManager)
            .hostnameVerifier { _, _ -> true }
            .build()
    }
}

/** Updates the cleartext allow-list from stored source rows. */
fun CleartextPolicy.sync(rows: List<SourceConfig>) {
    update(
        rows.filter { it.allowCleartext }
            .associate { row ->
                val host = runCatching { java.net.URI(row.serverUrl).host }.getOrNull()
                row.id to setOfNotNull(host?.lowercase())
            },
    )
}
