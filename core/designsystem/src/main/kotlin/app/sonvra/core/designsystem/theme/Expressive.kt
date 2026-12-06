package app.sonvra.core.designsystem.theme

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * One expressive motion scheme for the whole app: spatial springs for movement
 * and effects springs for colour/opacity. Wired once in [SonvraTheme] so
 * individual screens never pick their own animation specs.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
val SonvraMotionScheme: MotionScheme = MotionScheme.expressive()

/** XS..XL expressive control sizes. Touch targets stay >=48dp via [SonvraSizes.TouchTarget]. */
object SonvraSizes {
    val ExtraSmall: Dp = 32.dp
    val Small: Dp = 40.dp
    val Medium: Dp = 48.dp
    val Large: Dp = 56.dp
    val ExtraLarge: Dp = 64.dp
    val TouchTarget: Dp = 48.dp
}

/** Shape choices, defined once. Hero > card > pressed for deliberate hierarchy. */
object SonvraShapes {
    val Hero: Shape = RoundedCornerShape(28.dp)
    val Card: Shape = RoundedCornerShape(16.dp)
    val Panel: Shape = RoundedCornerShape(24.dp)
    val Small: Shape = RoundedCornerShape(12.dp)
    val Pill: Shape = CircleShape
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> spatialSpec(): FiniteAnimationSpec<T> = MaterialTheme.motionScheme.defaultSpatialSpec()

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> effectsSpec(): FiniteAnimationSpec<T> = MaterialTheme.motionScheme.defaultEffectsSpec()

/**
 * Circle (playing) -> rounded square (paused) corner morph using the theme's
 * spatial spring. Respects reduced motion through Compose's MotionDurationScale.
 */
@Composable
fun animatedPlayPauseShape(playing: Boolean, size: Dp): Shape {
    val radius by animateDpAsState(
        targetValue = if (playing) size / 2 else size / 4,
        animationSpec = spatialSpec(),
        label = "playPauseShape",
    )
    return RoundedCornerShape(radius)
}
