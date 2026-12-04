package app.sonvra.core.data.library

import android.content.Context
import androidx.room.Room
import app.sonvra.core.domain.LibraryRepository
import app.sonvra.core.domain.MusicSource
import app.sonvra.core.domain.PlayHistoryRepository
import app.sonvra.core.domain.PlaylistRepository
import dagger.Binds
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
            .addMigrations(SonvraMigrations.MIGRATION_1_2)
            .build()

    @Provides
    fun provideLibraryDao(database: SonvraDatabase): LibraryDao = database.libraryDao()

    @Provides
    fun providePlaylistDao(database: SonvraDatabase): PlaylistDao = database.playlistDao()

    @Provides
    fun provideTrackPlayDao(database: SonvraDatabase): TrackPlayDao = database.trackPlayDao()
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
    abstract fun bindLibraryScanner(scanner: MediaStoreScanner): LibraryScanner

    @Binds
    @IntoSet
    abstract fun bindLocalMusicSource(source: LocalMusicSource): MusicSource
}
