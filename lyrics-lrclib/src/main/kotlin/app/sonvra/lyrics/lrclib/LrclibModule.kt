package app.sonvra.lyrics.lrclib

import app.sonvra.core.domain.LyricsProvider
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import java.util.concurrent.TimeUnit
import javax.inject.Singleton
import okhttp3.OkHttpClient

@Module
@InstallIn(SingletonComponent::class)
object LrclibModule {

    @Provides
    @Singleton
    @LrclibBaseUrl
    fun baseUrl(): String = "https://lrclib.net"

    @Provides
    @Singleton
    fun okHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    @Provides
    @IntoSet
    fun lyricsProvider(provider: LrclibLyricsProvider): LyricsProvider = provider
}
