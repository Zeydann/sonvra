package app.sonvra.source.ytmusic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JpegDimensionsTest {

    @Test
    fun readsTheFrameWidthWithoutDecoding() {
        val jpeg = byteArrayOf(
            0xFF.toByte(), 0xD8.toByte(), // SOI
            0xFF.toByte(), 0xC0.toByte(), // SOF0
            0x00, 0x11, // segment length 17
            0x08, // precision
            0x01, 0x68, // height 360
            0x02, 0x80.toByte(), // width 640
            0x03, 0x01, 0x11, 0x00, 0x02, 0x11, 0x01, 0x03, 0x11, 0x01,
        )
        assertEquals(640, JpegDimensions.width(jpeg))
    }

    @Test
    fun skipsMetadataSegmentsBeforeTheFrame() {
        val jpeg = byteArrayOf(
            0xFF.toByte(), 0xD8.toByte(),
            0xFF.toByte(), 0xE0.toByte(), 0x00, 0x04, 0x00, 0x00, // APP0, length 4
            0xFF.toByte(), 0xC2.toByte(), 0x00, 0x11, 0x08, 0x00, 0x70, 0x01, 0x20,
            0x03, 0x01, 0x11, 0x00,
        )
        assertEquals(288, JpegDimensions.width(jpeg))
    }

    @Test
    fun rejectsBytesThatAreNotAJpeg() {
        assertNull(JpegDimensions.width(byteArrayOf()))
        assertNull(JpegDimensions.width(byteArrayOf(0x52, 0x49, 0x46, 0x46))) // "RIFF"
        assertNull(JpegDimensions.width(byteArrayOf(0xFF.toByte(), 0xD8.toByte())))
    }
}
