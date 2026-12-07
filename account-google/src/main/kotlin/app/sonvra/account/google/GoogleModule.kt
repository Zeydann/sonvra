package app.sonvra.account.google

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import okhttp3.OkHttpClient

/**
 * Wires the OAuth client id compiled into this build into one config object.
 * Everything Google-related goes through the shared OkHttp client, so the
 * cleartext gate and timeouts are the same everywhere.
 */
@Module
@InstallIn(SingletonComponent::class)
object GoogleModule {

    @Provides
    @Singleton
    fun provideGoogleOAuthConfig(): GoogleOAuthConfig =
        GoogleOAuthConfig(BuildConfig.GOOGLE_OAUTH_CLIENT_ID)

    @Provides
    @Singleton
    fun provideGoogleTokenApi(
        client: OkHttpClient,
        config: GoogleOAuthConfig,
    ): GoogleTokenApi = GoogleTokenClient(client, config)

    @Provides
    @Singleton
    fun provideYouTubeDataClient(
        client: OkHttpClient,
        tokens: GoogleTokenStore,
    ): YouTubeDataClient = YouTubeDataClient(client, tokens)
}
