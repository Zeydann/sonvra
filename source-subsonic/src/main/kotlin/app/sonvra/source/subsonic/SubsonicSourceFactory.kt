package app.sonvra.source.subsonic

import app.sonvra.core.data.source.SourceFactory
import app.sonvra.core.domain.MusicSource
import app.sonvra.core.domain.SourceConfig
import app.sonvra.core.domain.SourceType
import okhttp3.OkHttpClient

/** Entry point the app binds into the registry; no Android types needed. */
class SubsonicSourceFactory : SourceFactory {

    override val type: SourceType = SourceType.SUBSONIC

    override fun create(
        config: SourceConfig,
        secret: String,
        client: OkHttpClient,
    ): MusicSource = SubsonicMusicSource(
        config = config,
        client = SubsonicClient(
            baseUrl = config.serverUrl,
            username = config.username,
            password = secret,
            client = client,
            sourceId = config.id,
        ),
    )
}
