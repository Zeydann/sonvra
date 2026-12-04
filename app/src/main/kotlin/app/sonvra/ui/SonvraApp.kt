package app.sonvra.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.sonvra.R
import app.sonvra.core.data.settings.AppSettings
import app.sonvra.core.data.settings.ThemeMode
import app.sonvra.core.domain.Track
import app.sonvra.core.playback.PlaybackUiState
import app.sonvra.ui.home.HomeScreen
import app.sonvra.ui.library.LibraryScreen
import app.sonvra.ui.player.MiniPlayer
import app.sonvra.ui.player.NowPlayingScreen
import app.sonvra.ui.player.PlaybackActions
import app.sonvra.ui.player.QueueSheet
import app.sonvra.ui.search.SearchScreen
import app.sonvra.ui.settings.SettingsScreen
import kotlinx.coroutines.CancellationException

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalSharedTransitionApi::class,
)
@Composable
fun SonvraApp(
    settings: AppSettings,
    playbackState: PlaybackUiState,
    debugTracks: List<Track>,
    actions: PlaybackActions,
    onThemeModeChange: (ThemeMode) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onAmoledChange: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    var queueVisible by rememberSaveable { mutableStateOf(false) }
    var backProgress by remember { mutableFloatStateOf(0f) }
    var notificationAsked by rememberSaveable { mutableStateOf(false) }

    val notificationPermission = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { /* denied is fine, playback keeps working */ }

    LaunchedEffect(playbackState.isPlaying) {
        if (playbackState.isPlaying && !notificationAsked && Build.VERSION.SDK_INT >= 33) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationAsked = true
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    PredictiveBackHandler(enabled = expanded) { progress ->
        var completed = false
        try {
            progress.collect { backProgress = it.progress }
            completed = true
        } catch (_: CancellationException) {
            // gesture cancelled, keep the player open
        }
        if (completed) expanded = false
        backProgress = 0f
    }

    SharedTransitionLayout {
        AnimatedContent(
            targetState = expanded,
            transitionSpec = {
                (fadeIn(tween(260)) + scaleIn(initialScale = 0.97f, animationSpec = tween(260)))
                    .togetherWith(fadeOut(tween(160)))
            },
            label = "now-playing",
        ) { showPlayer ->
            if (showPlayer) {
                NowPlayingScreen(
                    state = playbackState,
                    actions = actions,
                    backProgress = backProgress,
                    onCollapse = { expanded = false },
                    onOpenQueue = { queueVisible = true },
                    modifier = Modifier.sharedBounds(
                        sharedContentState = rememberSharedContentState(key = "player-surface"),
                        animatedVisibilityScope = this,
                    ),
                )
            } else {
                MainScaffold(
                    settings = settings,
                    playbackState = playbackState,
                    debugTracks = debugTracks,
                    actions = actions,
                    onThemeModeChange = onThemeModeChange,
                    onDynamicColorChange = onDynamicColorChange,
                    onAmoledChange = onAmoledChange,
                    onExpandPlayer = { expanded = true },
                    modifier = Modifier.sharedBounds(
                        sharedContentState = rememberSharedContentState(key = "player-surface"),
                        animatedVisibilityScope = this,
                    ),
                )
            }
        }
    }

    if (queueVisible) {
        QueueSheet(
            state = playbackState,
            actions = actions,
            onDismiss = { queueVisible = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
private fun MainScaffold(
    settings: AppSettings,
    playbackState: PlaybackUiState,
    debugTracks: List<Track>,
    actions: PlaybackActions,
    onThemeModeChange: (ThemeMode) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onAmoledChange: (Boolean) -> Unit,
    onExpandPlayer: () -> Unit,
    modifier: Modifier,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination

    NavigationSuiteScaffold(
        navigationSuiteItems = {
            TopLevelDestination.entries.forEach { destination ->
                item(
                    selected = currentDestination?.hierarchy
                        ?.any { it.hasRoute(destination.route::class) } == true,
                    onClick = {
                        navController.navigate(destination.route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    icon = {
                        Icon(
                            imageVector = destination.icon,
                            contentDescription = null,
                        )
                    },
                    label = { Text(stringResource(destination.labelRes)) },
                )
            }
        },
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            NavHost(
                navController = navController,
                startDestination = HomeRoute,
                modifier = Modifier.weight(1f),
            ) {
                composable<HomeRoute> {
                    HomeScreen(
                        onOpenSettings = { navController.navigate(SettingsRoute) },
                        debugTracks = debugTracks,
                        onPlayTrack = { tracks, index -> actions.onPlayTracks(tracks, index) },
                    )
                }
                composable<SearchRoute> {
                    SearchScreen(onOpenSettings = { navController.navigate(SettingsRoute) })
                }
                composable<LibraryRoute> {
                    LibraryScreen()
                }
                composable<SettingsRoute> {
                    SettingsScreen(
                        settings = settings,
                        onThemeModeChange = onThemeModeChange,
                        onDynamicColorChange = onDynamicColorChange,
                        onAmoledChange = onAmoledChange,
                    )
                }
            }
            if (playbackState.current != null) {
                MiniPlayer(
                    state = playbackState,
                    actions = actions,
                    onExpand = onExpandPlayer,
                    modifier = modifier,
                )
            }
        }
    }
}
