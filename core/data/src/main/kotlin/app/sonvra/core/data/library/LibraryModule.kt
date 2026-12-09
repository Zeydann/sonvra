package app.sonvra.core.data.library

import android.content.Context
import androidx.room.Room
import app.sonvra.core.data.download.DownloadDao
import app.sonvra.core.data.download.DefaultDownloadRepository
import app.sonvra.core.data.library.LyricsCacheDao
import app.sonvra.core.data.home.DefaultHomeFeedRepository
import app.sonvra.core.data.home.HomeCacheDao
import app.sonvra.core.data.lyrics.DefaultLyricsRepository
import app.sonvra.core.data.source.SourceDao
import app.sonvra.core.data.source.SourceTrackDao
import app.sonvra.core.domain.DownloadRepository
import app.sonvra.core.domain.HomeDiscoveryProvider
import app.sonvra.core.domain.HomeFeedRepository
import app.sonvra.core.domain.LibraryRepository
import app.sonvra.core.domain.LyricsRepository
import app.sonvra.core.domain.MusicSource
import app.sonvra.core.domain.OfflineFiles
import app.sonvra.core.domain.PlayHistoryRepository
import app.sonvra.core.domain.PlaylistRepository
import app.sonvra.core.domain.QueueRadioProvider
import app.sonvra.core.domain.YouTubeWebSessionController
import dagger.Binds
import dagger.BindsOptionalOf
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object LibraryDatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): SonvraDatabase =
        Room.databaseBuilder(context, SonvraDatabase::class.java, "sonvra.db")
            .addMigrations(
                SonvraMigrations.MIGRATION_1_2,
                SonvraMigrations.MIGRATION_2_3,
                SonvraMigrations.MIGRATION_3_4,
                SonvraMigrations.MIGRATION_4_5,
                SonvraMigrations.MIGRATION_5_6,
                SonvraMigrations.MIGRATION_6_7,
                SonvraMigrations.MIGRATION_7_8,
                SonvraMigrations.MIGRATION_8_9,
                SonvraMigrations.MIGRATION_9_10,
            )
            .build()

    @Provides
    fun provideLibraryDao(database: SonvraDatabase): LibraryDao = database.libraryDao()

    @Provides
    fun providePlaylistDao(database: SonvraDatabase): PlaylistDao = database.playlistDao()

    @Provides
    fun provideTrackPlayDao(database: SonvraDatabase): TrackPlayDao = database.trackPlayDao()

    @Provides
    fun provideLyricsCacheDao(database: SonvraDatabase): LyricsCacheDao = database.lyricsCacheDao()

    @Provides
    fun provideSourceDao(database: SonvraDatabase): SourceDao = database.sourceDao()

    @Provides
    fun provideSourceTrackDao(database: SonvraDatabase): SourceTrackDao = database.sourceTrackDao()

    @Provides
    fun provideHomeCacheDao(database: SonvraDatabase): HomeCacheDao = database.homeCacheDao()

    @Provides
    fun provideDownloadDao(database: SonvraDatabase): DownloadDao = database.downloadDao()

    @Provides
    fun provideFavoriteTrackDao(database: SonvraDatabase): FavoriteTrackDao =
        database.favoriteTrackDao()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class LibraryModule {

    @Binds
    @Singleton
    abstract fun bindLibraryRepository(repository: DefaultLibraryRepository): LibraryRepository

    @Binds
    @Singleton
    abstract fun bindPlaylistRepository(repository: DefaultPlaylistRepository): PlaylistRepository

    @Binds
    @Singleton
    abstract fun bindPlayHistoryRepository(
        repository: DefaultPlayHistoryRepository,
    ): PlayHistoryRepository

    @Binds
    @Singleton
    abstract fun bindLyricsRepository(repository: DefaultLyricsRepository): LyricsRepository

    @Binds
    @Singleton
    abstract fun bindHomeFeedRepository(
        repository: DefaultHomeFeedRepository,
    ): HomeFeedRepository

    @Binds
    @Singleton
    abstract fun bindDownloadRepository(
        repository: DefaultDownloadRepository,
    ): DownloadRepository

    /** Playback only needs the file lookup, not the whole repository. */
    @Binds
    @Singleton
    abstract fun bindOfflineFiles(
        repository: DefaultDownloadRepository,
    ): OfflineFiles

    @Binds
    abstract fun bindLibraryScanner(scanner: MediaStoreScanner): LibraryScanner

    @Binds
    @IntoSet
    abstract fun bindLocalMusicSource(source: LocalMusicSource): MusicSource

    @BindsOptionalOf
    abstract fun bindOptionalHomeDiscoveryProvider(): HomeDiscoveryProvider

    @BindsOptionalOf
    abstract fun bindOptionalYouTubeWebSessionController(): YouTubeWebSessionController

    @BindsOptionalOf
    abstract fun bindOptionalQueueRadioProvider(): QueueRadioProvider
}
