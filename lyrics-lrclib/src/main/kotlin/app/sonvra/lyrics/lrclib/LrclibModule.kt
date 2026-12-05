package app.sonvra.lyrics.lrclib

import app.sonvra.core.domain.LyricsProvider
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object LrclibModule {

    @Provides
    @Singleton
    @LrclibBaseUrl
    fun baseUrl(): String = "https://lrclib.net"

    /**
     * The shared client comes from `:core:data`; this module used to build its
     * own, which would have bypassed the cleartext gate and the single
     * timeout/retry policy.
     */
    @Provides
    @IntoSet
    fun lyricsProvider(provider: LrclibLyricsProvider): LyricsProvider = provider
}
