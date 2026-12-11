package app.sonvra

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.sonvra.core.data.settings.ThemeMode
import app.sonvra.core.designsystem.theme.SonvraTheme
import app.sonvra.ui.SonvraApp
import app.sonvra.ui.downloads.DownloadActions
import app.sonvra.ui.downloads.DownloadsViewModel
import app.sonvra.ui.downloads.TrackDownloadState
import app.sonvra.ui.library.LibraryViewModel
import app.sonvra.ui.library.PlaylistViewModel
import app.sonvra.ui.player.LyricsViewModel
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val mainViewModel: MainViewModel = hiltViewModel()
            val playbackViewModel: PlaybackViewModel = hiltViewModel()
            val libraryViewModel: LibraryViewModel = hiltViewModel()
            val playlistViewModel: PlaylistViewModel = hiltViewModel()
            val lyricsViewModel: LyricsViewModel = hiltViewModel()
            val downloadsViewModel: DownloadsViewModel = hiltViewModel()
            val settings by mainViewModel.settings.collectAsStateWithLifecycle()
            val playbackState by playbackViewModel.state.collectAsStateWithLifecycle()
            val playbackProgress = playbackViewModel.progress
            val debugTracks by mainViewModel.debugTracks.collectAsStateWithLifecycle()
            val lyricsState by lyricsViewModel.state.collectAsStateWithLifecycle()
            val downloads by downloadsViewModel.state.collectAsStateWithLifecycle()
            val updateState by mainViewModel.updateState.collectAsStateWithLifecycle()
            val equalizerSupported by mainViewModel.equalizerSupported.collectAsStateWithLifecycle()

            // Rebuilt whenever the download rows change so every list gets the
            // current status without each row subscribing on its own.
            val downloadActions = remember(downloads) {
                DownloadActions(
                    stateOf = { track ->
                        TrackDownloadState(
                            status = downloads.statusOf(track),
                            canDownload = downloads.canDownload(track),
                        )
                    },
                    onAction = downloadsViewModel::onAction,
                    onDownloadAll = downloadsViewModel::downloadAll,
                )
            }

            val darkTheme = when (settings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            SonvraTheme(
                darkTheme = darkTheme,
                dynamicColor = settings.dynamicColor,
                amoled = settings.amoled,
            ) {
                val view = LocalView.current
                LaunchedEffect(darkTheme, view) {
                    val window = view.context.findActivity()?.window ?: return@LaunchedEffect
                    WindowCompat.getInsetsController(window, view).apply {
                        isAppearanceLightStatusBars = !darkTheme
                        isAppearanceLightNavigationBars = !darkTheme
                    }
                }

                SonvraApp(
                    settings = settings,
                    playbackState = playbackState,
                    progress = playbackProgress,
                    debugTracks = debugTracks,
                    actions = playbackViewModel.actions,
                    libraryViewModel = libraryViewModel,
                    playlistViewModel = playlistViewModel,
                    onThemeModeChange = mainViewModel::setThemeMode,
                    onDynamicColorChange = mainViewModel::setDynamicColor,
                    onAmoledChange = mainViewModel::setAmoled,
                    onFetchLyricsOnlineChange = mainViewModel::setFetchLyricsOnline,
                    onKeepScreenOnInLyricsChange = mainViewModel::setKeepScreenOnInLyrics,
                    onYtMusicEnabledChange = { enabled ->
                        mainViewModel.setYtMusicEnabled(enabled)
                        if (!enabled) playbackViewModel.stopYoutubeMusicIfPlaying()
                    },
                    onYtNoticeSeen = mainViewModel::markYtNoticeSeen,
                    onClearLyricsCache = {
                        mainViewModel.clearLyricsCache()
                        lyricsViewModel.reset()
                    },
                    onWifiQualityChange = mainViewModel::setWifiQuality,
                    onMobileQualityChange = mainViewModel::setMobileQuality,
                    onDownloadQualityChange = mainViewModel::setDownloadQuality,
                    onDownloadWifiOnlyChange = mainViewModel::setDownloadWifiOnly,
                    onYoutubeDownloadsAllowedChange = mainViewModel::setYoutubeDownloadsAllowed,
                    onClearDownloads = downloadsViewModel::clearAll,
                    onYtDownloadsNoticeSeen = mainViewModel::markYtDownloadsNoticeSeen,
                    downloads = downloads,
                    downloadActions = downloadActions,
                    lyricsState = lyricsState,
                    onRequestLyrics = lyricsViewModel::load,
                    onRetryLyrics = { track ->
                        lyricsViewModel.load(track, forceRefresh = true)
                    },
                    updateState = updateState,
                    onCheckForUpdatesChange = mainViewModel::setCheckForUpdates,
                    onCheckForUpdatesNow = mainViewModel::checkForUpdatesNow,
                    onDismissUpdate = mainViewModel::dismissUpdateCard,
                    onSkipUpdateVersion = mainViewModel::skipUpdateVersion,
                    onSimulateUpdate = if (mainViewModel.supportsDebugUpdateSimulation) {
                        mainViewModel::simulateUpdateForDebug
                    } else {
                        null
                    },
                    equalizerSupported = equalizerSupported,
                    onEqualizerEnabledChange = mainViewModel::setEqualizerEnabled,
                    onEqualizerPresetChange = mainViewModel::setEqualizerPreset,
                    onEqualizerBandChange = mainViewModel::setEqualizerBand,
                )
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
