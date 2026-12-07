package app.sonvra.source.ytmusic

/**
 * Width of a JPEG from its frame header, without decoding pixels.
 *
 * YouTube sometimes answers a missing `maxresdefault.jpg` with a 120×90 grey
 * placeholder and HTTP 200 instead of a 404. Comparing the real width is the
 * only reliable way to reject it and move to the next rendition.
 */
internal object JpegDimensions {

    fun width(bytes: ByteArray): Int? {
        if (bytes.size < 4) return null
        if (bytes[0] != 0xFF.toByte() || bytes[1] != 0xD8.toByte()) return null
        var index = 2
        while (index + 9 < bytes.size) {
            if (bytes[index] != 0xFF.toByte()) {
                index++
                continue
            }
            val marker = bytes[index + 1].toInt() and 0xFF
            // Padding fill bytes and standalone markers carry no length.
            if (marker == 0xFF) {
                index++
                continue
            }
            if (marker == 0x01 || marker == 0xD8 || marker == 0xD9 || marker in 0xD0..0xD7) {
                index += 2
                continue
            }
            val length = ((bytes[index + 2].toInt() and 0xFF) shl 8) or
                (bytes[index + 3].toInt() and 0xFF)
            if (length < 2) return null
            val isStartOfFrame = marker in 0xC0..0xCF &&
                marker != 0xC4 && marker != 0xC8 && marker != 0xCC
            if (isStartOfFrame) {
                // [length:2][precision:1][height:2][width:2]
                return ((bytes[index + 7].toInt() and 0xFF) shl 8) or
                    (bytes[index + 8].toInt() and 0xFF)
            }
            index += 2 + length
        }
        return null
    }
}
