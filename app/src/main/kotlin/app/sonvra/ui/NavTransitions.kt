package app.sonvra.ui

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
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
 * - Top-level tab switches (Home, Search, Library, Settings — including back
 *   gestures returning from a tab to Home) use a crisp crossfade with no slide.
 * - Hierarchical drill-down (albums, artists, playlists, sources, import) uses
 *   symmetric Shared Axis X tweens that scrub cleanly with predictive back.
 */
internal object NavTransitions {

    private const val TAB_ENTER_MS = 180
    private const val TAB_EXIT_MS = 140
    private const val DETAIL_SLIDE_MS = 260
    private const val DETAIL_FADE_IN_MS = 210
    private const val DETAIL_FADE_OUT_MS = 160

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

    fun AnimatedContentTransitionScope<NavBackStackEntry>.enter(
        animationsEnabled: Boolean,
    ): EnterTransition {
        if (!animationsEnabled) return EnterTransition.None
        return when (classify(initialState.destination, targetState.destination)) {
            Kind.TOP_LEVEL -> fadeIn(
                animationSpec = tween(TAB_ENTER_MS, easing = FastOutSlowInEasing),
            )
            Kind.HIERARCHICAL -> slideInHorizontally(
                animationSpec = tween(DETAIL_SLIDE_MS, easing = FastOutSlowInEasing),
                initialOffsetX = { width -> width / 5 },
            ) + fadeIn(
                animationSpec = tween(DETAIL_FADE_IN_MS, easing = FastOutSlowInEasing),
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
                animationSpec = tween(DETAIL_SLIDE_MS, easing = FastOutSlowInEasing),
                targetOffsetX = { width -> -width / 6 },
            ) + fadeOut(
                animationSpec = tween(DETAIL_FADE_OUT_MS, easing = FastOutSlowInEasing),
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
                animationSpec = tween(DETAIL_SLIDE_MS, easing = FastOutSlowInEasing),
                initialOffsetX = { width -> -width / 6 },
            ) + fadeIn(
                animationSpec = tween(DETAIL_FADE_IN_MS, easing = FastOutSlowInEasing),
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
                animationSpec = tween(DETAIL_SLIDE_MS, easing = FastOutSlowInEasing),
                targetOffsetX = { width -> width / 5 },
            ) + fadeOut(
                animationSpec = tween(DETAIL_FADE_OUT_MS, easing = FastOutSlowInEasing),
            )
        }
    }
}
