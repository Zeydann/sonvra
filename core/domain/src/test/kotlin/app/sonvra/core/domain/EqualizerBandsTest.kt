package app.sonvra.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EqualizerBandsTest {

    @Test
    fun anchorFrequenciesLandExactlyOnTheirGains() {
        val gains = listOf(-6f, 0f, 3f, 6f, 9f)
        EqualizerBands.AnchorFrequenciesHz.forEachIndexed { index, frequency ->
            assertEquals(gains[index], EqualizerBands.gainAt(frequency, gains), 0.001f)
        }
    }

    @Test
    fun frequenciesOutsideTheAnchorsClampToTheEdgeGains() {
        val gains = listOf(6f, 0f, 0f, 0f, -4f)
        assertEquals(6f, EqualizerBands.gainAt(20, gains), 0.001f)
        assertEquals(-4f, EqualizerBands.gainAt(20_000, gains), 0.001f)
    }

    @Test
    fun interpolationIsMonotonicBetweenTwoAnchors() {
        val gains = listOf(-6f, 6f, 6f, 6f, 6f)
        val low = EqualizerBands.gainAt(60, gains)
        val middle = EqualizerBands.gainAt(120, gains)
        val high = EqualizerBands.gainAt(230, gains)
        assertTrue(middle > low)
        assertTrue(high > middle)
    }

    @Test
    fun gainsAreClampedToTheAllowedRange() {
        val extreme = listOf(99f, -99f, 0f, 0f, 0f)
        assertEquals(EqualizerBands.MaxGainDb, EqualizerBands.gainAt(60, extreme), 0.001f)
        assertEquals(EqualizerBands.MinGainDb, EqualizerBands.gainAt(230, extreme), 0.001f)
    }

    @Test
    fun emptyGainsMeanFlat() {
        assertEquals(0f, EqualizerBands.gainAt(1_000, emptyList()), 0.001f)
    }

    @Test
    fun everyPresetHasOneGainPerAnchor() {
        EqualizerPreset.entries.forEach { preset ->
            assertEquals(
                preset.name,
                EqualizerBands.AnchorFrequenciesHz.size,
                preset.gainsDb.size,
            )
            assertTrue(
                preset.name,
                preset.gainsDb.all { it in EqualizerBands.MinGainDb..EqualizerBands.MaxGainDb },
            )
        }
    }

    @Test
    fun presetParserFallsBackToFlat() {
        assertEquals(EqualizerPreset.FLAT, EqualizerPreset.parse(null))
        assertEquals(EqualizerPreset.FLAT, EqualizerPreset.parse("not a preset"))
        assertEquals(EqualizerPreset.ROCK, EqualizerPreset.parse("ROCK"))
    }
}
