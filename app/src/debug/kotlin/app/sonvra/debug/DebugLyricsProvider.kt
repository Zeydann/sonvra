package app.sonvra.debug

import app.sonvra.core.domain.LyricLine
import app.sonvra.core.domain.Lyrics
import app.sonvra.core.domain.LyricsProvider
import app.sonvra.core.domain.LyricsProviderResult
import app.sonvra.core.domain.LyricsQuery
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Debug-only lyrics fixture for the three synthesized test tones. It exists so
 * the synchronized, plain, and instrumental states can be checked on a device
 * without depending on a third-party recording. Every other track falls
 * through to the real providers. Compiled into debug builds only.
 */
@Singleton
class DebugLyricsProvider @Inject constructor() : LyricsProvider {

    override val id: String = "debug-fixture"

    override suspend fun lookup(query: LyricsQuery): LyricsProviderResult {
        if (query.artist != DEBUG_ARTIST) return LyricsProviderResult.NotFound
        return when (query.title) {
            "Aurora Drift" -> LyricsProviderResult.Found(
                Lyrics(
                    lines = syncedLines,
                    plainText = syncedLines.joinToString("\n") { it.text },
                    providerId = id,
                ),
            )

            "Night Bus" -> LyricsProviderResult.Found(
                Lyrics(
                    plainText = plainText,
                    providerId = id,
                ),
            )

            "Paper Lantern" -> LyricsProviderResult.Found(
                Lyrics(instrumental = true, providerId = id),
            )

            else -> LyricsProviderResult.NotFound
        }
    }

    private companion object {
        const val DEBUG_ARTIST = "Sonvra Test Tones"

        // Twenty lines over the 24 second fixture, so the list is taller than
        // the panel and the centered auto-scroll can actually be observed.
        val syncedLines = listOf(
            LyricLine(0L, "First light on the window"),
            LyricLine(1_200L, "Every color starts to move"),
            LyricLine(2_400L, "Hold the morning steady"),
            LyricLine(3_600L, "Let it find a better groove"),
            LyricLine(4_800L, "Aurora drifting over"),
            LyricLine(6_000L, "Nothing here to prove"),
            LyricLine(7_200L, "Static on the radio"),
            LyricLine(8_400L, "Soft as morning rain"),
            LyricLine(9_600L, "Streetlights start to fade"),
            LyricLine(10_800L, "Half asleep again"),
            LyricLine(12_000L, "Count the rooftops passing"),
            LyricLine(13_200L, "One by one they turn"),
            LyricLine(14_400L, "Kettles on the stove now"),
            LyricLine(15_600L, "Let the city burn"),
            LyricLine(16_800L, "Aurora drifting over"),
            LyricLine(18_000L, "Nothing left to hide"),
            LyricLine(19_200L, "Put the keys down slowly"),
            LyricLine(20_400L, "Leave the engine running"),
            LyricLine(21_600L, "Morning finds us here"),
            LyricLine(22_800L, "Nothing here to fear"),
        )

        const val plainText =
            "A plain text fixture for the debug tone.\n\n" +
                "No timestamps, so the panel only scrolls.\n" +
                "Tap is disabled in this mode."
    }
}

@Module
@InstallIn(SingletonComponent::class)
object DebugLyricsModule {

    @Provides
    @IntoSet
    fun lyricsProvider(provider: DebugLyricsProvider): LyricsProvider = provider
}
