package app.sonvra.innertube

import app.sonvra.core.domain.HomeDiscoveryProvider
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class InnerTubeModule {

    @Binds
    @Singleton
    abstract fun bindHomeDiscoveryProvider(
        provider: InnerTubeHomeDiscoveryProvider,
    ): HomeDiscoveryProvider
}
