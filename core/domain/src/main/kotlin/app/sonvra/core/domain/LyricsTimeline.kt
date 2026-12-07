package app.sonvra.core.domain

/** Position-to-line lookup shared by the UI and unit tests. */
object LyricsTimeline {

    /**
     * Index of the last line that has started at [positionMs], or -1 when the
     * position is before the first line.
     */
    fun indexAt(lines: List<LyricLine>, positionMs: Long): Int {
        if (lines.isEmpty()) return -1
        var low = 0
        var high = lines.lastIndex
        var result = -1
        while (low <= high) {
            val middle = (low + high) ushr 1
            if (lines[middle].timeMs <= positionMs) {
                result = middle
                low = middle + 1
            } else {
                high = middle - 1
            }
        }
        return result
    }

    /** [indexAt] with a small lead so the highlight lands as the singer starts. */
    fun activeIndex(
        lines: List<LyricLine>,
        positionMs: Long,
        lookAheadMs: Long = 0L,
    ): Int = indexAt(lines, positionMs + lookAheadMs.coerceAtLeast(0L))

    /**
     * How much of [index] has been sung, 0..1, for the left-to-right wipe on
     * the active line. The lyrics providers this app talks to publish line
     * timestamps only, never word timings, so the wipe is interpolated from
     * the line start to the next line start; the last line gets a fixed window.
     */
    fun fillFraction(lines: List<LyricLine>, index: Int, positionMs: Long): Float {
        if (index !in lines.indices) return 0f
        val start = lines[index].timeMs
        val next = lines.getOrNull(index + 1)?.timeMs?.takeIf { it > start }
        val end = next ?: (start + LAST_LINE_WINDOW_MS)
        if (positionMs <= start) return 0f
        if (positionMs >= end) return 1f
        return ((positionMs - start).toFloat() / (end - start)).coerceIn(0f, 1f)
    }

    private const val LAST_LINE_WINDOW_MS = 5_000L
}
