package app.sonvra.ui.player

import kotlin.math.abs
import kotlin.math.sign

/**
 * Geometry for the mini player's horizontal swipe-to-dismiss gesture. Kept
 * pure so the thresholds can be unit tested without Compose.
 */
internal object MiniPlayerSwipe {

    /** Fraction of the player width a drag must cross before the swipe counts. */
    const val DismissFraction = 0.35f

    /** A fling at least this fast, in the drag direction, dismisses early. */
    const val DismissVelocityPxPerSecond = 900f

    fun shouldDismiss(offsetPx: Float, widthPx: Float, velocityPxPerSecond: Float): Boolean {
        if (widthPx <= 0f || !offsetPx.isFinite()) return false
        val distance = abs(offsetPx)
        if (distance >= widthPx * DismissFraction) return true
        if (distance <= 0f || !velocityPxPerSecond.isFinite()) return false
        return abs(velocityPxPerSecond) >= DismissVelocityPxPerSecond &&
            velocityPxPerSecond.sign == offsetPx.sign
    }

    /** Where the player keeps sliding on a counted swipe, in the swipe's direction. */
    fun exitOffsetPx(offsetPx: Float, widthPx: Float, velocityPxPerSecond: Float): Float {
        val direction = when {
            offsetPx != 0f -> offsetPx.sign
            velocityPxPerSecond != 0f -> velocityPxPerSecond.sign
            else -> 1f
        }
        return direction * widthPx * 1.15f
    }
}
