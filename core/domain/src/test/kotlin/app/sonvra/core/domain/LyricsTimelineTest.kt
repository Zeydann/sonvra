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

    @Test
    fun `buildEntries adds intro interlude when first vocal starts after threshold`() {
        val trackLines = listOf(
            LyricLine(12_000L, "First line"),
            LyricLine(16_000L, "Second line"),
        )
        val entries = LyricsTimeline.buildEntries(trackLines)

        assertEquals(3, entries.size)
        val intro = entries[0] as LyricsEntry.Interlude
        assertTrue(intro.isIntro)
        assertEquals(0L, intro.timeMs)
        assertEquals(12_000L, intro.endTimeMs)
        assertEquals(0, LyricsTimeline.activeEntryIndex(entries, 0L))
        assertEquals(0.5f, LyricsTimeline.entryProgress(intro, 6_000L), 0.001f)
        assertEquals(1, LyricsTimeline.activeEntryIndex(entries, 11_850L, lookAheadMs = 180L))
    }

    @Test
    fun `buildEntries omits intro when vocals start immediately`() {
        val trackLines = listOf(
            LyricLine(500L, "Immediate start"),
            LyricLine(4_500L, "Next line"),
        )
        val entries = LyricsTimeline.buildEntries(trackLines)

        assertEquals(2, entries.size)
        assertTrue(entries[0] is LyricsEntry.Line)
        assertTrue(entries[1] is LyricsEntry.Line)
    }

    @Test
    fun `buildEntries turns explicit blank markers into mid-song interludes`() {
        val trackLines = listOf(
            LyricLine(80_000L, "Salahkah 'tuk menanti?"),
            LyricLine(84_500L, ""),
            LyricLine(96_000L, "Takkan lelah aku menanti"),
        )
        val entries = LyricsTimeline.buildEntries(trackLines)

        assertEquals(4, entries.size)
        assertTrue((entries[0] as LyricsEntry.Interlude).isIntro)
        assertEquals(84_500L, entries[1].endTimeMs)
        val mid = entries[2] as LyricsEntry.Interlude
        assertTrue(!mid.isIntro)
        assertEquals(84_500L, mid.timeMs)
        assertEquals(96_000L, mid.endTimeMs)
        assertEquals(2, LyricsTimeline.activeEntryIndex(entries, 86_000L))
    }

    @Test
    fun `buildEntries inserts implicit interlude on long musical breaks only`() {
        val trackLines = listOf(
            LyricLine(1_000L, "Short verse"),
            LyricLine(5_500L, "Back to back line"),
            LyricLine(21_000L, "After the guitar solo"),
        )
        val entries = LyricsTimeline.buildEntries(trackLines)

        // No intro (1s < 2s), no interlude between line 0 and line 1 (4.5s gap),
        // one implicit interlude between line 1 (5.5s) and line 2 (21.0s).
        assertEquals(4, entries.size)
        assertTrue(entries[0] is LyricsEntry.Line)
        assertTrue(entries[1] is LyricsEntry.Line)
        val interlude = entries[2] as LyricsEntry.Interlude
        assertTrue(!interlude.isIntro)
        assertTrue(interlude.timeMs > 5_500L && interlude.timeMs < 21_000L)
        assertEquals(21_000L, interlude.endTimeMs)
        assertTrue(entries[3] is LyricsEntry.Line)
    }

    @Test
    fun `dotProgress fills three dots sequentially`() {
        assertEquals(listOf(0f, 0f, 0f), LyricsTimeline.dotProgress(0f))
        val firstHalf = LyricsTimeline.dotProgress(1f / 6f)
        assertEquals(0.5f, firstHalf[0], 0.01f)
        assertEquals(0f, firstHalf[1], 0.01f)
        assertEquals(0f, firstHalf[2], 0.01f)

        val mid = LyricsTimeline.dotProgress(0.5f)
        assertEquals(1f, mid[0], 0.01f)
        assertEquals(0.5f, mid[1], 0.01f)
        assertEquals(0f, mid[2], 0.01f)

        val done = LyricsTimeline.dotProgress(1f)
        assertEquals(listOf(1f, 1f, 1f), done)
    }

    @Test
    fun `LyricsClock extrapolates monotonically and suppresses backward IPC jitter`() {
        val t0 = LyricsClock.advance(
            previousDisplayMs = -1L,
            sampledPositionMs = 10_000L,
            sampledAtElapsedMs = 1_000L,
            nowElapsedMs = 1_040L,
            isPlaying = true,
        )
        assertEquals(10_040L, t0)

        // Next IPC sample arrives slightly behind extrapolated time (20 ms jitter):
        // display clock stays monotonic instead of snapping backwards.
        val t1 = LyricsClock.advance(
            previousDisplayMs = t0,
            sampledPositionMs = 10_020L,
            sampledAtElapsedMs = 1_045L,
            nowElapsedMs = 1_045L,
            isPlaying = true,
        )
        assertEquals(10_040L, t1)

        // Real backward seek (> 350 ms) snaps immediately.
        val sought = LyricsClock.advance(
            previousDisplayMs = t1,
            sampledPositionMs = 5_000L,
            sampledAtElapsedMs = 1_050L,
            nowElapsedMs = 1_050L,
            isPlaying = true,
        )
        assertEquals(5_000L, sought)

        // Paused state returns exact sampled position without extrapolation.
        val paused = LyricsClock.advance(
            previousDisplayMs = sought,
            sampledPositionMs = 5_100L,
            sampledAtElapsedMs = 1_060L,
            nowElapsedMs = 1_260L,
            isPlaying = false,
        )
        assertEquals(5_100L, paused)
    }
}
