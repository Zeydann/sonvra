package app.sonvra.core.playback

import java.util.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShuffleCycleTest {

    @Test
    fun `order starts at the requested index`() {
        val order = ShuffleCycle.permutation(startIndex = 3, size = 6, random = Random(7))
        assertEquals(3, order.first())
    }

    @Test
    fun `order visits every position exactly once`() {
        val order = ShuffleCycle.permutation(startIndex = 4, size = 9, random = Random(11))
        assertEquals(9, order.size)
        assertEquals((0 until 9).toSet(), order.toSet())
        assertTrue(order.all { it in 0 until 9 })
    }

    @Test
    fun `same seed produces the same order`() {
        val first = ShuffleCycle.permutation(1, 8, Random(42))
        val second = ShuffleCycle.permutation(1, 8, Random(42))
        assertArrayEquals(first, second)
    }

    @Test
    fun `single item and empty queue stay valid`() {
        assertArrayEquals(intArrayOf(0), ShuffleCycle.permutation(0, 1, Random(1)))
        assertEquals(0, ShuffleCycle.permutation(0, 0, Random(1)).size)
    }

    @Test
    fun `out of range start is clamped`() {
        assertEquals(5, ShuffleCycle.permutation(99, 6, Random(3)).first())
        assertEquals(0, ShuffleCycle.permutation(-4, 6, Random(3)).first())
    }

    @Test
    fun `two item queue keeps the start first`() {
        assertArrayEquals(intArrayOf(1, 0), ShuffleCycle.permutation(1, 2, Random(5)))
    }
}
