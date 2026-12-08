package app.sonvra.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcParserTest {

    @Test
    fun `parses centisecond and millisecond timestamps`() {
        val result = LrcParser.parse(
            """
            [00:01.50]First
            [00:02.123]Second
            """.trimIndent(),
        )

        assertEquals(2, result.lines.size)
        assertEquals(1_500L, result.lines[0].timeMs)
        assertEquals("First", result.lines[0].text)
        assertEquals(2_123L, result.lines[1].timeMs)
    }

    @Test
    fun `expands multiple timestamps on one line`() {
        val result = LrcParser.parse("[00:10.00][01:00.00]Chorus")

        assertEquals(listOf(10_000L, 60_000L), result.lines.map { it.timeMs })
        assertEquals(listOf("Chorus", "Chorus"), result.lines.map { it.text })
    }

    @Test
    fun `applies positive and negative offset`() {
        val positive = LrcParser.parse("[offset:+500]\n[00:01.00]Line")
        assertEquals(1_500L, positive.lines.single().timeMs)

        val negative = LrcParser.parse("[offset:-800]\n[00:01.00]Line")
        assertEquals(200L, negative.lines.single().timeMs)

        val clamped = LrcParser.parse("[offset:-5000]\n[00:01.00]Line")
        assertEquals(0L, clamped.lines.single().timeMs)
    }

    @Test
    fun `reads metadata tags and ignores unknown bracket lines`() {
        val result = LrcParser.parse(
            """
            [ti:Song]
            [ar:Artist]
            [al:Album]
            [offset:250]
            [00:01.00]Line
            """.trimIndent(),
        )

        assertEquals("Song", result.metadata["ti"])
        assertEquals("Artist", result.metadata["ar"])
        assertEquals("Album", result.metadata["al"])
        assertEquals(250L, result.offsetMs)
        assertEquals(1, result.lines.size)
    }

    @Test
    fun `sorts unsorted input and removes duplicate timestamps`() {
        val result = LrcParser.parse(
            """
            [00:20.00]Later
            [00:10.00]Earlier
            [00:10.00]Earlier
            """.trimIndent(),
        )

        assertEquals(listOf(10_000L, 20_000L), result.lines.map { it.timeMs })
        assertEquals(2, result.lines.size)
    }

    @Test
    fun `skips malformed and empty timestamp lines`() {
        val result = LrcParser.parse(
            """
            [ab:cd]junk
            [00:05.00]
            [00:06.00]Kept
            """.trimIndent(),
        )

        assertEquals(1, result.lines.size)
        assertEquals("Kept", result.lines.single().text)
    }

    @Test
    fun `falls back to plain text when no timestamps exist`() {
        val result = LrcParser.parse("Just a line\n\nAnother line")

        assertFalse(result.hasTimestamps)
        assertTrue(result.lines.isEmpty())
        assertEquals("Just a line\n\nAnother line", result.plainFallback)
    }

    @Test
    fun `blank input yields nothing`() {
        assertNull(LrcParser.parse(null).plainFallback)
        assertNull(LrcParser.parse("   ").plainFallback)
        assertTrue(LrcParser.parse("").lines.isEmpty())
    }

    @Test
    fun `strips enhanced lrc word timings`() {
        val result = LrcParser.parse("[00:01.00]<00:01.00>Hello <00:01.50>world")

        assertEquals("Hello world", result.lines.single().text)
    }

    @Test
    fun `strips byte order mark and normalizes crlf`() {
        val result = LrcParser.parse("\uFEFF[00:01.00]One\r\n[00:02.00]Two\r\n")

        assertEquals(2, result.lines.size)
        assertEquals("One", result.lines[0].text)
    }

    @Test
    fun `retains explicit blank interlude markers between sung lines`() {
        val result = LrcParser.parse(
            """
            [00:01.00]
            [01:20.00]Salahkah 'tuk menanti?
            [01:24.50]
            [01:26.00]
            [01:36.00]Takkan lelah aku menanti
            [01:42.00]
            """.trimIndent(),
        )

        assertEquals(3, result.lines.size)
        assertEquals(80_000L to "Salahkah 'tuk menanti?", result.lines[0].timeMs to result.lines[0].text)
        assertEquals(84_500L to "", result.lines[1].timeMs to result.lines[1].text)
        assertEquals(96_000L to "Takkan lelah aku menanti", result.lines[2].timeMs to result.lines[2].text)
    }
}
