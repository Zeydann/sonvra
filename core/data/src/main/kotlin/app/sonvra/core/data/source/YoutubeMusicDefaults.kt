package app.sonvra.core.data.source

import app.sonvra.core.data.settings.SettingsRepository
import app.sonvra.core.domain.SourceType
import javax.inject.Inject
import javax.inject.Singleton

/**
 * One-time migration from the opt-in build: enable the switch, seed the
 * source, then remember it happened. After the flag is set the user's own
 * choice (including off) is never overridden again.
 */
@Singleton
class YoutubeMusicDefaults @Inject constructor(
    private val settings: SettingsRepository,
    private val registry: SourceRegistry,
) {

    suspend fun apply() {
        val current = settings.current()
        if (!current.ytDefaultSeeded) {
            settings.setYtMusicEnabled(true)
            registry.seedYoutubeMusicIfMissing()
            val present = registry.all().any { it.type == SourceType.YOUTUBE_MUSIC }
            if (present) settings.setYtDefaultSeeded()
        }
        if (!current.jioSaavnSeeded) {
            registry.seedJioSaavnIfMissing()
            settings.setJioSaavnSeeded()
        }
    }
}
