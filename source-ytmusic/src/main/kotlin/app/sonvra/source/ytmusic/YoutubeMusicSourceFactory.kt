package app.sonvra.source.ytmusic

import app.sonvra.core.data.source.SourceFactory
import app.sonvra.core.domain.MusicSource
import app.sonvra.core.domain.SourceConfig
import app.sonvra.core.domain.SourceType
import okhttp3.OkHttpClient

class YoutubeMusicSourceFactory : SourceFactory {
    override val type: SourceType = SourceType.YOUTUBE_MUSIC

    override fun create(
        config: SourceConfig,
        secret: String,
        client: OkHttpClient,
    ): MusicSource = YoutubeMusicSource(config, client)
}
