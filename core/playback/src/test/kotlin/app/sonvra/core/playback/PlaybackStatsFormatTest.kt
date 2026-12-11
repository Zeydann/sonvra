package app.sonvra.core.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackStatsFormatTest {

    @Test
    fun losslessWinsOverAnyCodecString() {
        val stats = PlaybackStats(codec = "flac", lossless = true)
        assertEquals("Lossless", stats.codecLabel("Lossless"))
    }

    @Test
    fun sourceCodecsAreNormalised() {
        assertEquals("Opus", PlaybackStats(codec = "opus").codecLabel("Lossless"))
        assertEquals("Opus", PlaybackStats(codec = "OPUS").codecLabel("Lossless"))
        assertEquals("FLAC", PlaybackStats(codec = "flac").codecLabel("Lossless"))
        assertEquals("AAC", PlaybackStats(codec = "mp4a.40.2").codecLabel("Lossless"))
        assertEquals("AAC", PlaybackStats(codec = "aac").codecLabel("Lossless"))
        assertEquals("MP3", PlaybackStats(codec = "mp3").codecLabel("Lossless"))
        assertEquals("Vorbis", PlaybackStats(mimeType = "audio/vorbis").codecLabel("Lossless"))
    }

    @Test
    fun containerOnlyMimeAddsNoCodecPart() {
        assertNull(PlaybackStats(mimeType = "audio/webm").codecLabel("Lossless"))
        assertNull(PlaybackStats(mimeType = "audio/ogg").codecLabel("Lossless"))
    }

    @Test
    fun unknownCodecIsUppercasedInsteadOfDropped() {
        assertEquals("SOMECODEC", PlaybackStats(codec = "someCodec").codecLabel("Lossless"))
    }

    @Test
    fun missingCodecAndMimeMeansNoPart() {
        assertNull(PlaybackStats().codecLabel("Lossless"))
        assertNull(PlaybackStats(codec = " ", mimeType = "").codecLabel("Lossless"))
    }

    @Test
    fun decoderCodecBeatsTheRequestedOne() {
        assertEquals(
            "opus",
            resolveCodec(formatCodecs = "opus", formatMimeType = "audio/webm", sourceCodec = "aac"),
        )
    }

    @Test
    fun requestedCodecIsUsedWhenDecoderReportsNone() {
        assertEquals(
            "opus",
            resolveCodec(formatCodecs = null, formatMimeType = "audio/webm", sourceCodec = "opus"),
        )
        assertEquals(
            "opus",
            resolveCodec(formatCodecs = null, formatMimeType = null, sourceCodec = "opus"),
        )
    }

    @Test
    fun rawPcmNeverBorrowsTheRequestedCodec() {
        assertNull(
            resolveCodec(formatCodecs = null, formatMimeType = "audio/raw", sourceCodec = "mp3"),
        )
    }
}
