package app.sonvra

import app.sonvra.core.data.source.SourceFactory
import app.sonvra.core.data.source.addon.HttpAddonSourceFactory
import app.sonvra.core.data.source.addon.JioSaavnSourceFactory
import app.sonvra.source.subsonic.SubsonicSourceFactory
import app.sonvra.source.ytmusic.YoutubeMusicSourceFactory
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

@Module
@InstallIn(SingletonComponent::class)
object AppSourceModule {

    @Provides
    @IntoSet
    fun subsonicFactory(): SourceFactory = SubsonicSourceFactory()

    @Provides
    @IntoSet
    fun youtubeMusicFactory(): SourceFactory = YoutubeMusicSourceFactory()

    @Provides
    @IntoSet
    fun httpAddonFactory(): SourceFactory = HttpAddonSourceFactory()

    @Provides
    @IntoSet
    fun jioSaavnFactory(): SourceFactory = JioSaavnSourceFactory()
}
