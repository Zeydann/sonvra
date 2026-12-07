package app.sonvra.ui.player

/** Pure fraction/millisecond mapping for seekbars; keeps edge cases out of Compose state. */
internal object SeekBarMath {

    fun fractionForPosition(positionMs: Long, durationMs: Long): Float {
        if (durationMs <= 0L) return 0f
        val clamped = positionMs.coerceIn(0L, durationMs)
        return (clamped.toDouble() / durationMs.toDouble()).toFloat().coerceIn(0f, 1f)
    }

    fun positionForFraction(fraction: Float, durationMs: Long): Long {
        if (durationMs <= 0L || !fraction.isFinite()) return 0L
        val clamped = fraction.coerceIn(0f, 1f)
        return (clamped.toDouble() * durationMs.toDouble()).toLong().coerceIn(0L, durationMs)
    }
}
