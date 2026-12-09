package app.sonvra.core.data.settings

import app.sonvra.core.domain.EqualizerSettingsSource
import dagger.Binds
import dagger.BindsOptionalOf
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class EqualizerModule {

    @Binds
    abstract fun bindEqualizerSettingsSource(repository: SettingsRepository): EqualizerSettingsSource

    @BindsOptionalOf
    abstract fun optionalEqualizerSettingsSource(): EqualizerSettingsSource
}
