package app.sonvra.innertube

import app.sonvra.core.domain.HomeDiscoveryProvider
import app.sonvra.core.domain.LyricsProvider
import app.sonvra.core.domain.PlaylistImporter
import app.sonvra.core.domain.QueueRadioProvider
import app.sonvra.core.domain.YouTubeWebSessionController
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class InnerTubeModule {

    @Binds
    @Singleton
    abstract fun bindHomeDiscoveryProvider(
        provider: InnerTubeHomeDiscoveryProvider,
    ): HomeDiscoveryProvider

    @Binds
    @Singleton
    abstract fun bindWebSessionController(
        manager: YouTubeWebSessionManager,
    ): YouTubeWebSessionController

    @Binds
    @IntoSet
    @Singleton
    abstract fun bindInnerTubePlaylistImporter(
        importer: InnerTubePlaylistImporter,
    ): PlaylistImporter

    @Binds
    @Singleton
    abstract fun bindQueueRadioProvider(
        provider: InnerTubeQueueRadioProvider,
    ): QueueRadioProvider

    @Binds
    @IntoSet
    @Singleton
    abstract fun bindInnerTubeLyricsProvider(
        provider: InnerTubeLyricsProvider,
    ): LyricsProvider
}
