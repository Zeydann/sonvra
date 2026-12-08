package app.sonvra.lyrics.kugou

import app.sonvra.core.domain.LyricsProvider
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

@Module
@InstallIn(SingletonComponent::class)
abstract class KugouLyricsModule {

    @Binds
    @IntoSet
    abstract fun bindKugouLyricsProvider(provider: KugouLyricsProvider): LyricsProvider

    companion object {
        @Provides
        @KugouBaseUrl
        fun provideBaseUrl(): String = KugouLyricsProvider.DEFAULT_BASE_URL
    }
}
