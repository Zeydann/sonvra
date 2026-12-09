package app.sonvra.ui.player

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.sonvra.core.designsystem.theme.effectsSpec
import app.sonvra.core.designsystem.theme.fastEffectsSpec
import app.sonvra.core.designsystem.theme.spatialSpec
import kotlin.math.roundToInt

/**
 * Material 3 Expressive motion specs for the player surface:
 * - MiniPlayer <-> NowPlaying uses spatial springs anchored near the bottom bar
 *   so the player expands smoothly out of the mini player with a subtle settle.
 * - Lyrics <-> Controls uses paired spatial glide/scale and critically damped
 *   effects fades, never bouncing opacity.
 */
internal object PlayerTransitions {

    const val PLAYER_COLLAPSED_SCALE = 0.88f
    const val PLAYER_ENTER_OFFSET_FRACTION = 0.22f
    const val PLAYER_EXIT_OFFSET_FRACTION = 0.24f
    const val PLAYER_EXIT_MS = 160
    const val PLAYER_COLLAPSED_CORNER_DP = 28f
    const val PLAYER_SCRIM_ALPHA = 0.24f

    const val BACK_SCALE_DELTA = 0.08f
    const val BACK_TRANSLATION_DP = 40f

    const val LYRICS_SCALE = 0.95f
    const val LYRICS_ENTER_OFFSET_FRACTION = 0.06f
    const val LYRICS_EXIT_OFFSET_FRACTION = 0.05f
    const val TWO_PANE_SCALE = 0.97f
    const val TWO_PANE_OFFSET_FRACTION = 0.05f

    /** Bottom-center anchor matching the MiniPlayer resting position. */
    val PlayerExpandOrigin = TransformOrigin(pivotFractionX = 0.5f, pivotFractionY = 0.94f)

    data class BackTransform(
        val scale: Float,
        val translationDp: Float,
        val cornerDp: Float,
    )

    fun backTransform(backProgress: Float, transitionCornerDp: Float = 0f): BackTransform {
        val clamped = backProgress.coerceIn(0f, 1f)
        val backCorner = PLAYER_COLLAPSED_CORNER_DP * clamped
        return BackTransform(
            scale = 1f - BACK_SCALE_DELTA * clamped,
            translationDp = BACK_TRANSLATION_DP * clamped,
            cornerDp = maxOf(backCorner, transitionCornerDp.coerceAtLeast(0f)),
        )
    }

    fun cornerRadiusDp(isVisible: Boolean): Dp =
        if (isVisible) 0.dp else PLAYER_COLLAPSED_CORNER_DP.dp

    @Composable
    fun nowPlayingEnter(animationsEnabled: Boolean): EnterTransition {
        if (!animationsEnabled) return EnterTransition.None
        val offsetSpec: FiniteAnimationSpec<IntOffset> = spatialSpec()
        val scaleSpec: FiniteAnimationSpec<Float> = spatialSpec()
        val alphaSpec: FiniteAnimationSpec<Float> = fastEffectsSpec()
        return slideInVertically(
            animationSpec = offsetSpec,
            initialOffsetY = { height -> (height * PLAYER_ENTER_OFFSET_FRACTION).roundToInt() },
        ) + scaleIn(
            animationSpec = scaleSpec,
            initialScale = PLAYER_COLLAPSED_SCALE,
            transformOrigin = PlayerExpandOrigin,
        ) + fadeIn(animationSpec = alphaSpec)
    }

    @Composable
    fun nowPlayingExit(animationsEnabled: Boolean): ExitTransition {
        if (!animationsEnabled) return ExitTransition.None
        // Deterministic exit avoids the long underdamped spring tail that kept
        // the invisible overlay mounted and blocking touches underneath.
        val exitOffsetSpec = tween<IntOffset>(PLAYER_EXIT_MS, easing = FastOutLinearInEasing)
        val exitFloatSpec = tween<Float>(PLAYER_EXIT_MS, easing = FastOutLinearInEasing)
        return slideOutVertically(
            animationSpec = exitOffsetSpec,
            targetOffsetY = { height -> (height * PLAYER_EXIT_OFFSET_FRACTION).roundToInt() },
        ) + scaleOut(
            animationSpec = exitFloatSpec,
            targetScale = PLAYER_COLLAPSED_SCALE,
            transformOrigin = PlayerExpandOrigin,
        ) + fadeOut(animationSpec = exitFloatSpec)
    }

    fun exitCornerSpec(): FiniteAnimationSpec<Dp> =
        tween(PLAYER_EXIT_MS, easing = FastOutLinearInEasing)

