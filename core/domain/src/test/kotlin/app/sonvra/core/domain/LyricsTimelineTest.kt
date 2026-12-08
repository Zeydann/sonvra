package app.sonvra.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsTimelineTest {

    private val lines = listOf(
        LyricLine(1_000L, "one"),
        LyricLine(5_000L, "two"),
        LyricLine(9_000L, "three"),
    )

    @Test
    fun `before first line returns minus one`() {
        assertEquals(-1, LyricsTimeline.indexAt(lines, 0L))
        assertEquals(-1, LyricsTimeline.indexAt(lines, 999L))
    }

    @Test
    fun `exact timestamps select their own line`() {
        assertEquals(0, LyricsTimeline.indexAt(lines, 1_000L))
        assertEquals(1, LyricsTimeline.indexAt(lines, 5_000L))
        assertEquals(2, LyricsTimeline.indexAt(lines, 9_000L))
    }

    @Test
    fun `between and after lines select the previous line`() {
        assertEquals(0, LyricsTimeline.indexAt(lines, 4_999L))
        assertEquals(2, LyricsTimeline.indexAt(lines, 90_000L))
    }

    @Test
    fun `empty list is safe`() {
        assertEquals(-1, LyricsTimeline.indexAt(emptyList(), 5_000L))
    }

    @Test
    fun `look ahead moves the highlight earlier`() {
        assertEquals(1, LyricsTimeline.activeIndex(lines, 4_700L, lookAheadMs = 500L))
        assertEquals(0, LyricsTimeline.activeIndex(lines, 4_700L, lookAheadMs = 0L))
    }

    @Test
    fun `negative look ahead is ignored`() {
        assertEquals(1, LyricsTimeline.activeIndex(lines, 5_000L, lookAheadMs = -5_000L))
    }

    @Test
    fun `wipe fills from the line start to the next line`() {
        assertEquals(0f, LyricsTimeline.fillFraction(lines, 0, 500L), 0.0001f)
        assertEquals(0.5f, LyricsTimeline.fillFraction(lines, 0, 3_000L), 0.0001f)
        assertEquals(1f, LyricsTimeline.fillFraction(lines, 0, 5_000L), 0.0001f)
        assertEquals(1f, LyricsTimeline.fillFraction(lines, 0, 500_000L), 0.0001f)
    }

    @Test
    fun `last line uses a fixed wipe window`() {
        assertEquals(0.5f, LyricsTimeline.fillFraction(lines, 2, 11_500L), 0.0001f)
        assertEquals(1f, LyricsTimeline.fillFraction(lines, 2, 14_000L), 0.0001f)
    }

    @Test
    fun `wipe is safe outside the line list`() {
        assertEquals(0f, LyricsTimeline.fillFraction(lines, -1, 3_000L), 0.0001f)
        assertEquals(0f, LyricsTimeline.fillFraction(lines, 3, 3_000L), 0.0001f)
        assertEquals(0f, LyricsTimeline.fillFraction(emptyList(), 0, 3_000L), 0.0001f)
    }

    @Test
    fun `multiline wipe fills top visual line completely before bottom line starts`() {
        // Two wrapped lines: 300 px top, 100 px bottom (total 400 px).
        val widths = listOf(300f, 100f)

        // At 50% progress (200 px budget): only top line is partially filled; bottom is 0.
        val half = LyricsTimeline.lineFillWidths(widths, 0.5f)
        assertEquals(200f, half[0], 0.01f)
        assertEquals(0f, half[1], 0.01f)

        // At 75% progress (300 px budget): top line finishes, bottom still at 0.
        val threeQuarters = LyricsTimeline.lineFillWidths(widths, 0.75f)
        assertEquals(300f, threeQuarters[0], 0.01f)
        assertEquals(0f, threeQuarters[1], 0.01f)

        // At 87.5% progress (350 px budget): top line full, bottom line half filled.
        val nearEnd = LyricsTimeline.lineFillWidths(widths, 0.875f)
        assertEquals(300f, nearEnd[0], 0.01f)
        assertEquals(50f, nearEnd[1], 0.01f)

        // At 100% and beyond: both lines full, clamped.
        val done = LyricsTimeline.lineFillWidths(widths, 1.5f)
        assertEquals(300f, done[0], 0.01f)
        assertEquals(100f, done[1], 0.01f)

        // At 0% or negative: both 0.
        val zero = LyricsTimeline.lineFillWidths(widths, -0.2f)
        assertEquals(listOf(0f, 0f), zero)
    }

    @Test
    fun `best match prefers title artist and duration`() {
        val query = LyricsQuery("Cairo", "The Midnight", "Days of Thunder", 240_000L)
        val right = LyricsCandidate(
            title = "Cairo",
            artist = "The Midnight",
            album = "Days of Thunder",
            durationMs = 241_000L,
            lyrics = Lyrics(plainText = "right"),
        )
        val wrongDuration = LyricsCandidate(
            title = "Cairo",
            artist = "The Midnight",
            album = "Days of Thunder",
            durationMs = 480_000L,
            lyrics = Lyrics(plainText = "live"),
        )
        val wrongArtist = LyricsCandidate(
            title = "Cairo",
            artist = "Someone Else",
            album = null,
            durationMs = 240_000L,
            lyrics = Lyrics(plainText = "cover"),
        )

        val best = LyricsMatcher.best(query, listOf(wrongDuration, wrongArtist, right))
        assertNotNull(best)
        assertEquals("right", best!!.lyrics.plainText)
    }

    @Test
    fun `remaster suffix and punctuation do not block a match`() {
        val score = LyricsMatcher.score(
            LyricsQuery("Don't Stop Me Now", "Queen", durationMs = 209_000L),
            LyricsCandidate(
                title = "Don't Stop Me Now (Remastered 2011)",
                artist = "Queen",
                durationMs = 209_000L,
                lyrics = Lyrics(),
            ),
        )
        assertTrue(score > 0.8)
    }

    @Test
    fun `unrelated title scores zero`() {
        val score = LyricsMatcher.score(
            LyricsQuery("Cairo", "The Midnight"),
            LyricsCandidate("Bohemian Rhapsody", "Queen", lyrics = Lyrics()),
        )
        assertEquals(0.0, score, 0.0001)
    }

    @Test
    fun `no acceptable candidate returns null`() {
        val best = LyricsMatcher.best(
            LyricsQuery("Cairo", "The Midnight"),
            listOf(LyricsCandidate("Bohemian Rhapsody", "Queen", lyrics = Lyrics())),
        )
        assertNull(best)
    }

    @Test
    fun `cleanTitle and cleanArtist strip YouTube video suffixes`() {
        assertEquals(
            "Midnight Signal",
            LyricsMatcher.cleanTitle("Midnight Signal (Official Music Video) [HD]"),
        )
        assertEquals(
            "Luruh Cintaku",
            LyricsMatcher.cleanTitle("Luruh Cintaku (feat. Guest) (Live)"),
        )
        assertEquals(
            "Nova Echo",
            LyricsMatcher.cleanArtist("Nova Echo - Topic"),
        )
    }
}
