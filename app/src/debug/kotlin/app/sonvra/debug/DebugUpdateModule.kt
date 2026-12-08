package app.sonvra.debug

import app.sonvra.core.domain.DebugReleaseInjector
import app.sonvra.core.domain.ReleaseInfo
import app.sonvra.core.domain.SemanticVersion
import app.sonvra.core.domain.UpdateConfig
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Debug-only fake release source for previewing the in-app update card on a
 * test device. Lives exclusively in the `debug` source set and is absent from
 * release builds.
 */
@Module
@InstallIn(SingletonComponent::class)
object DebugUpdateModule {

    @Provides
    @Singleton
    fun provideDebugReleaseInjector(): DebugReleaseInjector = object : DebugReleaseInjector {
        override fun sampleRelease(): ReleaseInfo = ReleaseInfo(
            version = SemanticVersion(9, 9, 9),
            htmlUrl = "${UpdateConfig.RELEASE_PAGE_PREFIX}tag/v9.9.9",
            notes = "Sonvra v9.9.9\nChanges\nfeat(ui): preview update notice card\nfix(player): debug test notes",
        )
    }
}
