package app.sonvra.ui

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import kotlin.reflect.KClass

/**
 * Consistent Material 3 navigation transitions:
 * - Top-level tab switches (Home, Search, Library, Settings) via the bottom
 *   bar / rail use a crisp crossfade with no slide.
 * - Hierarchical forward / back navigation uses opaque horizontal parallax
 *   slides (zero transparent bleed-through).
 * - Predictive back gestures (`predictivePopEnter` / `predictivePopExit`)
 *   explicitly override Navigation Compose 2.10's default scale-down card box
 *   with a clean, 100% opaque finger-tracked page slide matching the swipe edge.
 */
internal object NavTransitions {

    private const val TAB_ENTER_MS = 160
    private const val TAB_EXIT_MS = 120
    private const val PAGE_SLIDE_MS = 260
    private const val PREDICTIVE_SLIDE_MS = 260

    /** Matches `BackEvent.EDGE_RIGHT` (swipe starting on the right edge, moving left). */
    internal const val SWIPE_EDGE_RIGHT = 1

    private val topLevelRoutes: Set<KClass<*>> = setOf(
        HomeRoute::class,
        SearchRoute::class,
        LibraryRoute::class,
        SettingsRoute::class,
    )

    internal enum class Kind { TOP_LEVEL, HIERARCHICAL }

    fun classify(initial: NavDestination?, target: NavDestination?): Kind =
        if (isTopLevel(initial) && isTopLevel(target)) Kind.TOP_LEVEL else Kind.HIERARCHICAL

    fun isTopLevel(destination: NavDestination?): Boolean =
        destination != null && topLevelRoutes.any { destination.hasRoute(it) }

    fun isTopLevelRoute(routeClass: KClass<*>): Boolean = routeClass in topLevelRoutes

    /**
     * Direction multiplier for predictive back slides:
     * - Left edge swipe (`0`, dragging right): outgoing moves `+width` (right).
     * - Right edge swipe (`1`, dragging left): outgoing moves `-width` (left).
     */
    internal fun predictiveExitDirection(swipeEdge: Int): Int =
        if (swipeEdge == SWIPE_EDGE_RIGHT) -1 else 1

    fun AnimatedContentTransitionScope<NavBackStackEntry>.enter(
        animationsEnabled: Boolean,
    ): EnterTransition {
        if (!animationsEnabled) return EnterTransition.None
        return when (classify(initialState.destination, targetState.destination)) {
            Kind.TOP_LEVEL -> fadeIn(
                animationSpec = tween(TAB_ENTER_MS, easing = FastOutSlowInEasing),
            )
            Kind.HIERARCHICAL -> slideInHorizontally(
                animationSpec = tween(PAGE_SLIDE_MS, easing = FastOutSlowInEasing),
                initialOffsetX = { width -> width },
            )
        }
    }

    fun AnimatedContentTransitionScope<NavBackStackEntry>.exit(
        animationsEnabled: Boolean,
    ): ExitTransition {
        if (!animationsEnabled) return ExitTransition.None
        return when (classify(initialState.destination, targetState.destination)) {
            Kind.TOP_LEVEL -> fadeOut(
                animationSpec = tween(TAB_EXIT_MS, easing = FastOutSlowInEasing),
            )
            Kind.HIERARCHICAL -> slideOutHorizontally(
                animationSpec = tween(PAGE_SLIDE_MS, easing = FastOutSlowInEasing),
                targetOffsetX = { width -> -width / 4 },
            )
        }
    }

    fun AnimatedContentTransitionScope<NavBackStackEntry>.popEnter(
        animationsEnabled: Boolean,
    ): EnterTransition {
        if (!animationsEnabled) return EnterTransition.None
        return when (classify(initialState.destination, targetState.destination)) {
            Kind.TOP_LEVEL -> fadeIn(
                animationSpec = tween(TAB_ENTER_MS, easing = FastOutSlowInEasing),
            )
            Kind.HIERARCHICAL -> slideInHorizontally(
                animationSpec = tween(PAGE_SLIDE_MS, easing = FastOutSlowInEasing),
                initialOffsetX = { width -> -width / 4 },
            )
        }
    }

    fun AnimatedContentTransitionScope<NavBackStackEntry>.popExit(
        animationsEnabled: Boolean,
    ): ExitTransition {
        if (!animationsEnabled) return ExitTransition.None
        return when (classify(initialState.destination, targetState.destination)) {
            Kind.TOP_LEVEL -> fadeOut(
                animationSpec = tween(TAB_EXIT_MS, easing = FastOutSlowInEasing),
            )
            Kind.HIERARCHICAL -> slideOutHorizontally(
                animationSpec = tween(PAGE_SLIDE_MS, easing = FastOutSlowInEasing),
                targetOffsetX = { width -> width },
            )
        }
    }

    /**
     * Finger-tracked predictive back enter: incoming opaque page glides in
     * gently from behind without crossfade double-exposure or shrinking boxes.
     */
    fun AnimatedContentTransitionScope<NavBackStackEntry>.predictivePopEnter(
        swipeEdge: Int,
        animationsEnabled: Boolean,
    ): EnterTransition {
        if (!animationsEnabled) return EnterTransition.None
        val direction = predictiveExitDirection(swipeEdge)
        return slideInHorizontally(
            animationSpec = tween(PREDICTIVE_SLIDE_MS, easing = LinearEasing),
            initialOffsetX = { width -> -direction * (width / 4) },
        )
    }

    /**
     * Finger-tracked predictive back exit: outgoing opaque page slides cleanly
     * in the direction of the gesture, keeping 100% opacity so underlying
     * content never bleeds through.
     */
    fun AnimatedContentTransitionScope<NavBackStackEntry>.predictivePopExit(
        swipeEdge: Int,
        animationsEnabled: Boolean,
    ): ExitTransition {
        if (!animationsEnabled) return ExitTransition.None
        val direction = predictiveExitDirection(swipeEdge)
        return slideOutHorizontally(
            animationSpec = tween(PREDICTIVE_SLIDE_MS, easing = LinearEasing),
            targetOffsetX = { width -> direction * width },
        )
    }
}
