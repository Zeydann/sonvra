package app.sonvra.core.domain

/**
 * Renderable item along the synced lyrics timeline: either a sung [Line] or a
 * musical [Interlude] (song intro before the first vocal or an instrumental
 * break between sung lines).
 */
sealed interface LyricsEntry {
    val timeMs: Long
    val endTimeMs: Long

    data class Line(
        override val timeMs: Long,
        override val endTimeMs: Long,
        val text: String,
        val sourceIndex: Int,
    ) : LyricsEntry

    data class Interlude(
        override val timeMs: Long,
        override val endTimeMs: Long,
        val isIntro: Boolean,
    ) : LyricsEntry
}

/** Position-to-line lookup and musical-gap detection shared by the UI and tests. */
object LyricsTimeline {

    /**
     * Converts raw timed [lines] into renderable [LyricsEntry] items, inserting:
     * - a leading intro [LyricsEntry.Interlude] when the first vocal starts at or
     *   after [INTRO_MIN_MS]
     * - an explicit [LyricsEntry.Interlude] for blank timestamp markers in the LRC
     * - an implicit [LyricsEntry.Interlude] when the silent musical gap after a
     *   sung line's estimated vocal duration is at least [IMPLICIT_INTERLUDE_MIN_MS]
     */
    fun buildEntries(lines: List<LyricLine>): List<LyricsEntry> {
        val firstSung = lines.indexOfFirst { it.text.isNotBlank() }
        val lastSung = lines.indexOfLast { it.text.isNotBlank() }
        if (firstSung < 0 || lastSung < firstSung) return emptyList()

        val entries = ArrayList<LyricsEntry>(lastSung - firstSung + 4)
        val firstSungTime = lines[firstSung].timeMs
        if (firstSungTime >= INTRO_MIN_MS) {
            entries += LyricsEntry.Interlude(
                timeMs = 0L,
                endTimeMs = firstSungTime,
                isIntro = true,
            )
        }

        var i = firstSung
        while (i <= lastSung) {
            val current = lines[i]
            if (current.text.isBlank()) {
                val nextSungIndex = (i + 1..lastSung).firstOrNull { lines[it].text.isNotBlank() }
                if (nextSungIndex != null) {
                    val nextTime = lines[nextSungIndex].timeMs
                    if (nextTime - current.timeMs >= EXPLICIT_INTERLUDE_MIN_MS &&
                        entries.lastOrNull() !is LyricsEntry.Interlude
                    ) {
                        entries += LyricsEntry.Interlude(
                            timeMs = current.timeMs,
                            endTimeMs = nextTime,
                            isIntro = false,
                        )
                    }
                }
                i++
                continue
            }

            val nextRaw = lines.getOrNull(i + 1)
            val nextSungIndex = (i + 1..lastSung).firstOrNull { lines[it].text.isNotBlank() }
            if (nextSungIndex == null) {
                entries += LyricsEntry.Line(
                    timeMs = current.timeMs,
                    endTimeMs = current.timeMs + LAST_LINE_WINDOW_MS,
                    text = current.text,
                    sourceIndex = i,
                )
                i++
                continue
            }

            if (nextRaw != null && nextRaw.text.isBlank()) {
                val endTime = nextRaw.timeMs.coerceAtLeast(current.timeMs)
                entries += LyricsEntry.Line(
                    timeMs = current.timeMs,
                    endTimeMs = endTime,
                    text = current.text,
                    sourceIndex = i,
                )
                i++
                continue
            }

            val nextSungTime = lines[nextSungIndex].timeMs
            val gap = nextSungTime - current.timeMs
            val estimatedSung = estimateSungDurationMs(current.text)
            if (gap - estimatedSung >= IMPLICIT_INTERLUDE_MIN_MS) {
                val interludeStart = current.timeMs + estimatedSung
                entries += LyricsEntry.Line(
                    timeMs = current.timeMs,
                    endTimeMs = interludeStart,
                    text = current.text,
                    sourceIndex = i,
                )
                entries += LyricsEntry.Interlude(
                    timeMs = interludeStart,
                    endTimeMs = nextSungTime,
                    isIntro = false,
                )
            } else {
                entries += LyricsEntry.Line(
                    timeMs = current.timeMs,
                    endTimeMs = nextSungTime.coerceAtLeast(current.timeMs),
                    text = current.text,
                    sourceIndex = i,
                )
            }
            i++
        }
        return entries
    }

