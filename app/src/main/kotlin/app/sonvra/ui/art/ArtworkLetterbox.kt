package app.sonvra.ui.art

import android.graphics.Bitmap
import coil3.size.Size
import coil3.transform.Transformation

/**
 * YouTube ships a square cover inside a 16:9 or 4:3 thumbnail, filled with
 * solid bars. Cropping that frame alone cannot remove the bars, so trim the
 * uniform dark bands first and let `ContentScale.Crop` take the intended
 * square from the remaining picture. Images that already fill their frame are
 * returned untouched.
 */
class LetterboxTrimTransformation : Transformation() {

    override val cacheKey: String = "letterbox-trim-v1"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val width = input.width
        val height = input.height
        if (width < 8 || height < 8) return input
        val pixels = IntArray(width * height)
        input.getPixels(pixels, 0, width, 0, 0, width, height)
        val bounds = ArtworkLetterbox.contentBounds(pixels, width, height) ?: return input
        val (left, top, right, bottom) = bounds
        return Bitmap.createBitmap(input, left, top, right - left, bottom - top)
    }
}

/** Pure pixel scan, kept separate so the crop decision is unit-testable. */
internal object ArtworkLetterbox {

    data class Bounds(val left: Int, val top: Int, val right: Int, val bottom: Int)

    fun contentBounds(pixels: IntArray, width: Int, height: Int): Bounds? {
        if (width < 8 || height < 8 || pixels.size < width * height) return null
        if (width == height) return null

        var left = 0
        var top = 0
        var right = width
        var bottom = height

        while (top < bottom && rowIsBar(pixels, width, top, left, right)) top++
        while (bottom > top && rowIsBar(pixels, width, bottom - 1, left, right)) bottom--
        while (left < right && columnIsBar(pixels, width, height, left, top, bottom)) left++
        while (right > left && columnIsBar(pixels, width, height, right - 1, top, bottom)) right--

        if (left == 0 && top == 0 && right == width && bottom == height) return null
        val area = (right - left).toLong() * (bottom - top)
        if (area * 4 < width.toLong() * height) return null
        return Bounds(left, top, right, bottom)
    }

    private fun rowIsBar(
        pixels: IntArray,
        width: Int,
        y: Int,
        left: Int,
        right: Int,
    ): Boolean {
        val row = y * width
        return sameDarkTone(pixels, left, right) { x -> pixels[row + x] }
    }

    private fun columnIsBar(
        pixels: IntArray,
        width: Int,
        height: Int,
        x: Int,
        top: Int,
        bottom: Int,
    ): Boolean = sameDarkTone(pixels, top, bottom) { y -> pixels[y * width + x] }

    private inline fun sameDarkTone(
        pixels: IntArray,
        start: Int,
        end: Int,
        pixel: (Int) -> Int,
    ): Boolean {
        if (end - start < 2) return false
        val first = pixel(start)
        val r = first shr 16 and 0xFF
        val g = first shr 8 and 0xFF
        val b = first and 0xFF
        if ((r + g + b) / 3 > MAX_BAR_LUMA) return false
        val step = ((end - start) / SAMPLE_COUNT).coerceAtLeast(1)
        var index = start
        while (index < end) {
            val value = pixel(index)
            if (!near(value, r, g, b)) return false
            index += step
        }
        return near(pixel(end - 1), r, g, b)
    }

    private fun near(value: Int, r: Int, g: Int, b: Int): Boolean =
        kotlin.math.abs((value shr 16 and 0xFF) - r) <= TOLERANCE &&
            kotlin.math.abs((value shr 8 and 0xFF) - g) <= TOLERANCE &&
            kotlin.math.abs((value and 0xFF) - b) <= TOLERANCE

    private const val TOLERANCE = 12
    private const val MAX_BAR_LUMA = 90
    private const val SAMPLE_COUNT = 48
}
