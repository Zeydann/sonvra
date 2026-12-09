package app.sonvra.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MiniPlayerSwipeTest {

    private val width = 600f

    @Test
    fun shortSlowDragDoesNotDismiss() {
        assertFalse(MiniPlayerSwipe.shouldDismiss(60f, width, 0f))
        assertFalse(MiniPlayerSwipe.shouldDismiss(-60f, width, 200f))
    }

    @Test
    fun dragPastFractionDismissesInEitherDirection() {
        assertTrue(MiniPlayerSwipe.shouldDismiss(width * 0.35f, width, 0f))
        assertTrue(MiniPlayerSwipe.shouldDismiss(-width * 0.5f, width, 0f))
        assertTrue(MiniPlayerSwipe.shouldDismiss(400f, width, -50f))
    }

    @Test
    fun fastFlingDismissesOnlyInTheDragDirection() {
        assertTrue(MiniPlayerSwipe.shouldDismiss(80f, width, 1_400f))
        assertTrue(MiniPlayerSwipe.shouldDismiss(-80f, width, -1_400f))
        assertFalse(MiniPlayerSwipe.shouldDismiss(80f, width, -1_400f))
        assertFalse(MiniPlayerSwipe.shouldDismiss(0f, width, 9_000f))
    }

    @Test
    fun invalidInputNeverDismisses() {
        assertFalse(MiniPlayerSwipe.shouldDismiss(Float.NaN, width, 0f))
        assertFalse(MiniPlayerSwipe.shouldDismiss(Float.POSITIVE_INFINITY, width, 0f))
        assertFalse(MiniPlayerSwipe.shouldDismiss(500f, 0f, 0f))
        assertFalse(MiniPlayerSwipe.shouldDismiss(500f, -1f, 0f))
        assertFalse(MiniPlayerSwipe.shouldDismiss(80f, width, Float.NaN))
    }

    @Test
    fun exitKeepsTheSwipeDirection() {
        assertEquals(width * 1.15f, MiniPlayerSwipe.exitOffsetPx(120f, width, 0f), 0.01f)
        assertEquals(-width * 1.15f, MiniPlayerSwipe.exitOffsetPx(-120f, width, 0f), 0.01f)
        assertEquals(width * 1.15f, MiniPlayerSwipe.exitOffsetPx(0f, width, 1_500f), 0.01f)
    }
}