    /**
     * Index of the active [LyricsEntry] at [positionMs] with an optional small
     * visual [lookAheadMs] so line focus springs land on the vocal downbeat.
     * Returns -1 only before the very first entry.
     */
    fun activeEntryIndex(
        entries: List<LyricsEntry>,
        positionMs: Long,
        lookAheadMs: Long = 0L,
    ): Int {
        if (entries.isEmpty()) return -1
        val target = (positionMs + lookAheadMs.coerceAtLeast(0L)).coerceAtLeast(0L)
        var low = 0
        var high = entries.lastIndex
        var result = -1
        while (low <= high) {
            val middle = (low + high) ushr 1
            if (entries[middle].timeMs <= target) {
                result = middle
                low = middle + 1
            } else {
                high = middle - 1
            }
        }
        return result
    }

    /** Normalized 0..1 progress through [entry] at [positionMs]. */
    fun entryProgress(entry: LyricsEntry, positionMs: Long): Float {
        if (positionMs <= entry.timeMs) return 0f
        val span = entry.endTimeMs - entry.timeMs
        if (span <= 0L) return 1f
        if (positionMs >= entry.endTimeMs) return 1f
        return ((positionMs - entry.timeMs).toFloat() / span).coerceIn(0f, 1f)
    }

    /**
     * Splits an interlude's 0..1 [progress] sequentially across [count] dots
     * (default 3 for `. . .`), returning each dot's individual 0..1 activation.
     */
    fun dotProgress(progress: Float, count: Int = 3): List<Float> {
        if (count <= 0) return emptyList()
        val clamped = progress.coerceIn(0f, 1f)
        val segment = 1f / count
        return List(count) { index ->
            val start = index * segment
            ((clamped - start) / segment).coerceIn(0f, 1f)
        }
    }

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

    /**
     * Distributes a 0..1 wipe [progress] sequentially across wrapped visual
     * lines proportional to each line's pixel width. Line `i + 1` stays at 0
     * until line `i` reaches its full width, preventing multi-line lyrics from
     * lighting up top and bottom lines simultaneously.
     */
    fun lineFillWidths(lineWidths: List<Float>, progress: Float): List<Float> {
        if (lineWidths.isEmpty()) return emptyList()
        val clamped = progress.coerceIn(0f, 1f)
        val total = lineWidths.fold(0f) { acc, w -> acc + w.coerceAtLeast(0f) }
        if (total <= 0f || clamped <= 0f) return List(lineWidths.size) { 0f }
        var remaining = total * clamped
        return lineWidths.map { rawWidth ->
            val width = rawWidth.coerceAtLeast(0f)
            val filled = remaining.coerceIn(0f, width)
            remaining = (remaining - filled).coerceAtLeast(0f)
            filled
        }
    }

    private fun estimateSungDurationMs(text: String): Long =
        (2_400L + text.length * 75L).coerceIn(3_000L, 6_500L)

    private const val INTRO_MIN_MS = 2_000L
    private const val EXPLICIT_INTERLUDE_MIN_MS = 2_500L
    private const val IMPLICIT_INTERLUDE_MIN_MS = 4_500L
    private const val LAST_LINE_WINDOW_MS = 5_000L
}

/**
 * Monotonic, jitter-free playback clock for synced lyrics. Extrapolates from
 * the exact monotonic timestamp when the player position was sampled, snaps
 * immediately on seeks or pause, and suppresses small backward IPC jitter so
 * frame-synced lyric sweeps never stutter.
 */
object LyricsClock {
    private const val MAX_EXTRAPOLATION_MS = 400L
    private const val SEEK_JUMP_THRESHOLD_MS = 350L

    fun advance(
        previousDisplayMs: Long,
        sampledPositionMs: Long,
        sampledAtElapsedMs: Long,
        nowElapsedMs: Long,
        isPlaying: Boolean,
        allowExtrapolation: Boolean = true,
    ): Long {
        val base = sampledPositionMs.coerceAtLeast(0L)
        if (!isPlaying || !allowExtrapolation || sampledAtElapsedMs <= 0L) {
            return base
        }
        val elapsed = (nowElapsedMs - sampledAtElapsedMs).coerceIn(0L, MAX_EXTRAPOLATION_MS)
        val estimated = base + elapsed
        if (previousDisplayMs < 0L) return estimated
        val diff = estimated - previousDisplayMs
        if (kotlin.math.abs(diff) >= SEEK_JUMP_THRESHOLD_MS) return estimated
        return if (diff < 0L) previousDisplayMs else estimated
    }
}
