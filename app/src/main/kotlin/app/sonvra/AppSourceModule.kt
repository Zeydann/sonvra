package app.sonvra

import app.sonvra.core.data.source.SourceFactory
import app.sonvra.source.subsonic.SubsonicSourceFactory
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

@Module
@InstallIn(SingletonComponent::class)
object AppSourceModule {

    @Provides
    @IntoSet
    fun subsonicFactory(): SourceFactory = SubsonicSourceFactory()
}
