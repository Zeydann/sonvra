package app.sonvra.core.playback

import app.sonvra.core.domain.Track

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

data class PlaybackUiState(
    val connected: Boolean = false,
    val isPlaying: Boolean = false,
    val current: Track? = null,
    val queue: List<Track> = emptyList(),
    val currentIndex: Int = 0,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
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
}
