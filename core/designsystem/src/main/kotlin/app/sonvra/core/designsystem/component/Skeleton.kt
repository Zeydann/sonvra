package app.sonvra.core.designsystem.component

import android.animation.ValueAnimator
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * Paints a tonal bone over the real content while [loading] is true.
 *
 * The layout is never replaced: the caller keeps the actual composables with
 * dummy data, so the skeleton has the same height, line count and wrapping as
 * the loaded screen. Only the draw phase is swapped, which also keeps the cost
 * to one rect per element.
 *
 * The shimmer is a single moving highlight clipped to [shape]. When the system
 * disables animators the bone stays static instead of looping forever.
 */
fun Modifier.skeleton(
    loading: Boolean,
    shape: Shape = RoundedCornerShape(8.dp),
): Modifier = composed {
    if (!loading) return@composed this
    val bone = MaterialTheme.colorScheme.surfaceContainerHighest
    val highlight = MaterialTheme.colorScheme.surfaceContainerHigh
    val animators = remember {
        SkeletonLogic.shimmerEnabled(
            loading = true,
            animatorsEnabled = ValueAnimator.areAnimatorsEnabled(),
        )
    }
    val sweep: State<Float> = if (animators) {
        rememberInfiniteTransition(label = "skeleton").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1_200, easing = LinearEasing),
            ),
            label = "skeleton-sweep",
        )
    } else {
        remember { StateSweep(0f) }
    }
    clip(shape).drawWithContent {
        drawRect(color = bone)
        if (animators) {
            val progress = sweep.value
            val band = size.width.coerceAtLeast(1f) * 0.6f
            val center = -band + (size.width + band * 2f) * progress
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.Transparent,
                        highlight.copy(alpha = 0.5f),
                        Color.Transparent,
                    ),
                    start = Offset(center - band / 2f, 0f),
                    end = Offset(center + band / 2f, size.height),
                ),
            )
        }
    }
}

/** A constant [State] so the static path does not allocate a transition. */
private class StateSweep(override val value: Float) : State<Float>

/** The decision that is worth testing: shimmer only while loading and allowed. */
internal object SkeletonLogic {
    fun shimmerEnabled(loading: Boolean, animatorsEnabled: Boolean): Boolean =
        loading && animatorsEnabled
}
