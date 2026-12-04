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
}
