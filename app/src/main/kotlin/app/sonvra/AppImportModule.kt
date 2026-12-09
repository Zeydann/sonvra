package app.sonvra

import app.sonvra.account.google.YouTubePlaylistImporter
import app.sonvra.core.data.settings.SettingsRepository
import app.sonvra.core.data.source.SourceRegistry
import app.sonvra.core.domain.MusicRepository
import app.sonvra.core.domain.PlaylistImporter
import app.sonvra.core.domain.PlaylistRepository
import app.sonvra.imports.SpotifyPlaylistImporter
import app.sonvra.source.ytmusic.YouTubeLinkPlaylistImporter
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Singleton
import okhttp3.OkHttpClient

@Module
@InstallIn(SingletonComponent::class)
object AppImportModule {

    @Provides
    @IntoSet
    fun accountImporter(importer: YouTubePlaylistImporter): PlaylistImporter = importer

    /**
     * The link importer lives in a module without Hilt, so it is built here
     * from the shared client and repositories the app already injects.
     */
    @Provides
    @IntoSet
    @Singleton
    fun publicLinkImporter(
        client: OkHttpClient,
        registry: SourceRegistry,
        settings: SettingsRepository,
        repository: PlaylistRepository,
    ): PlaylistImporter = YouTubeLinkPlaylistImporter(
        client = client,
        registry = registry,
        settings = settings,
        repository = repository,
    )

    @Provides
    @IntoSet
    @Singleton
    fun spotifyLinkImporter(
        client: OkHttpClient,
        musicRepository: MusicRepository,
        repository: PlaylistRepository,
    ): PlaylistImporter = SpotifyPlaylistImporter(
        client = client,
        musicRepository = musicRepository,
        repository = repository,
    )
}
