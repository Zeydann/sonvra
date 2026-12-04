package app.sonvra.core.data.library

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LosslessFormatsTest {

    @Test
    fun recognizesLosslessContainers() {
        assertTrue(LosslessFormats.isLossless("audio/flac"))
        assertTrue(LosslessFormats.isLossless("audio/x-flac"))
        assertTrue(LosslessFormats.isLossless("audio/wav"))
        assertTrue(LosslessFormats.isLossless("audio/x-alac"))
        assertTrue(LosslessFormats.isLossless("audio/aiff"))
    }

    @Test
    fun treatsLossyAndUnknownAsLossy() {
        assertFalse(LosslessFormats.isLossless("audio/mpeg"))
        assertFalse(LosslessFormats.isLossless("audio/ogg"))
        assertFalse(LosslessFormats.isLossless("audio/mp4"))
        assertFalse(LosslessFormats.isLossless(null))
        assertFalse(LosslessFormats.isLossless(""))
    }

    @Test
    fun normalizesCaseAndWhitespace() {
        assertTrue(LosslessFormats.isLossless(" AUDIO/FLAC "))
    }

    @Test
    fun mapsFileExtensions() {
        assertTrue(LosslessFormats.isLossless(LosslessFormats.mimeTypeForFileName("song.flac")))
        assertTrue(LosslessFormats.isLossless(LosslessFormats.mimeTypeForFileName("song.WAV")))
        assertFalse(LosslessFormats.isLossless(LosslessFormats.mimeTypeForFileName("song.mp3")))
    }
}
