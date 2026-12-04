package app.sonvra.core.data.music

import app.sonvra.core.domain.MusicRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class MusicModule {
    @Binds
    @Singleton
    abstract fun bindMusicRepository(repository: DefaultMusicRepository): MusicRepository
}
