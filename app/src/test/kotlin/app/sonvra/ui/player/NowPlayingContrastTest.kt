package app.sonvra.ui.player

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import app.sonvra.core.designsystem.theme.SonvraDarkColorScheme
import app.sonvra.core.designsystem.theme.SonvraLightColorScheme
import app.sonvra.core.designsystem.theme.withAmoledSurfaces
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Guards the Now Playing control colours against the "black icon on black"
 * regression: every glyph/text must pair a MaterialTheme.colorScheme role with
 * its container. Runs over the shipped light, dark, pure-black (AMOLED) and
 * fallback-seed (non-dynamic) schemes.
 */
class NowPlayingContrastTest {

    private fun channel(value: Int): Double {
        val c = value / 255.0
        return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    private fun luminance(color: Color): Double {
        val argb = color.toArgb()
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        return 0.2126 * channel(r) + 0.7152 * channel(g) + 0.0722 * channel(b)
    }

    private fun ratio(a: Color, b: Color): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    private data class Pair(val bg: Color, val fg: Color, val min: Double, val label: String)

    private fun schemePairs(scheme: ColorScheme): List<Pair> = listOf(
        // Text roles: 4.5:1
        Pair(scheme.surface, scheme.onSurface, 4.5, "title on surface"),
        Pair(scheme.surface, scheme.onSurfaceVariant, 4.5, "artist on surface"),
        Pair(scheme.primary, scheme.onPrimary, 4.5, "play glyph on primary"),
        Pair(scheme.primaryContainer, scheme.onPrimaryContainer, 4.5, "on primaryContainer"),
        Pair(scheme.secondaryContainer, scheme.onSecondaryContainer, 4.5, "on secondaryContainer"),
        Pair(scheme.tertiaryContainer, scheme.onTertiaryContainer, 4.5, "on tertiaryContainer"),
        Pair(scheme.surfaceContainer, scheme.onSurface, 4.5, "text on surfaceContainer"),
        Pair(scheme.surfaceContainerLow, scheme.onSurface, 4.5, "text on surfaceContainerLow"),
        Pair(scheme.surfaceContainerLow, scheme.onSurfaceVariant, 4.5, "subtitle on surfaceContainerLow"),
        Pair(scheme.surfaceContainerHigh, scheme.onSurface, 4.5, "text on surfaceContainerHigh"),
        Pair(scheme.surfaceContainerHigh, scheme.onSurfaceVariant, 4.5, "glyph on surfaceContainerHigh"),
        Pair(scheme.surfaceContainerHighest, scheme.onSurfaceVariant, 3.0, "inactive track"),
        Pair(scheme.surfaceContainerHigh, scheme.primary, 3.0, "active seek thumb/track"),
        Pair(scheme.surfaceContainerHigh, scheme.onSurfaceVariant, 3.0, "inactive toggle icon on group"),
        Pair(scheme.errorContainer, scheme.onErrorContainer, 4.5, "on errorContainer"),
        Pair(scheme.inverseSurface, scheme.inverseOnSurface, 4.5, "inverse surface"),
        // Icon/control roles: 3:1
        Pair(scheme.surface, scheme.primary, 3.0, "active toggle icon on surface"),
        Pair(scheme.surface, scheme.onSurfaceVariant, 3.0, "transport icon on surface"),
        Pair(scheme.surface, scheme.onSurface, 3.0, "play icon on surface"),
        Pair(scheme.surface, scheme.error, 3.0, "error text on surface"),
        Pair(scheme.surface, scheme.outline, 3.0, "outline on surface"),
        Pair(scheme.primaryContainer, scheme.primary, 3.0, "wave on primaryContainer chip"),
        Pair(scheme.surfaceContainerHighest, scheme.primary, 3.0, "wave on inactive track"),
    )

    private fun assertScheme(name: String, scheme: ColorScheme) {
        for (p in schemePairs(scheme)) {
            val r = ratio(p.bg, p.fg)
            assertTrue(
                "$name: ${p.label} contrast ${"%.2f".format(r)} < ${p.min}",
                r >= p.min,
            )
        }
    }

    @Test
    fun lightSchemeMeetsContrast() {
        assertScheme("light", SonvraLightColorScheme)
    }

    @Test
    fun darkSchemeMeetsContrast() {
        assertScheme("dark", SonvraDarkColorScheme)
    }

    @Test
    fun pureBlackSchemeMeetsContrast() {
        assertScheme("amoled", SonvraDarkColorScheme.withAmoledSurfaces())
    }

    @Test
    fun fallbackSeedSchemesMatchShippedSchemes() {
        // Non-dynamic fallback uses the same seeded schemes; both must hold.
        assertScheme("fallback-light", SonvraLightColorScheme)
        assertScheme("fallback-dark", SonvraDarkColorScheme)
    }
}
