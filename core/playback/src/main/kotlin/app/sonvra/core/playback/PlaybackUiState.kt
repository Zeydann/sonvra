package app.sonvra.core.playback

import app.sonvra.core.domain.Track
import java.util.Random

enum class RepeatMode {
    OFF,
    ALL,
    ONE,
    ;

    fun next(): RepeatMode = when (this) {
        OFF -> ALL
        ALL -> ONE
        ONE -> OFF
    }
}

/** What the player is actually decoding, as opposed to what was requested. */
data class PlaybackStats(
    val sourceName: String = "",
    val codec: String? = null,
    val mimeType: String? = null,
    val bitrateKbps: Int? = null,
    val sampleRateHz: Int? = null,
    val bitDepth: Int? = null,
    val lossless: Boolean = false,
    val transcoded: Boolean = false,
    val fromPlayer: Boolean = false,
)

enum class PlaybackIssueKind {
    NETWORK,
    TIMEOUT,
    UNAUTHORIZED,
    FORBIDDEN,
    NOT_FOUND,
    SERVER,
    SOURCE_UNAVAILABLE,
    UNKNOWN,
}

data class PlaybackIssue(
    val kind: PlaybackIssueKind,
    val code: Int? = null,
    val retryable: Boolean = true,
)

data class PlaybackUiState(
    val connected: Boolean = false,
    val isPlaying: Boolean = false,
    val current: Track? = null,
    val loading: Boolean = false,
    val loadingTrack: Track? = null,
    val queue: List<Track> = emptyList(),
    val currentIndex: Int = 0,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val stats: PlaybackStats = PlaybackStats(),
    val issue: PlaybackIssue? = null,
)

/**
 * Fast-changing playback position, split out of [PlaybackUiState] so a 2 Hz
 * progress tick cannot recompose the whole app. Only the player chrome and the
 * mini player collect it.
 */
data class PlaybackProgress(
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val isSeekable: Boolean = true,
    /** Monotonic [android.os.SystemClock.elapsedRealtime] when [positionMs] was sampled. */
    val sampledAtElapsedMs: Long = 0L,
)

/** Pure index math for the queue sheet drag handle. */
object QueueDrag {
    fun targetIndex(from: Int, dragDyPx: Float, rowHeightPx: Int, size: Int): Int {
        if (size <= 0 || rowHeightPx <= 0) return from.coerceAtLeast(0)
        val steps = Math.round(dragDyPx / rowHeightPx)
        return (from + steps).coerceIn(0, size - 1)
    }

    fun move(items: List<Track>, from: Int, to: Int): List<Track> {
        if (from == to || from !in items.indices || to !in items.indices) return items
        val mutable = items.toMutableList()
        val item = mutable.removeAt(from)
        mutable.add(to, item)
        return mutable.toList()
    }

    /**
     * Slot offset (`-1`, `0`, or `+1` rows) a non-dragged item at [index]
     * should spring toward while the item at [draggingFrom] hovers over
     * [hoverTarget], opening a live landing gap under the user's finger.
     */
    fun neighborShiftSteps(index: Int, draggingFrom: Int?, hoverTarget: Int?): Int {
        if (draggingFrom == null || hoverTarget == null || draggingFrom == hoverTarget) return 0
        if (index == draggingFrom) return 0
        return when {
            draggingFrom < hoverTarget && index in (draggingFrom + 1)..hoverTarget -> -1
            draggingFrom > hoverTarget && index in hoverTarget until draggingFrom -> 1
            else -> 0
        }
    }
}

/**
 * Builds an ExoPlayer shuffle order that visits [startIndex] first and then
 * every other index exactly once.
 *
 * ExoPlayer keeps an existing shuffle permutation when media items are
 * replaced, so a queue created while shuffle is on starts somewhere inside
 * that permutation and reaches the end early: tracks before the start point
 * never play. Rebuilding the permutation with the start item first keeps
 * shuffle mode usable for a full pass over the queue.
 */
object ShuffleCycle {

    fun permutation(startIndex: Int, size: Int, random: Random = Random()): IntArray {
        if (size <= 0) return IntArray(0)
        val start = startIndex.coerceIn(0, size - 1)
        val rest = IntArray(size - 1)
        var cursor = 0
        for (index in 0 until size) {
            if (index != start) rest[cursor++] = index
        }
        for (i in rest.lastIndex downTo 1) {
            val j = random.nextInt(i + 1)
            val swap = rest[i]
            rest[i] = rest[j]
            rest[j] = swap
        }
        return IntArray(size).also { order ->
            order[0] = start
            rest.copyInto(order, destinationOffset = 1)
        }
    }
}