    @Composable
    fun miniPlayerEnter(animationsEnabled: Boolean): EnterTransition {
        if (!animationsEnabled) return EnterTransition.None
        val offsetSpec: FiniteAnimationSpec<IntOffset> = spatialSpec()
        val alphaSpec: FiniteAnimationSpec<Float> = effectsSpec()
        return slideInVertically(
            animationSpec = offsetSpec,
            initialOffsetY = { height -> height },
        ) + fadeIn(animationSpec = alphaSpec)
    }

    @Composable
    fun miniPlayerExit(animationsEnabled: Boolean): ExitTransition {
        if (!animationsEnabled) return ExitTransition.None
        val offsetSpec: FiniteAnimationSpec<IntOffset> = spatialSpec()
        val alphaSpec: FiniteAnimationSpec<Float> = fastEffectsSpec()
        return slideOutVertically(
            animationSpec = offsetSpec,
            targetOffsetY = { height -> height },
        ) + fadeOut(animationSpec = alphaSpec)
    }

    @Composable
    fun lyricsBodyTransform(
        openingLyrics: Boolean,
        animationsEnabled: Boolean,
    ): ContentTransform {
        if (!animationsEnabled) {
            return ContentTransform(
                targetContentEnter = EnterTransition.None,
                initialContentExit = ExitTransition.None,
                sizeTransform = SizeTransform(clip = false),
            )
        }
        val offsetSpec: FiniteAnimationSpec<IntOffset> = spatialSpec()
        val scaleSpec: FiniteAnimationSpec<Float> = spatialSpec()
        val enterAlpha: FiniteAnimationSpec<Float> = effectsSpec()
        val exitAlpha: FiniteAnimationSpec<Float> = fastEffectsSpec()
        val direction = if (openingLyrics) 1 else -1

        val enter = slideInVertically(
            animationSpec = offsetSpec,
            initialOffsetY = { height -> (height * LYRICS_ENTER_OFFSET_FRACTION * direction).roundToInt() },
        ) + scaleIn(
            animationSpec = scaleSpec,
            initialScale = LYRICS_SCALE,
        ) + fadeIn(animationSpec = enterAlpha)

        val exit = slideOutVertically(
            animationSpec = offsetSpec,
            targetOffsetY = { height -> (-height * LYRICS_EXIT_OFFSET_FRACTION * direction).roundToInt() },
        ) + scaleOut(
            animationSpec = scaleSpec,
            targetScale = LYRICS_SCALE,
        ) + fadeOut(animationSpec = exitAlpha)

        return ContentTransform(
            targetContentEnter = enter,
            initialContentExit = exit,
            sizeTransform = SizeTransform(clip = false),
        )
    }

    @Composable
    fun lyricsHeaderTransform(animationsEnabled: Boolean): ContentTransform {
        if (!animationsEnabled) {
            return ContentTransform(
                targetContentEnter = EnterTransition.None,
                initialContentExit = ExitTransition.None,
                sizeTransform = SizeTransform(clip = false),
            )
        }
        val enterAlpha: FiniteAnimationSpec<Float> = effectsSpec()
        val exitAlpha: FiniteAnimationSpec<Float> = fastEffectsSpec()
        return ContentTransform(
            targetContentEnter = fadeIn(animationSpec = enterAlpha),
            initialContentExit = fadeOut(animationSpec = exitAlpha),
            sizeTransform = SizeTransform(clip = false),
        )
    }

    @Composable
    fun twoPanePanelTransform(animationsEnabled: Boolean): ContentTransform {
        if (!animationsEnabled) {
            return ContentTransform(
                targetContentEnter = EnterTransition.None,
                initialContentExit = ExitTransition.None,
                sizeTransform = SizeTransform(clip = false),
            )
        }
        val offsetSpec: FiniteAnimationSpec<IntOffset> = spatialSpec()
        val scaleSpec: FiniteAnimationSpec<Float> = spatialSpec()
        val enterAlpha: FiniteAnimationSpec<Float> = effectsSpec()
        val exitAlpha: FiniteAnimationSpec<Float> = fastEffectsSpec()

        val enter = slideInVertically(
            animationSpec = offsetSpec,
            initialOffsetY = { height -> (height * TWO_PANE_OFFSET_FRACTION).roundToInt() },
        ) + scaleIn(
            animationSpec = scaleSpec,
            initialScale = TWO_PANE_SCALE,
        ) + fadeIn(animationSpec = enterAlpha)

        val exit = slideOutVertically(
            animationSpec = offsetSpec,
            targetOffsetY = { height -> (-height * TWO_PANE_OFFSET_FRACTION).roundToInt() },
        ) + fadeOut(animationSpec = exitAlpha)

        return ContentTransform(
            targetContentEnter = enter,
            initialContentExit = exit,
            sizeTransform = SizeTransform(clip = false),
        )
    }
}
