package app.sonvra.core.data.update

import app.sonvra.core.domain.DebugReleaseInjector
import app.sonvra.core.domain.ReleaseFeed
import dagger.Binds
import dagger.BindsOptionalOf
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class UpdateModule {

    @Binds
    @Singleton
    abstract fun bindReleaseFeed(impl: GitHubReleaseFeed): ReleaseFeed

    @BindsOptionalOf
    abstract fun optionalDebugReleaseInjector(): DebugReleaseInjector
}
