package app.sonvra.core.data.download

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class DownloadsModule {

    @Binds
    @Singleton
    abstract fun bindDownloadClients(clients: DefaultDownloadClients): DownloadClients

    @Binds
    @Singleton
    abstract fun bindDownloadPreferences(
        settings: app.sonvra.core.data.settings.SettingsRepository,
    ): DownloadPreferences

    @Binds
    @Singleton
    abstract fun bindDownloadRunner(engine: DownloadEngine): DownloadRunner

    @Binds
    @Singleton
    abstract fun bindDownloadTransport(downloader: ResumableDownloader): DownloadTransport
}

@Module
@InstallIn(SingletonComponent::class)
object DownloadToolsModule {

    /** Stateless: the client, the request and the callback carry the state. */
    @Provides
    fun provideResumableDownloader(): ResumableDownloader = ResumableDownloader()

    @Provides
    fun provideFreeSpace(files: DownloadFileStore): FreeSpace = FreeSpace { files.freeBytes() }
}
