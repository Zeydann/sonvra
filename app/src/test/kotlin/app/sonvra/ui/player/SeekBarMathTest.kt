package app.sonvra.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SeekBarMathTest {

    @Test
    fun fractionForPositionHandlesZeroNegativeAndUnsetDuration() {
        assertEquals(0f, SeekBarMath.fractionForPosition(10_000L, 0L), 0f)
        assertEquals(0f, SeekBarMath.fractionForPosition(10_000L, -1L), 0f)
        assertEquals(0f, SeekBarMath.fractionForPosition(10_000L, Long.MIN_VALUE + 1L), 0f)
        assertEquals(0f, SeekBarMath.fractionForPosition(-500L, 120_000L), 0f)
        assertEquals(1f, SeekBarMath.fractionForPosition(200_000L, 120_000L), 0f)
    }

    @Test
    fun positionForFractionMapsQuartilesAndClampsEdgeValues() {
        val duration = 200_000L
        assertEquals(0L, SeekBarMath.positionForFraction(0f, duration))
        assertEquals(50_000L, SeekBarMath.positionForFraction(0.25f, duration))
        assertEquals(100_000L, SeekBarMath.positionForFraction(0.50f, duration))
        assertEquals(150_000L, SeekBarMath.positionForFraction(0.75f, duration))
        assertEquals(200_000L, SeekBarMath.positionForFraction(1f, duration))

        assertEquals(0L, SeekBarMath.positionForFraction(-0.5f, duration))
        assertEquals(duration, SeekBarMath.positionForFraction(1.5f, duration))
        assertEquals(0L, SeekBarMath.positionForFraction(Float.NaN, duration))
        assertEquals(0L, SeekBarMath.positionForFraction(Float.POSITIVE_INFINITY, duration))
        assertEquals(0L, SeekBarMath.positionForFraction(0.5f, 0L))
        assertEquals(0L, SeekBarMath.positionForFraction(0.5f, Long.MIN_VALUE + 1L))
    }

    @Test
    fun positionForFractionNeverOvershootsTheDuration() {
        // Float fractions land just below 1f often enough that truncation alone
        // is not enough; the result must still stay inside the track.
        for (step in 0..1000) {
            val position = SeekBarMath.positionForFraction(step / 1000f, 258_000L)
            assertTrue("step $step -> $position", position in 0L..258_000L)
        }
    }
}
