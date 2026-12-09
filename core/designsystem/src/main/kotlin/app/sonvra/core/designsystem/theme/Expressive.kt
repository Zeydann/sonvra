package app.sonvra.core.designsystem.theme

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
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

    /** Circular top-bar action, the only control size allowed in a header row. */
    val TopBarAction: Dp = 48.dp

    /** One hero action: big, but still fits a compact phone next to a title. */
    val HeroAction: Dp = 132.dp

    /** Transport play/pause pill. Wide enough to read as a primary action. */
    val PlayButtonWidth: Dp = 112.dp
    val PlayButtonHeight: Dp = 72.dp

    /** Previous/next pills that flank the play control. */
    val TransportPillWidth: Dp = 96.dp

    /** Mini player transport. */
    val MiniTransport: Dp = 44.dp
    val MiniPlay: Dp = 56.dp

    /** Home hero carousel card, square and intentionally oversized. */
    val HeroCard: Dp = 300.dp

    /**
     * Hero card edge for a given window height: the full square, or a smaller
     * one on short landscape windows so the carousel never owns the screen.
     */
    fun heroCardSize(windowHeight: Dp): Dp =
        if (windowHeight < 480.dp) (windowHeight * 0.42f).coerceAtLeast(140.dp) else HeroCard

    /** Shelf card widths, shared by every horizontal row on Home. */
    val TrackCardWidth: Dp = 148.dp
    val AlbumCardWidth: Dp = 180.dp

    /** Large mood tile height; width comes from the two-column grid. */
    val MoodTile: Dp = 112.dp

    /** Minimum width for adaptive grid cells (albums, playlists). */
    val GridMinCell: Dp = 152.dp

    /** Inline glyph / small loading indicator inside a row. */
    val Glyph: Dp = 20.dp

    /** Primary transport glyph, larger than row chrome. */
    val GlyphLarge: Dp = 28.dp

    /** Round thumb of the seek bar. */
    val SeekThumb: Dp = 20.dp

    /** Detail-screen artwork (album, artist, playlist header). */
    val DetailArtwork: Dp = 128.dp
}

/** Spacing steps. Features use these instead of one-off dp values. */
object SonvraSpacing {
    val Hairline: Dp = 2.dp
    val ExtraSmall: Dp = 4.dp
    val Small: Dp = 8.dp
    val Medium: Dp = 16.dp
    val Large: Dp = 24.dp
    val ExtraLarge: Dp = 32.dp
}

/** Shape choices, defined once. Hero > card > pressed for deliberate hierarchy. */
object SonvraShapes {
    val Hero: Shape = RoundedCornerShape(28.dp)
    val Card: Shape = RoundedCornerShape(16.dp)
    val Panel: Shape = RoundedCornerShape(28.dp)
    val Small: Shape = RoundedCornerShape(12.dp)
    val Pill: Shape = CircleShape

    /** Artwork tiles: large, soft, never circular. */
    val Artwork: Shape = RoundedCornerShape(28.dp)

    /** Floating surfaces: mini player and navigation bar. */
    val Floating: Shape = RoundedCornerShape(28.dp)

    /** Mood tiles and other large content cards. */
    val Tile: Shape = RoundedCornerShape(28.dp)

    /** Outer/inner shapes for connected horizontal control groups. */
    val Stadium: Shape = RoundedCornerShape(50)
    val GroupOuter: Shape = Stadium
    val GroupInner: Shape = RoundedCornerShape(8.dp)

    /**
     * Sculpted Material 3 Expressive vertical list-group shapes: generous 24dp
     * outer corners with tight 6dp inner seams separated by a 2dp hairline gap.
     */
    val GroupSingle: Shape = RoundedCornerShape(24.dp)
    val GroupTop: Shape = RoundedCornerShape(
        topStart = 24.dp,
        topEnd = 24.dp,
        bottomStart = 6.dp,
        bottomEnd = 6.dp,
    )
    val GroupMiddle: Shape = RoundedCornerShape(6.dp)
    val GroupBottom: Shape = RoundedCornerShape(
        topStart = 6.dp,
        topEnd = 6.dp,
        bottomStart = 24.dp,
        bottomEnd = 24.dp,
    )
}

/** Material component shapes, so dialogs, sheets, chips and menus match the app. */
val SonvraMaterialShapes: Shapes = Shapes(
    RoundedCornerShape(8.dp),
    RoundedCornerShape(12.dp),
    RoundedCornerShape(16.dp),
    RoundedCornerShape(24.dp),
    RoundedCornerShape(28.dp),
    RoundedCornerShape(20.dp),
    RoundedCornerShape(32.dp),
    RoundedCornerShape(36.dp),
)

/** Shape for one item of a connected horizontal control group. */
fun connectedShape(index: Int, count: Int): Shape = when {
    count <= 1 -> SonvraShapes.GroupOuter
    index == 0 || index == count - 1 -> SonvraShapes.GroupOuter
    else -> SonvraShapes.GroupInner
}

/** Shape for one row inside a Material 3 Expressive vertical grouped list. */
fun groupedItemShape(index: Int, count: Int): Shape = when {
    count <= 1 -> SonvraShapes.GroupSingle
    index <= 0 -> SonvraShapes.GroupTop
    index >= count - 1 -> SonvraShapes.GroupBottom
    else -> SonvraShapes.GroupMiddle
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> spatialSpec(): FiniteAnimationSpec<T> = MaterialTheme.motionScheme.defaultSpatialSpec()

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> = MaterialTheme.motionScheme.slowSpatialSpec()

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> effectsSpec(): FiniteAnimationSpec<T> = MaterialTheme.motionScheme.defaultEffectsSpec()

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> = MaterialTheme.motionScheme.fastEffectsSpec()

/**
 * Circle (playing) -> rounded square (paused/pressed) corner morph using the
 * theme's spatial spring. Respects reduced motion through Compose's
 * MotionDurationScale.
 */
@Composable
fun animatedPlayPauseShape(playing: Boolean, size: Dp, pressed: Boolean = false): Shape {
    val radius by animateDpAsState(
        targetValue = if (playing && !pressed) size / 2 else size / 4,
        animationSpec = spatialSpec(),
        label = "playPauseShape",
    )
    return RoundedCornerShape(radius)
}
