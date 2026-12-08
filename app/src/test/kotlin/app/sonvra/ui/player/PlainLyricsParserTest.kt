package app.sonvra.ui.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PlainLyricsParserTest {

    @Test
    fun splitsLinesAndCollapsesExtraBlankLinesIntoSingleStanzaBreaks() {
        val raw = "\n\n  First line  \r\nSecond line\n\n\nThird line  \n  \n"
        assertEquals(
            listOf("First line", "Second line", "", "Third line"),
            parsePlainLyricLines(raw),
        )
    }

    @Test
    fun emptyOrBlankTextProducesNoLines() {
        assertEquals(emptyList<String>(), parsePlainLyricLines("   \n\n  "))
    }
}
