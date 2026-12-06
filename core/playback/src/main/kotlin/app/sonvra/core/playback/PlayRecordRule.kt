package app.sonvra.core.playback

/**
 * One rule for every source: a play counts after 10 seconds of listening, or
 * after the whole track when it is shorter. A near-end position on an automatic
 * advance counts too, so an unknown duration cannot swallow a short track.
 */
object PlayRecordRule {
    const val THRESHOLD_MS = 10_000L
    const val END_TOLERANCE_MS = 2_000L

    fun qualifies(positionMs: Long, durationMs: Long, ended: Boolean): Boolean {
        if (positionMs <= 0L) return false
        if (durationMs in 1..THRESHOLD_MS) {
            return ended && positionMs >= durationMs - END_TOLERANCE_MS
        }
        if (positionMs >= THRESHOLD_MS) return true
        return ended && durationMs > 0L && positionMs >= durationMs - END_TOLERANCE_MS
    }
}
