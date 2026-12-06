package app.sonvra.ui.art

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ArtworkLetterboxTest {

    @Test
    fun trimsLetterboxAndPillarboxBars() {
        val width = 48
        val height = 36
        val pixels = IntArray(width * height) { 0xFF000000.toInt() }
        val brown = 0xFF33260F.toInt()
        for (y in 5 until 31) {
            for (x in 0 until width) pixels[y * width + x] = brown
            for (x in 10 until 38) {
                // A varying picture, so the centre is not mistaken for a bar.
                pixels[y * width + x] = 0xFF000000.toInt() or (x * 4 shl 16) or (y * 6 shl 8) or 0x40
            }
        }

        val bounds = ArtworkLetterbox.contentBounds(pixels, width, height)

        assertEquals(ArtworkLetterbox.Bounds(10, 5, 38, 31), bounds)
    }

    @Test
    fun leavesFullBleedArtworkUntouched() {
        val width = 48
        val height = 32
        val pixels = IntArray(width * height) { index ->
            val x = index % width
            val y = index / width
            0xFF000000.toInt() or (x * 5 shl 16) or (y * 7 shl 8) or 0x60
        }

        assertNull(ArtworkLetterbox.contentBounds(pixels, width, height))
    }
}
