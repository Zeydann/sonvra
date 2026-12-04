package app.sonvra.debug

import app.sonvra.core.domain.MusicSource
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Singleton

/** Debug-only wiring. Remove with [DebugMusicSource] to drop the test source. */
@Module
@InstallIn(SingletonComponent::class)
object DebugSourceModule {

    @Provides
    @Singleton
    @IntoSet
    fun provideDebugMusicSource(source: DebugMusicSource): MusicSource = source
}
