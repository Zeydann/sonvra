package app.sonvra.core.data.source

import app.sonvra.core.domain.MusicSource
import app.sonvra.core.domain.SourceConfig
import app.sonvra.core.domain.SourceType
import okhttp3.OkHttpClient

/**
 * Builds one configured source. Modules register a factory per [SourceType];
 * the registry owns construction so sources stay cheap and stateless until a
 * call is actually made.
 */
interface SourceFactory {
    val type: SourceType

    fun create(config: SourceConfig, secret: String, client: OkHttpClient): MusicSource
}
