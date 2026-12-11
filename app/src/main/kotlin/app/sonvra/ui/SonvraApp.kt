package app.sonvra.ui

import android.Manifest
import android.animation.ValueAnimator
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import app.sonvra.R
import app.sonvra.core.data.settings.AppSettings
import app.sonvra.core.data.settings.ThemeMode
import app.sonvra.core.domain.DeletedPlaylist
import app.sonvra.core.domain.Playlist
import app.sonvra.core.domain.Track
import app.sonvra.core.domain.UpdateState
import app.sonvra.core.playback.PlaybackUiState
import app.sonvra.ui.home.HomeScreen
import app.sonvra.ui.home.HomeViewModel
import app.sonvra.ui.home.RemoteAlbumScreen
import app.sonvra.ui.home.RemoteAlbumViewModel
import app.sonvra.ui.imports.YouTubeImportScreen
import app.sonvra.ui.imports.YouTubeImportViewModel
import app.sonvra.ui.library.AddToPlaylistSheet
import app.sonvra.ui.library.AlbumDetailScreen
import app.sonvra.ui.library.ArtistDetailScreen
import app.sonvra.ui.library.ExternalSearchSeed
import app.sonvra.ui.library.LibraryScreen
import app.sonvra.ui.library.LibraryUiState
import app.sonvra.ui.library.LibraryViewModel
import app.sonvra.ui.library.PlaylistDetailScreen
import app.sonvra.ui.library.PlaylistDetailUiState
import app.sonvra.ui.library.PlaylistViewModel
import app.sonvra.ui.library.SearchUiState
import app.sonvra.core.designsystem.theme.effectsSpec
import app.sonvra.core.designsystem.theme.fastEffectsSpec
import app.sonvra.core.designsystem.theme.spatialSpec
import app.sonvra.ui.player.MiniPlayer
import app.sonvra.ui.player.LyricsUiState
import app.sonvra.ui.player.NowPlayingScreen
import app.sonvra.ui.player.PlaybackActions
import app.sonvra.ui.player.PlayerTransitions
import app.sonvra.ui.player.StatsForNerdsSheet
import app.sonvra.ui.player.playbackIssueText
import app.sonvra.ui.sources.BrowseViewModel
import app.sonvra.ui.sources.SourceBrowseScreen
import app.sonvra.ui.sources.SourcesScreen
import app.sonvra.ui.sources.SourcesViewModel
import app.sonvra.core.domain.BrowseKind
import app.sonvra.core.domain.ImportSource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import app.sonvra.ui.downloads.DownloadActions
import app.sonvra.ui.downloads.DownloadsUiState
import app.sonvra.ui.player.QueueSheet
import app.sonvra.ui.search.SearchScreen
import app.sonvra.ui.settings.EqualizerScreen
import app.sonvra.ui.settings.SettingsScreen
import app.sonvra.ui.settings.YouTubeAccountViewModel
import app.sonvra.ui.settings.YouTubeLoginActivity
import app.sonvra.ui.NavTransitions.enter
import app.sonvra.ui.NavTransitions.exit
import app.sonvra.ui.NavTransitions.popEnter
import app.sonvra.ui.NavTransitions.popExit
import app.sonvra.ui.NavTransitions.predictivePopEnter
import app.sonvra.ui.NavTransitions.predictivePopExit
import kotlinx.coroutines.CancellationException

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SonvraApp(
    settings: AppSettings,
    playbackState: PlaybackUiState,
    progress: kotlinx.coroutines.flow.StateFlow<app.sonvra.core.playback.PlaybackProgress>,
    debugTracks: List<Track>,
    actions: PlaybackActions,
    libraryViewModel: LibraryViewModel,
    playlistViewModel: PlaylistViewModel,
    onThemeModeChange: (ThemeMode) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onAmoledChange: (Boolean) -> Unit,
    onFetchLyricsOnlineChange: (Boolean) -> Unit,
    onKeepScreenOnInLyricsChange: (Boolean) -> Unit = {},
    onYtMusicEnabledChange: (Boolean) -> Unit,
    onYtNoticeSeen: () -> Unit,
    onClearLyricsCache: () -> Unit,
    onWifiQualityChange: (app.sonvra.core.domain.QualityLevel) -> Unit,
    onMobileQualityChange: (app.sonvra.core.domain.QualityLevel) -> Unit,
    onDownloadQualityChange: (app.sonvra.core.domain.QualityLevel) -> Unit,
    onDownloadWifiOnlyChange: (Boolean) -> Unit,
    onYoutubeDownloadsAllowedChange: (Boolean) -> Unit,
    onClearDownloads: () -> Unit,
    onYtDownloadsNoticeSeen: () -> Unit,
    downloads: DownloadsUiState,
    downloadActions: DownloadActions,
    lyricsState: LyricsUiState,
    onRequestLyrics: (Track) -> Unit,
    onRetryLyrics: (Track) -> Unit,
    updateState: UpdateState = UpdateState(),
    onCheckForUpdatesChange: (Boolean) -> Unit = {},
    onCheckForUpdatesNow: () -> Unit = {},
    onDismissUpdate: () -> Unit = {},
    onSkipUpdateVersion: (String) -> Unit = {},
    onSimulateUpdate: (() -> Unit)? = null,
    equalizerSupported: Boolean? = null,
    onEqualizerEnabledChange: (Boolean) -> Unit = {},
    onEqualizerPresetChange: (app.sonvra.core.domain.EqualizerPreset) -> Unit = {},
    onEqualizerBandChange: (Int, Float) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    var queueVisible by rememberSaveable { mutableStateOf(false) }
    var statsVisible by rememberSaveable { mutableStateOf(false) }
    var addToPlaylistTracks by remember { mutableStateOf<List<Track>?>(null) }
    var backProgress by remember { mutableFloatStateOf(0f) }
    var notificationAsked by rememberSaveable { mutableStateOf(false) }

    val libraryState by libraryViewModel.state.collectAsStateWithLifecycle()
    val searchState by libraryViewModel.searchState.collectAsStateWithLifecycle()
    val searchQuerySeed by libraryViewModel.searchQuerySeed.collectAsStateWithLifecycle()
    val playlists by playlistViewModel.playlists.collectAsStateWithLifecycle()
    val recentlyDeleted by playlistViewModel.recentlyDeleted.collectAsStateWithLifecycle()

    val notificationPermission = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { /* denied is fine, playback keeps working */ }

    val audioPermission = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { libraryViewModel.refreshPermission() }

    val requestAudioPermission: () -> Unit = {
        audioPermission.launch(LibraryViewModel.AUDIO_PERMISSION)
    }

    val openAppSettings: () -> Unit = {
        context.startActivity(
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null),
            ),
        )
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        libraryViewModel.refreshPermission()
    }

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

    val playerAnimations = remember { ValueAnimator.areAnimatorsEnabled() }
    Box(modifier = Modifier.fillMaxSize()) {
        MainScaffold(
            settings = settings,
            playbackState = playbackState,
            progress = progress,
            debugTracks = debugTracks,
            actions = actions,
            libraryViewModel = libraryViewModel,
            playlistViewModel = playlistViewModel,
            libraryState = libraryState,
            searchState = searchState,
            searchQuerySeed = searchQuerySeed,
            playlists = playlists,
            recentlyDeleted = recentlyDeleted,
            onThemeModeChange = onThemeModeChange,
            onDynamicColorChange = onDynamicColorChange,
            onAmoledChange = onAmoledChange,
            onFetchLyricsOnlineChange = onFetchLyricsOnlineChange,
            onKeepScreenOnInLyricsChange = onKeepScreenOnInLyricsChange,
            onYtMusicEnabledChange = onYtMusicEnabledChange,
            onClearLyricsCache = onClearLyricsCache,
            onWifiQualityChange = onWifiQualityChange,
            onMobileQualityChange = onMobileQualityChange,
            onDownloadQualityChange = onDownloadQualityChange,
            onDownloadWifiOnlyChange = onDownloadWifiOnlyChange,
            onYoutubeDownloadsAllowedChange = onYoutubeDownloadsAllowedChange,
            onClearDownloads = onClearDownloads,
            downloads = downloads,
            downloadActions = downloadActions,
            onRequestPermission = requestAudioPermission,
            onOpenAppSettings = openAppSettings,
            onExpandPlayer = { expanded = true },
            onAddToPlaylist = { track -> addToPlaylistTracks = listOf(track) },
            updateState = updateState,
            onCheckForUpdatesChange = onCheckForUpdatesChange,
            onCheckForUpdatesNow = onCheckForUpdatesNow,
            onDismissUpdate = onDismissUpdate,
            onSkipUpdateVersion = onSkipUpdateVersion,
            onSimulateUpdate = onSimulateUpdate,
            equalizerSupported = equalizerSupported,
            onEqualizerEnabledChange = onEqualizerEnabledChange,
            onEqualizerPresetChange = onEqualizerPresetChange,
            onEqualizerBandChange = onEqualizerBandChange,
        )

        AnimatedVisibility(
            visible = expanded && playerAnimations,
            enter = fadeIn(animationSpec = effectsSpec()),
            exit = fadeOut(animationSpec = fastEffectsSpec()),
            label = "now-playing-scrim",
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        MaterialTheme.colorScheme.scrim.copy(
                            alpha = PlayerTransitions.PLAYER_SCRIM_ALPHA,
                        ),
                    ),
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = PlayerTransitions.nowPlayingEnter(playerAnimations),
            exit = PlayerTransitions.nowPlayingExit(playerAnimations),
            label = "now-playing",
        ) {
            val enterCornerSpec: FiniteAnimationSpec<androidx.compose.ui.unit.Dp> = spatialSpec()
            val exitCornerSpec: FiniteAnimationSpec<androidx.compose.ui.unit.Dp> =
                PlayerTransitions.exitCornerSpec()
            val transitionCorner by transition.animateDp(
                transitionSpec = {
                    if (targetState == EnterExitState.Visible) enterCornerSpec else exitCornerSpec
                },
                label = "now-playing-corner",
            ) { state ->
                PlayerTransitions.cornerRadiusDp(isVisible = state == EnterExitState.Visible)
            }
            // Registered inside the overlay after MainScaffold/NavHost so expanding the
            // player always places its back handler on top of the dispatcher stack:
            // one back gesture collapses the player while preserving the active route.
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
            NowPlayingScreen(
                state = playbackState,
                progress = progress,
                actions = actions,
                lyricsState = lyricsState,
                downloads = downloadActions,
                keepScreenOnInLyrics = settings.keepScreenOnInLyrics,
                onKeepScreenOnInLyricsChange = onKeepScreenOnInLyricsChange,
                backProgress = backProgress,
                transitionCornerRadius = if (playerAnimations) transitionCorner else 0.dp,
                interactive = expanded,
                onCollapse = { expanded = false },
                onOpenQueue = { queueVisible = true },
                onOpenStats = { statsVisible = true },
                onAddToPlaylist = { track -> addToPlaylistTracks = listOf(track) },
                onRequestLyrics = onRequestLyrics,
                onRetryLyrics = onRetryLyrics,
            )
        }
    }

    if (statsVisible) {
        StatsForNerdsSheet(
            stats = playbackState.stats,
            onDismiss = { statsVisible = false },
        )
    }

    if (queueVisible) {
        QueueSheet(
            state = playbackState,
            actions = actions,
            onDismiss = { queueVisible = false },
        )
    }

    addToPlaylistTracks?.let { tracks ->
        AddToPlaylistSheet(
            tracks = tracks,
            playlists = playlists,
            onDismiss = { addToPlaylistTracks = null },
            onAdd = playlistViewModel::addTracks,
            onCreate = playlistViewModel::createAndAdd,
        )
    }

    if (!settings.ytNoticeSeen && settings.ytMusicEnabled) {
        YoutubeMusicNoticeDialog(onDismiss = onYtNoticeSeen)
    }

    // Only one warning at a time: the YouTube Music notice owns the screen
    // until the user dismisses it.
    if (settings.youtubeDownloadsAllowed && settings.ytNoticeSeen && !settings.ytDownloadsNoticeSeen) {
        YoutubeDownloadsNoticeDialog(onDismiss = onYtDownloadsNoticeSeen)
    }
}

