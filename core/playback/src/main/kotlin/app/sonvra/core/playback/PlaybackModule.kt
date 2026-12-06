package app.sonvra.core.playback

import android.content.Context
import app.sonvra.core.domain.DownloadVerifier
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object PlaybackModule {

    @Provides
    @Singleton
    fun provideSnapshotStore(
        @ApplicationContext context: Context,
    ): PlaybackSnapshotStore = PlaybackSnapshotStore(context)

    @Provides
    @Singleton
    fun provideDownloadVerifier(
        @ApplicationContext context: Context,
    ): DownloadVerifier = Media3DownloadVerifier(context)
}
