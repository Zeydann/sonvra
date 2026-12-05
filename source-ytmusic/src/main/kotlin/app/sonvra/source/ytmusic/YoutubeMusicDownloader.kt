package app.sonvra.source.ytmusic

import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request as NewPipeRequest
import org.schabi.newpipe.extractor.downloader.Response as NewPipeResponse

/**
 * NewPipe Extractor is transport-agnostic; this is the only bridge to Sonvra's
 * OkHttp client. The client already enforces HTTPS-only for this source.
 */
internal class YoutubeMusicDownloader(
    private val client: OkHttpClient,
) : Downloader() {

    override fun execute(request: NewPipeRequest): NewPipeResponse {
        val builder = Request.Builder().url(request.url())
        request.headers().forEach { (name, values) ->
            // OkHttp owns these two; setting them manually throws.
            if (name.equals("Host", ignoreCase = true) ||
                name.equals("Content-Length", ignoreCase = true)
            ) {
                return@forEach
            }
            values.forEach { value -> builder.addHeader(name, value) }
        }

        val method = request.httpMethod()
        val payload = request.dataToSend()
        val body = if (method == "GET" || method == "HEAD") {
            null
        } else {
            val contentType = request.headers()["Content-Type"]?.firstOrNull()
                ?: "application/json; charset=utf-8"
            payload?.toRequestBody(contentType.toMediaTypeOrNull())
        }
        builder.method(method, body)

        client.newCall(builder.build()).execute().use { response ->
            val text = if (method == "HEAD") "" else response.body.string()
            return NewPipeResponse(
                response.code,
                response.message,
                response.headers.toMultimap(),
                text,
                response.request.url.toString(),
            )
        }
    }
}
