package app.sonvra.core.data.source

import android.content.Context
import app.sonvra.core.data.network.CleartextPolicy
import app.sonvra.core.data.network.SourceHttp
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Named
import javax.inject.Singleton
import okhttp3.OkHttpClient

@Module
@InstallIn(SingletonComponent::class)
object SourceModule {

    @Provides
    @Singleton
    fun provideCleartextPolicy(): CleartextPolicy = CleartextPolicy()

    @Provides
    @Singleton
    fun provideSourceHttp(policy: CleartextPolicy): SourceHttp = SourceHttp(policy)

    /**
     * The one client every non-source caller uses too (lyrics, artwork). It
     * carries the same cleartext gate and is never allowed plain text.
     */
    @Provides
    @Singleton
    fun provideOkHttpClient(sourceHttp: SourceHttp): OkHttpClient = sourceHttp.base

    @Provides
    @Singleton
    @Named("playback")
    fun providePlaybackClient(sourceHttp: SourceHttp): OkHttpClient = sourceHttp.playback

    @Provides
    @Singleton
    fun provideSecretStore(
        @ApplicationContext context: Context,
    ): SecretStore = KeystoreSecretStore(File(context.noBackupFilesDir, "source-secrets"))
}