@Composable
private fun YoutubeMusicNoticeDialog(onDismiss: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.yt_notice_title)) },
        text = { Text(stringResource(R.string.yt_notice_body)) },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.yt_notice_dismiss))
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    uriHandler.openUri(README_URL)
                    onDismiss()
                },
            ) {
                Text(stringResource(R.string.yt_notice_read_more))
            }
        },
    )
}

private const val README_URL = "https://github.com/Zeydann/sonvra#youtube-music-unofficial"

@Composable
private fun YoutubeDownloadsNoticeDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.yt_downloads_notice_title)) },
        text = { Text(stringResource(R.string.yt_downloads_notice_body)) },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.yt_downloads_notice_dismiss))
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainScaffold(
    settings: AppSettings,
    playbackState: PlaybackUiState,
    progress: kotlinx.coroutines.flow.StateFlow<app.sonvra.core.playback.PlaybackProgress>,
    debugTracks: List<Track>,
    actions: PlaybackActions,
    libraryViewModel: LibraryViewModel,
    playlistViewModel: PlaylistViewModel,
    libraryState: LibraryUiState,
    searchState: SearchUiState,
    searchQuerySeed: ExternalSearchSeed,
    playlists: List<Playlist>,
    recentlyDeleted: DeletedPlaylist?,
    onThemeModeChange: (ThemeMode) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onAmoledChange: (Boolean) -> Unit,
    onFetchLyricsOnlineChange: (Boolean) -> Unit,
    onKeepScreenOnInLyricsChange: (Boolean) -> Unit = {},
    onYtMusicEnabledChange: (Boolean) -> Unit,
    onClearLyricsCache: () -> Unit,
    onWifiQualityChange: (app.sonvra.core.domain.QualityLevel) -> Unit,
    onMobileQualityChange: (app.sonvra.core.domain.QualityLevel) -> Unit,
    onDownloadQualityChange: (app.sonvra.core.domain.QualityLevel) -> Unit,
    onDownloadWifiOnlyChange: (Boolean) -> Unit,
    onYoutubeDownloadsAllowedChange: (Boolean) -> Unit,
    onClearDownloads: () -> Unit,
    downloads: DownloadsUiState,
    downloadActions: DownloadActions,
    onRequestPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onExpandPlayer: () -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    updateState: UpdateState = UpdateState(),
    onCheckForUpdatesChange: (Boolean) -> Unit = {},
    onCheckForUpdatesNow: () -> Unit = {},
    onDismissUpdate: () -> Unit = {},
    onSkipUpdateVersion: (String) -> Unit = {},
    onSimulateUpdate: (() -> Unit)? = null,
    equalizerSupported: Boolean? = null,
    onEqualizerEnabledChange: (Boolean) -> Unit = {},
    onEqualizerPresetChange: (app.sonvra.core.domain.EqualizerPreset) -> Unit = {},
    onEqualizerBandChange: (Int, Float) -> Unit = { _, _ -> },
) {
    val navController = rememberNavController()
    val context = LocalContext.current
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val snackbarHostState = remember { SnackbarHostState() }
    val issue = playbackState.issue
    val issueText = issue?.let { playbackIssueText(it) }
    val retryLabel = stringResource(R.string.playback_retry)
    LaunchedEffect(issue) {
        if (issueText == null) return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            message = issueText,
            actionLabel = if (issue.retryable) retryLabel else null,
        )
        if (result == SnackbarResult.ActionPerformed) {
            actions.onRetryPlayback()
        } else {
            actions.onDismissIssue()
        }
    }

    val navItems = TopLevelDestination.entries.map { destination ->
        SonvraNavItem(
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
            icon = destination.icon,
            labelRes = destination.labelRes,
        )
    }

    SonvraNavigationScaffold(items = navItems) { padding ->
        val playerVisible = playbackState.current != null || playbackState.loading
        val navAnimations = remember { ValueAnimator.areAnimatorsEnabled() }
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            NavHost(
                navController = navController,
                startDestination = HomeRoute,
                modifier = Modifier.fillMaxSize(),
                enterTransition = { enter(navAnimations) },
                exitTransition = { exit(navAnimations) },
                popEnterTransition = { popEnter(navAnimations) },
                popExitTransition = { popExit(navAnimations) },
                predictivePopEnterTransition = { edge -> predictivePopEnter(edge, navAnimations) },
                predictivePopExitTransition = { edge -> predictivePopExit(edge, navAnimations) },
            ) {
                composable<HomeRoute> {
                    NavPage {
                    val homeViewModel: HomeViewModel = hiltViewModel()
                    val homeFeed by homeViewModel.feed.collectAsStateWithLifecycle()
                    val homeRefreshing by homeViewModel.isRefreshing.collectAsStateWithLifecycle()
                    val homeFailed by homeViewModel.refreshFailed.collectAsStateWithLifecycle()
                    LaunchedEffect(Unit) { homeViewModel.onShown() }
                    HomeScreen(
                        feed = homeFeed,
                        isRefreshing = homeRefreshing,
                        refreshFailed = homeFailed,
                        library = libraryState,
                        debugTracks = debugTracks,
                        onRequestPermission = onRequestPermission,
                        onOpenAppSettings = onOpenAppSettings,
                        onRefresh = homeViewModel::refresh,
                        onPlayTracks = actions.onPlayTracks,
                        onAddToPlaylist = onAddToPlaylist,
                        onToggleFavorite = libraryViewModel::toggleFavorite,
                        onOpenAlbum = { album ->
                            navController.navigate(
                                RemoteAlbumRoute(album.sourceId, album.id),
                            )
                        },
                        onOpenMoodQuery = { query ->
                            libraryViewModel.seedSearchQuery(query)
                            navController.navigate(SearchRoute) { launchSingleTop = true }
                        },
                        onShowAll = {
                            libraryViewModel.seedSearchQuery("")
                            navController.navigate(SearchRoute) { launchSingleTop = true }
                        },
                        updateState = updateState,
                        onDismissUpdate = onDismissUpdate,
                        onSkipUpdateVersion = onSkipUpdateVersion,
                    )
                    }
                }
                composable<SearchRoute> {
                    NavPage {
                    SearchScreen(
                        state = searchState,
                        externalQuerySeed = searchQuerySeed,
                        loadingTrack = playbackState.loadingTrack,
                        permissionGranted = libraryState.permissionGranted,
                        onQueryChange = libraryViewModel::onSearchQueryChange,
                        onPlayTracks = actions.onPlayTracks,
                        onToggleFavorite = libraryViewModel::toggleFavorite,
                        onOpenAlbum = { album ->
                            navController.navigate(AlbumDetailRoute(album.id))
                        },
                        onOpenArtist = { artist ->
                            navController.navigate(ArtistDetailRoute(artist.name))
                        },
                        onAddToPlaylist = onAddToPlaylist,
                        downloads = downloadActions,
                    )
                    }
                }
                composable<LibraryRoute> {
                    NavPage {
                    val ytMusicPlaylists by playlistViewModel.ytMusicPlaylists
                        .collectAsStateWithLifecycle()
                    val webLoginFromLibrary = rememberLauncherForActivityResult(
                        ActivityResultContracts.StartActivityForResult(),
                    ) { playlistViewModel.onWebSignedIn() }
                    LibraryScreen(
                        state = libraryState,
                        playlists = playlists,
                        recentlyDeleted = recentlyDeleted,
                        onRequestPermission = onRequestPermission,
                        onOpenAppSettings = onOpenAppSettings,
                        onRefresh = libraryViewModel::refresh,
                        onPlayTracks = actions.onPlayTracks,
                        onToggleFavorite = libraryViewModel::toggleFavorite,
                        onAddToPlaylist = onAddToPlaylist,
                        onOpenAlbum = { album ->
                            navController.navigate(AlbumDetailRoute(album.id))
                        },
                        onOpenArtist = { artist ->
                            navController.navigate(ArtistDetailRoute(artist.name))
                        },
                        onSortFieldChange = libraryViewModel::setSortField,
                        onToggleSortDirection = libraryViewModel::toggleSortDirection,
                        onFilterChange = libraryViewModel::setFilter,
                        onOpenPlaylist = { playlist ->
                            navController.navigate(PlaylistDetailRoute(playlist.id))
                        },
                        onCreatePlaylist = playlistViewModel::create,
                        onRenamePlaylist = { playlist, name ->
                            playlistViewModel.rename(playlist.id, name)
                        },
                        onDeletePlaylist = { playlist ->
                            playlistViewModel.delete(playlist.id)
                        },
                        onUndoDeletePlaylist = playlistViewModel::undoDelete,
                        onDismissUndoDelete = playlistViewModel::dismissUndo,
                        onImportPlaylists = { navController.navigate(YouTubeImportRoute()) },
                        downloads = downloads,
                        downloadActions = downloadActions,
                        currentTrack = playbackState.current,
                        ytMusicPlaylists = ytMusicPlaylists,
                        onLoadYtMusicPlaylists = {
                            playlistViewModel.loadYouTubeMusicPlaylists(force = false)
                        },
                        onRefreshYtMusicPlaylists = {
                            playlistViewModel.loadYouTubeMusicPlaylists(force = true)
                        },
                        onImportYtMusicPlaylist = { summary ->
                            navController.navigate(
                                YouTubeImportRoute(
                                    playlistId = summary.id,
                                    importSource = ImportSource.YOUTUBE_MUSIC_WEB.name,
                                ),
                            )
                        },
                        onSignInYtMusic = {
                            webLoginFromLibrary.launch(
                                Intent(context, YouTubeLoginActivity::class.java),
                            )
                        },
                    )
                    }
                }
                composable<AlbumDetailRoute> { entry ->
                    NavPage {
                    val route = entry.toRoute<AlbumDetailRoute>()
                    val album = libraryState.albums.firstOrNull { it.id == route.albumId }
                    val tracks by remember(route.albumId) {
                        libraryViewModel.albumTracks(route.albumId)
                    }.collectAsStateWithLifecycle(initialValue = emptyList())
                    AlbumDetailScreen(
                        album = album,
                        tracks = tracks,
                        onBack = { navController.popBackStack() },
                        onPlayTracks = actions.onPlayTracks,
                        onToggleFavorite = libraryViewModel::toggleFavorite,
                        onAddToPlaylist = onAddToPlaylist,
                        downloads = downloadActions,
                    )
                    }
                }
                composable<RemoteAlbumRoute> { entry ->
                    NavPage {
                    val route = entry.toRoute<RemoteAlbumRoute>()
                    val remoteAlbumViewModel: RemoteAlbumViewModel = hiltViewModel()
                    val remoteAlbumState by remoteAlbumViewModel.state
                        .collectAsStateWithLifecycle()
                    LaunchedEffect(route.sourceId, route.albumId) {
                        remoteAlbumViewModel.load(route.sourceId, route.albumId)
                    }
                    RemoteAlbumScreen(
                        state = remoteAlbumState,
                        onBack = { navController.popBackStack() },
                        onRetry = { remoteAlbumViewModel.load(route.sourceId, route.albumId) },
                        onPlayTracks = actions.onPlayTracks,
                        onAddToPlaylist = onAddToPlaylist,
                        downloads = downloadActions,
                    )
                    }
                }
                composable<ArtistDetailRoute> { entry ->
                    NavPage {
                    val route = entry.toRoute<ArtistDetailRoute>()
                    val artist = libraryState.artists.firstOrNull { it.name == route.artistName }
                    val tracks by remember(route.artistName) {
                        libraryViewModel.artistTracks(route.artistName)
                    }.collectAsStateWithLifecycle(initialValue = emptyList())
                    ArtistDetailScreen(
                        artist = artist,
                        tracks = tracks,
                        onBack = { navController.popBackStack() },
                        onPlayTracks = actions.onPlayTracks,
                        onToggleFavorite = libraryViewModel::toggleFavorite,
                        onAddToPlaylist = onAddToPlaylist,
                        downloads = downloadActions,
                    )
                    }
                }
                composable<PlaylistDetailRoute> { entry ->
                    NavPage {
                    val route = entry.toRoute<PlaylistDetailRoute>()
                    val detail by remember(route.playlistId) {
                        playlistViewModel.detail(route.playlistId)
                    }.collectAsStateWithLifecycle(initialValue = PlaylistDetailUiState())
                    PlaylistDetailScreen(
                        state = detail,
                        onBack = { navController.popBackStack() },
                        onRename = { name -> playlistViewModel.rename(route.playlistId, name) },
                        onDelete = {
                            playlistViewModel.delete(route.playlistId)
                            navController.popBackStack()
                        },
                        onPlayTracks = actions.onPlayTracks,
                        onShuffle = { shuffled -> actions.onPlayTracks(shuffled, 0) },
                        onAddToQueue = actions.onAddToQueue,
                        onRemoveEntry = playlistViewModel::removeEntry,
                        onMoveEntry = { from, to ->
                            playlistViewModel.moveEntry(route.playlistId, from, to)
                        },
                        onAddEntryToQueue = { track -> actions.onAddToQueue(listOf(track)) },
                        onResync = { mode ->
                            detail.playlist?.remote?.let { remote ->
                                playlistViewModel.resync(
                                    playlistId = route.playlistId,
                                    remoteSource = remote.source,
                                    remotePlaylistId = remote.remotePlaylistId,
                                    mode = mode,
                                )
                            }
                        },
                        onDismissResync = playlistViewModel::dismissResync,
                        downloads = downloadActions,
                    )
                    }
                }
                composable<SettingsRoute> {
                    NavPage {
                    val youtubeAccountViewModel: YouTubeAccountViewModel = hiltViewModel()
                    val accountState by youtubeAccountViewModel.state.collectAsStateWithLifecycle()
                    val webSessionState by youtubeAccountViewModel.webSessionState
                        .collectAsStateWithLifecycle()
                    val webLogin = rememberLauncherForActivityResult(
                        ActivityResultContracts.StartActivityForResult(),
                    ) { youtubeAccountViewModel.onWebSignedIn() }
                    LaunchedEffect(Unit) { youtubeAccountViewModel.onShown() }
                    SettingsScreen(
                        settings = settings,
                        onThemeModeChange = onThemeModeChange,
                        onDynamicColorChange = onDynamicColorChange,
                        onAmoledChange = onAmoledChange,
                        onFetchLyricsOnlineChange = onFetchLyricsOnlineChange,
            onKeepScreenOnInLyricsChange = onKeepScreenOnInLyricsChange,
                        onYtMusicEnabledChange = onYtMusicEnabledChange,
                        onClearLyricsCache = onClearLyricsCache,
                        onOpenSources = { navController.navigate(SourcesRoute) },
                        onWifiQualityChange = onWifiQualityChange,
                        onMobileQualityChange = onMobileQualityChange,
                        onDownloadQualityChange = onDownloadQualityChange,
                        onDownloadWifiOnlyChange = onDownloadWifiOnlyChange,
                        onYoutubeDownloadsAllowedChange = onYoutubeDownloadsAllowedChange,
                        onClearDownloads = onClearDownloads,
                        downloads = downloads.storage,
                        accountState = accountState,
                        onConnectYouTube = {
                            youtubeAccountViewModel.signInIntent()?.let(context::startActivity)
                        },
                        onDisconnectYouTube = youtubeAccountViewModel::signOut,
                        onRefreshYouTube = youtubeAccountViewModel::refresh,
                        onOpenYouTubeImport = { navController.navigate(YouTubeImportRoute()) },
                        webSessionState = webSessionState,
                        onConnectWebYouTube = {
                            webLogin.launch(
                                Intent(context, YouTubeLoginActivity::class.java),
                            )
                        },
                        onDisconnectWebYouTube = youtubeAccountViewModel::signOutWeb,
                        onRefreshWebYouTube = youtubeAccountViewModel::refresh,
                        updateState = updateState,
                        onCheckForUpdatesChange = onCheckForUpdatesChange,
                        onCheckForUpdatesNow = onCheckForUpdatesNow,
                        onSkipUpdateVersion = onSkipUpdateVersion,
                        onSimulateUpdate = onSimulateUpdate,
                        equalizerSupported = equalizerSupported,
                        onEqualizerEnabledChange = onEqualizerEnabledChange,
                        onOpenEqualizer = { navController.navigate(EqualizerRoute) },
                    )
                    }
                }
                composable<EqualizerRoute> {
                    NavPage {
                        EqualizerScreen(
                            settings = settings,
                            supported = equalizerSupported,
                            onEnabledChange = onEqualizerEnabledChange,
                            onPresetChange = onEqualizerPresetChange,
                            onBandChange = onEqualizerBandChange,
                            onBack = { navController.popBackStack() },
                        )
                    }
                }
                composable<YouTubeImportRoute> { entry ->
                    NavPage {
                    val route = entry.toRoute<YouTubeImportRoute>()
                    val importViewModel: YouTubeImportViewModel = hiltViewModel()
                    val importState by importViewModel.state.collectAsStateWithLifecycle()
                    val accountState by importViewModel.accountState.collectAsStateWithLifecycle()
                    val webLoginFromImport = rememberLauncherForActivityResult(
                        ActivityResultContracts.StartActivityForResult(),
                    ) { importViewModel.refreshAccount() }
                    LaunchedEffect(route.playlistId, route.importSource) {
                        if (!route.playlistId.isNullOrBlank()) {
                            importViewModel.startDirectReview(route.importSource, route.playlistId)
                        } else {
                            importViewModel.refreshAccount()
                        }
                    }
                    YouTubeImportScreen(
                        state = importState,
                        accountState = accountState,
                        onBack = { navController.popBackStack() },
                        onTabChange = importViewModel::selectTab,
                        onLinkChange = importViewModel::setLink,
                        onSubmitLink = importViewModel::reviewLink,
                        onRefreshAccount = importViewModel::refreshAccount,
                        onListPlaylists = importViewModel::listAccountPlaylists,
                        onPick = importViewModel::reviewPlaylist,
                        onNameChange = importViewModel::setName,
                        onImport = importViewModel::importNow,
                        onCancel = importViewModel::cancelWork,
                        onReset = importViewModel::reset,
                        onOpenPlaylist = { playlistId ->
                            navController.navigate(PlaylistDetailRoute(playlistId)) {
                                popUpTo<YouTubeImportRoute> { inclusive = true }
                            }
                        },
                        onSignIn = {
                            val oauthIntent = importViewModel.signInIntent()
                            if (oauthIntent != null) {
                                context.startActivity(oauthIntent)
                            } else {
                                webLoginFromImport.launch(
                                    Intent(context, YouTubeLoginActivity::class.java),
                                )
                            }
                        },
                    )
                    }
                }
                composable<SourcesRoute> {
                    NavPage {
                    val sourcesViewModel: SourcesViewModel = hiltViewModel()
                    SourcesScreen(
                        viewModel = sourcesViewModel,
                        onBack = { navController.popBackStack() },
                        onBrowse = { source ->
                            navController.navigate(
                                SourceBrowseRoute(
                                    sourceId = source.id,
                                    kind = BrowseKind.ARTISTS.name,
                                    title = source.displayName,
                                ),
                            )
                        },
                    )
                    }
                }
                composable<SourceBrowseRoute> { entry ->
                    NavPage {
                    val route = entry.toRoute<SourceBrowseRoute>()
                    val browseViewModel: BrowseViewModel = hiltViewModel()
                    SourceBrowseScreen(
                        viewModel = browseViewModel,
                        title = route.title,
                        onBack = { navController.popBackStack() },
                        onOpen = { kind, id, title ->
                            navController.navigate(
                                SourceBrowseRoute(route.sourceId, kind.name, id, title),
                            )
                        },
                        onPlayTracks = actions.onPlayTracks,
                        onAddToQueue = actions.onAddToQueue,
                        onAddToPlaylist = onAddToPlaylist,
                        downloads = downloadActions,
                    )
                    }
                }
            }
            AnimatedVisibility(
                visible = playerVisible,
                enter = PlayerTransitions.miniPlayerEnter(navAnimations),
                exit = PlayerTransitions.miniPlayerExit(navAnimations),
                modifier = Modifier.align(androidx.compose.ui.Alignment.BottomCenter),
                label = "mini-player",
            ) {
                MiniPlayer(
                    state = playbackState,
                    progress = progress,
                    actions = actions,
                    onExpand = onExpandPlayer,
                )
            }
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(androidx.compose.ui.Alignment.BottomCenter)
                    .padding(start = 16.dp, end = 16.dp, bottom = if (playerVisible) 96.dp else 16.dp),
            )
        }
    }
}

/**
 * Gives every NavHost destination an opaque M3E surface background so the
 * screen underneath never bleeds through during horizontal or predictive-back
 * transitions.
 */
@Composable
private fun NavPage(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        content()
    }
}
