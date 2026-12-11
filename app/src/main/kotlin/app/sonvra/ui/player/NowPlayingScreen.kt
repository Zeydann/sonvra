@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package app.sonvra.ui.player

import android.animation.ValueAnimator
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconButtonShapes
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.sonvra.R
import app.sonvra.core.designsystem.component.SonvraLoadingIndicator
import app.sonvra.core.designsystem.component.skeleton
import app.sonvra.core.designsystem.theme.SonvraShapes
import app.sonvra.core.designsystem.theme.SonvraSizes
import app.sonvra.core.designsystem.theme.SonvraSpacing
import app.sonvra.core.designsystem.theme.SonvraTheme
import app.sonvra.core.designsystem.theme.animatedPlayPauseShape
import app.sonvra.core.designsystem.theme.effectsSpec
import app.sonvra.core.designsystem.theme.spatialSpec
import app.sonvra.core.playback.PlaybackProgress
import app.sonvra.core.playback.PlaybackStats
import app.sonvra.core.playback.PlaybackUiState
import app.sonvra.core.playback.RepeatMode
import app.sonvra.core.playback.codecLabel
import app.sonvra.core.domain.LyricLine
import app.sonvra.core.domain.Track
import app.sonvra.ui.art.ArtworkResolution
import app.sonvra.ui.components.ExpressiveActionSheet
import app.sonvra.ui.components.ExpressiveMenuAction
import app.sonvra.ui.components.TonalCircleAction
import app.sonvra.ui.downloads.DownloadActions
import app.sonvra.ui.downloads.downloadActionIcon
import app.sonvra.ui.downloads.downloadActionLabel

private enum class PlayerPanel { Controls, Lyrics, Queue }

@Composable
fun NowPlayingScreen(
    state: PlaybackUiState,
    progress: kotlinx.coroutines.flow.StateFlow<PlaybackProgress>,
    actions: PlaybackActions,
    lyricsState: LyricsUiState,
    backProgress: Float,
    onCollapse: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenStats: () -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onRequestLyrics: (Track) -> Unit,
    onRetryLyrics: (Track) -> Unit,
    modifier: Modifier = Modifier,
    downloads: DownloadActions = DownloadActions(),
    keepScreenOnInLyrics: Boolean = true,
    onKeepScreenOnInLyricsChange: (Boolean) -> Unit = {},
    transitionCornerRadius: androidx.compose.ui.unit.Dp = 0.dp,
    interactive: Boolean = true,
) {
    val current = state.current
    // Read progress inside stable lambdas so 20 Hz playback ticks never
    // recompose NowPlayingScreen, PortraitContent, or LyricsPanel. Only the
    // leaf SeekSection and SlimControlStrip collect the StateFlow.
    val lyricsPositionProvider = remember(progress) { { progress.value.positionMs } }
    val lyricsSampledAtProvider = remember(progress) { { progress.value.sampledAtElapsedMs } }
    var showLyrics by rememberSaveable { mutableStateOf(false) }
    var showQueue by rememberSaveable { mutableStateOf(false) }

    val view = LocalView.current
    val shouldKeepScreenOn = interactive && showLyrics && keepScreenOnInLyrics
    DisposableEffect(view, shouldKeepScreenOn) {
        val previous = view.keepScreenOn
        if (shouldKeepScreenOn) {
            view.keepScreenOn = true
        }
        onDispose {
            if (shouldKeepScreenOn) {
                view.keepScreenOn = previous
            }
        }
    }

    LaunchedEffect(showLyrics, current?.sourceId, current?.id) {
        val track = current
        if (showLyrics && track != null) onRequestLyrics(track)
    }

    val transform = PlayerTransitions.backTransform(backProgress, transitionCornerRadius.value)
    val containerShape = if (transform.cornerDp > 0.5f) {
        RoundedCornerShape(transform.cornerDp.dp)
    } else {
        RectangleShape
    }
    // Only block pass-through touches while expanded so the exiting overlay
    // never delays scrolls or tab taps on the scaffold underneath.
    val touchBlocker = if (interactive) {
        Modifier.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    awaitPointerEvent()
                }
            }
        }
    } else {
        Modifier
    }
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = transform.scale
                    scaleY = transform.scale
                    translationY = transform.translationDp.dp.toPx()
                }
                .clip(containerShape)
                .background(MaterialTheme.colorScheme.surface)
                .then(touchBlocker),
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding(),
            ) {
                val layout = nowPlayingLayoutFor(maxWidth.value.toInt(), maxHeight.value.toInt())
                if (layout == NowPlayingLayout.TwoPane) {
                    TwoPaneContent(
                        state = state,
                        current = current,
                        progress = progress,
                        actions = actions,
                        lyricsState = lyricsState,
                        lyricsPositionProvider = lyricsPositionProvider,
                        lyricsSampledAtProvider = lyricsSampledAtProvider,
                        showLyrics = showLyrics,
                        showQueue = showQueue,
                        onToggleLyrics = { showLyrics = !showLyrics; showQueue = false },
                        onToggleQueue = { showQueue = !showQueue; showLyrics = false },
                        onCollapse = onCollapse,
                        onOpenStats = onOpenStats,
                        onAddToPlaylist = onAddToPlaylist,
                        downloads = downloads,
                        onRetryLyrics = { current?.let(onRetryLyrics) },
                    )
                } else {
                    PortraitContent(
                        state = state,
                        current = current,
                        progress = progress,
                        actions = actions,
                        lyricsState = lyricsState,
                        lyricsPositionProvider = lyricsPositionProvider,
                        lyricsSampledAtProvider = lyricsSampledAtProvider,
                        showLyrics = showLyrics,
                        keepScreenOnInLyrics = keepScreenOnInLyrics,
                        onKeepScreenOnInLyricsChange = onKeepScreenOnInLyricsChange,
                        onToggleLyrics = { showLyrics = !showLyrics },
                        onCollapse = onCollapse,
                        onOpenQueue = onOpenQueue,
                        onOpenStats = onOpenStats,
                        onAddToPlaylist = onAddToPlaylist,
                        downloads = downloads,
                        onRetryLyrics = { current?.let(onRetryLyrics) },
                    )
                }
            }
        }
    }
}

@Composable
private fun PortraitContent(
    state: PlaybackUiState,
    current: Track?,
    progress: kotlinx.coroutines.flow.StateFlow<PlaybackProgress>,
    actions: PlaybackActions,
    lyricsState: LyricsUiState,
    lyricsPositionProvider: () -> Long,
    lyricsSampledAtProvider: () -> Long,
    showLyrics: Boolean,
    keepScreenOnInLyrics: Boolean,
    onKeepScreenOnInLyricsChange: (Boolean) -> Unit,
    onToggleLyrics: () -> Unit,
    onCollapse: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenStats: () -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onRetryLyrics: () -> Unit,
    downloads: DownloadActions = DownloadActions(),
) {
    val animatorsEnabled = rememberAnimatorsEnabled()
    val headerTransform = PlayerTransitions.lyricsHeaderTransform(animatorsEnabled)
    val openLyricsTransform = PlayerTransitions.lyricsBodyTransform(
        openingLyrics = true,
        animationsEnabled = animatorsEnabled,
    )
    val closeLyricsTransform = PlayerTransitions.lyricsBodyTransform(
        openingLyrics = false,
        animationsEnabled = animatorsEnabled,
    )

    Column(modifier = Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = showLyrics,
            transitionSpec = { headerTransform },
            label = "portrait-player-header",
        ) { lyricsActive ->
            if (lyricsActive) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = SonvraSpacing.Medium, vertical = SonvraSpacing.Small),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TonalCircleAction(
                        icon = Icons.Filled.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.player_collapse),
                        onClick = onCollapse,
                    )
                    Spacer(Modifier.width(SonvraSpacing.Medium))
                    Text(
                        text = stringResource(R.string.settings_lyrics),
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    KeepScreenOnPill(
                        enabled = keepScreenOnInLyrics,
                        onToggle = { onKeepScreenOnInLyricsChange(!keepScreenOnInLyrics) },
                    )
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = SonvraSpacing.Medium, vertical = SonvraSpacing.Small),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TonalCircleAction(
                        icon = Icons.Filled.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.player_collapse),
                        onClick = onCollapse,
                    )
                    Spacer(Modifier.width(SonvraSpacing.Medium))
                    Text(
                        text = stringResource(R.string.queue_now_playing),
                        style = MaterialTheme.typography.headlineMediumEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(SonvraSpacing.Hairline)) {
                        TonalCircleAction(
                            icon = Icons.AutoMirrored.Filled.List,
                            contentDescription = stringResource(R.string.queue_title),
                            onClick = onOpenQueue,
                        )
                        TonalCircleAction(
                            icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                            contentDescription = stringResource(R.string.playlist_add_to),
                            onClick = { current?.let(onAddToPlaylist) },
                            enabled = current != null,
                        )
                        DownloadCircleAction(downloads = downloads, track = current)
                    }
                }
            }
        }

        IssueRow(state, actions)

        AnimatedContent(
            targetState = showLyrics,
            transitionSpec = {
                if (targetState) openLyricsTransform else closeLyricsTransform
            },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            label = "portrait-player-body",
        ) { lyricsActive ->
            Column(modifier = Modifier.fillMaxSize()) {
                if (lyricsActive) {
                    LyricsPanel(
                        state = lyricsState,
                        positionMs = lyricsPositionProvider,
                        sampledAtElapsedMs = lyricsSampledAtProvider,
                        onSeek = actions.onSeek,
                        onRetry = onRetryLyrics,
                        isPlaying = state.isPlaying,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                    CompactLyricsPlayer(
                        state = state,
                        current = current,
                        progress = progress,
                        actions = actions,
                        downloads = downloads,
                        onToggleLyrics = onToggleLyrics,
                        onOpenQueue = onOpenQueue,
                        onOpenStats = onOpenStats,
                        onAddToPlaylist = onAddToPlaylist,
                    )
                } else {
                    val loadingDescription = state.loadingTrack?.let { track ->
                        stringResource(R.string.player_loading_track, track.title)
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(horizontal = SonvraSpacing.Large, vertical = SonvraSpacing.Small)
                            .semantics {
                                if (loadingDescription != null) contentDescription = loadingDescription
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        ArtworkBlock(
                            artworkUri = current?.artworkUri,
                            title = current?.title.orEmpty(),
                            artist = current?.artist.orEmpty(),
                            isPlaying = state.isPlaying,
                            skeleton = state.loading && current == null,
                        )
                        if (state.loading && current != null) {
                            SonvraLoadingIndicator(modifier = Modifier.size(SonvraSizes.Medium))
                        }
                    }

                    Spacer(Modifier.height(SonvraSpacing.ExtraSmall))

                    TrackTitleRow(
                        title = current?.title.orEmpty(),
                        artist = current?.artist.orEmpty(),
                        modifier = Modifier.padding(horizontal = SonvraSpacing.Large),
                        skeleton = state.loading && current == null,
                        trailing = {
                            LyricsToggle(showLyrics = showLyrics, onToggle = onToggleLyrics)
                        },
                    )

                    Spacer(Modifier.height(SonvraSpacing.Small))

                    SeekSection(
                        progress = progress,
                        stats = state.stats,
                        isPlaying = state.isPlaying,
                        onSeek = actions.onSeek,
                        onOpenStats = onOpenStats,
                        modifier = Modifier.padding(horizontal = SonvraSpacing.Medium),
                    )

                    Spacer(Modifier.height(SonvraSpacing.Medium))

                    TransportSection(
                        state = state,
                        actions = actions,
                        modifier = Modifier.padding(bottom = SonvraSpacing.Medium),
                    )
                }
            }
        }
    }
}

/**
 * Bottom block of the lyrics screen: a small artwork/title row, the wavy
 * seekbar with times, a wide primary play/pause with a text label, and the
 * playback toggles that already exist in the app. Nothing new is introduced
 * here; the overflow only repeats actions that are available elsewhere.
 */
@Composable
private fun CompactLyricsPlayer(
    state: PlaybackUiState,
    current: Track?,
    progress: kotlinx.coroutines.flow.StateFlow<PlaybackProgress>,
    actions: PlaybackActions,
    downloads: DownloadActions,
    onToggleLyrics: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenStats: () -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    modifier: Modifier = Modifier,
) {
    var overflowOpen by remember { mutableStateOf(false) }
    val shuffleState = stringResource(
        if (state.shuffleEnabled) R.string.player_state_on else R.string.player_state_off,
    )
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = SonvraSpacing.Medium,
                    end = SonvraSpacing.Medium,
                    top = SonvraSpacing.Medium,
                    bottom = SonvraSpacing.Small,
                ),
            verticalArrangement = Arrangement.spacedBy(SonvraSpacing.Small),
        ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TrackArtwork(
                artworkUri = current?.artworkUri,
                modifier = Modifier.size(52.dp),
                cornerRadius = 12.dp,
                contentDescription = "${current?.title} by ${current?.artist}",
            )
            Spacer(Modifier.width(SonvraSpacing.Small))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = current?.title.orEmpty(),
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = current?.artist.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(SonvraSpacing.ExtraSmall))
            DownloadCircleAction(downloads = downloads, track = current)
            TonalCircleAction(
                icon = Icons.Filled.MoreVert,
                contentDescription = stringResource(R.string.track_more_actions),
                onClick = { overflowOpen = true },
            )
            if (overflowOpen) {
                ExpressiveActionSheet(
                    onDismiss = { overflowOpen = false },
                    title = current?.title,
                    subtitle = current?.artist,
                    actions = buildList {
                        if (current != null) {
                            add(
                                ExpressiveMenuAction(
                                    label = stringResource(R.string.playlist_add_to),
                                    icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                                    onClick = { onAddToPlaylist(current) },
                                ),
                            )
                        }
                        add(
                            ExpressiveMenuAction(
                                label = stringResource(R.string.stats_title),
                                icon = Icons.Filled.Info,
                                onClick = onOpenStats,
                            ),
                        )
                        add(
                            ExpressiveMenuAction(
                                label = stringResource(R.string.queue_title),
                                icon = Icons.AutoMirrored.Filled.List,
                                onClick = onOpenQueue,
                            ),
                        )
                    },
                )
            }
        }

        SeekSection(
            progress = progress,
            stats = state.stats,
            isPlaying = state.isPlaying,
            onSeek = actions.onSeek,
            onOpenStats = onOpenStats,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SonvraSpacing.Small),
        ) {
            TonalCircleAction(
                icon = Icons.Filled.SkipPrevious,
                contentDescription = stringResource(R.string.player_previous),
                onClick = actions.onPrevious,
            )
            Button(
                onClick = actions.onTogglePlayPause,
                shape = animatedPlayPauseShape(state.isPlaying, SonvraSizes.Large),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(SonvraSizes.Large),
            ) {
                Icon(
                    imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(SonvraSizes.Glyph),
                )
                Spacer(Modifier.width(SonvraSpacing.Small))
                Text(
                    text = stringResource(
                        if (state.isPlaying) R.string.player_pause else R.string.player_play,
                    ),
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    maxLines = 1,
                )
            }
            TonalCircleAction(
                icon = Icons.Filled.SkipNext,
                contentDescription = stringResource(R.string.player_next),
                onClick = actions.onNext,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TonalCircleAction(
                icon = Icons.AutoMirrored.Filled.List,
                contentDescription = stringResource(R.string.queue_title),
                onClick = onOpenQueue,
            )
            Spacer(Modifier.width(SonvraSpacing.Small))
            Surface(
                shape = SonvraShapes.Pill,
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Row(
                    modifier = Modifier.padding(SonvraSpacing.ExtraSmall),
                    horizontalArrangement = Arrangement.spacedBy(SonvraSpacing.Hairline),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GroupToggle(
                        checked = state.shuffleEnabled,
                        onCheckedChange = { actions.onToggleShuffle() },
                        icon = Icons.Filled.Shuffle,
                        contentDescription = stringResource(R.string.player_shuffle),
                        modifier = Modifier.semantics { stateDescription = shuffleState },
                    )
                    GroupToggle(
                        checked = true,
                        onCheckedChange = onToggleLyrics,
                        icon = Icons.Filled.Lyrics,
                        contentDescription = stringResource(R.string.lyrics_hide),
                    )
                    RepeatToggle(repeatMode = state.repeatMode, onCycle = actions.onCycleRepeat)
                }
            }
        }
        }
    }
}

@Composable
private fun KeepScreenOnPill(
    enabled: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val containerColor by animateColorAsState(
        targetValue = if (enabled) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = effectsSpec(),
        label = "keepScreenOnBg",
    )
    val contentColor by animateColorAsState(
        targetValue = if (enabled) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = effectsSpec(),
        label = "keepScreenOnFg",
    )
    val toggleDescription = stringResource(R.string.lyrics_keep_screen_on_toggle)
    val stateLabel = stringResource(
        if (enabled) R.string.player_state_on else R.string.player_state_off,
    )
    Surface(
        shape = SonvraShapes.Pill,
        color = containerColor,
        contentColor = contentColor,
        modifier = modifier
            .heightIn(min = SonvraSizes.TouchTarget)
            .clip(SonvraShapes.Pill)
            .toggleable(
                value = enabled,
                role = Role.Switch,
                onValueChange = { onToggle() },
            )
            .semantics(mergeDescendants = true) {
                contentDescription = toggleDescription
                stateDescription = stateLabel
            },
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = SonvraSpacing.Medium,
                vertical = SonvraSpacing.Small,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SonvraSpacing.ExtraSmall),
        ) {
            Icon(
                imageVector = Icons.Filled.BrightnessHigh,
                contentDescription = null,
                modifier = Modifier.size(SonvraSizes.Glyph),
            )
            Text(
                text = stringResource(
                    if (enabled) R.string.lyrics_screen_on else R.string.lyrics_screen_off,
                ),
                style = MaterialTheme.typography.labelLargeEmphasized,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun DownloadCircleAction(downloads: DownloadActions, track: Track?) {
    val action = track?.let { downloads.stateOf(it).primaryAction } ?: return
    TonalCircleAction(
        icon = downloadActionIcon(action),
        contentDescription = downloadActionLabel(action),
        onClick = { if (track != null) downloads.onAction(track, action) },
    )
}

@Composable
private fun TwoPaneContent(
    state: PlaybackUiState,
    current: Track?,
    progress: kotlinx.coroutines.flow.StateFlow<PlaybackProgress>,
    actions: PlaybackActions,
    lyricsState: LyricsUiState,
    lyricsPositionProvider: () -> Long,
    lyricsSampledAtProvider: () -> Long,
    showLyrics: Boolean,
    showQueue: Boolean,
    onToggleLyrics: () -> Unit,
    onToggleQueue: () -> Unit,
    onCollapse: () -> Unit,
    onOpenStats: () -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onRetryLyrics: () -> Unit,
    downloads: DownloadActions = DownloadActions(),
) {
    val panel = when {
        showLyrics -> PlayerPanel.Lyrics
        showQueue -> PlayerPanel.Queue
        else -> PlayerPanel.Controls
    }
    val animatorsEnabled = rememberAnimatorsEnabled()
    val panelTransform = PlayerTransitions.twoPanePanelTransform(animatorsEnabled)
    Box(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = SonvraSpacing.Large, vertical = SonvraSpacing.Small),
            horizontalArrangement = Arrangement.spacedBy(SonvraSpacing.Large),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                ArtworkBlock(
                    artworkUri = current?.artworkUri,
                    title = current?.title.orEmpty(),
                    artist = current?.artist.orEmpty(),
                    isPlaying = state.isPlaying,
                    skeleton = state.loading && current == null,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
                Spacer(Modifier.height(SonvraSpacing.Medium))
                PanelToggleGroup(
                    showLyrics = showLyrics,
                    showQueue = showQueue,
                    onToggleLyrics = onToggleLyrics,
                    onToggleQueue = onToggleQueue,
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .widthIn(max = 520.dp)
                        .fillMaxHeight(),
                ) {
                    AnimatedContent(
                        targetState = panel,
                        transitionSpec = { panelTransform },
                        label = "player-panel",
                    ) { target ->
                        when (target) {
                            PlayerPanel.Controls -> ControlsPane(
                                state = state,
                                current = current,
                                progress = progress,
                                actions = actions,
                                onOpenStats = onOpenStats,
                                onAddToPlaylist = onAddToPlaylist,
                                downloads = downloads,
                            )
                            PlayerPanel.Lyrics -> LyricsPane(
                                state = lyricsState,
                                progress = progress,
                                isPlaying = state.isPlaying,
                                lyricsPositionProvider = lyricsPositionProvider,
                                lyricsSampledAtProvider = lyricsSampledAtProvider,
                                actions = actions,
                                onRetryLyrics = onRetryLyrics,
                            )
                            PlayerPanel.Queue -> QueuePane(state, actions)
                        }
                    }
                }
            }
        }
        TonalCircleAction(
            icon = Icons.Filled.KeyboardArrowDown,
            contentDescription = stringResource(R.string.player_collapse),
            onClick = onCollapse,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(SonvraSpacing.Medium),
        )
    }
}

@Composable
private fun ControlsPane(
    state: PlaybackUiState,
    current: Track?,
    progress: kotlinx.coroutines.flow.StateFlow<PlaybackProgress>,
    actions: PlaybackActions,
    onOpenStats: () -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    downloads: DownloadActions = DownloadActions(),
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = SonvraSpacing.ExtraSmall),
        verticalArrangement = Arrangement.spacedBy(SonvraSpacing.ExtraSmall),
    ) {
        TrackTitleRow(
            title = current?.title.orEmpty(),
            artist = current?.artist.orEmpty(),
            emphasized = true,
            skeleton = state.loading && current == null,
            trailing = {
                TonalCircleAction(
                    icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                    contentDescription = stringResource(R.string.playlist_add_to),
                    onClick = { current?.let(onAddToPlaylist) },
                    enabled = current != null,
                )
                DownloadCircleAction(downloads = downloads, track = current)
            },
        )
        IssueRow(state, actions)
        SeekSection(
            progress = progress,
            stats = state.stats,
            isPlaying = state.isPlaying,
            onSeek = actions.onSeek,
            onOpenStats = onOpenStats,
        )
        TransportSection(state = state, actions = actions)
    }
}

@Composable
private fun LyricsPane(
    state: LyricsUiState,
    progress: kotlinx.coroutines.flow.StateFlow<PlaybackProgress>,
    isPlaying: Boolean,
    lyricsPositionProvider: () -> Long,
    lyricsSampledAtProvider: () -> Long,
    actions: PlaybackActions,
    onRetryLyrics: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        LyricsPanel(
            state = state,
            positionMs = lyricsPositionProvider,
            sampledAtElapsedMs = lyricsSampledAtProvider,
            onSeek = actions.onSeek,
            onRetry = onRetryLyrics,
            isPlaying = isPlaying,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        )
        SlimControlStrip(progress = progress, isPlaying = isPlaying, actions = actions)
    }
}

@Composable
private fun QueuePane(state: PlaybackUiState, actions: PlaybackActions) {
    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = stringResource(R.string.queue_title),
            style = MaterialTheme.typography.titleLargeEmphasized,
            modifier = Modifier.padding(vertical = SonvraSpacing.Small),
        )
        QueueList(
            state = state,
            actions = actions,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        )
    }
}

@Composable
private fun SlimControlStrip(
    progress: kotlinx.coroutines.flow.StateFlow<PlaybackProgress>,
    isPlaying: Boolean,
    actions: PlaybackActions,
) {
    val state by progress.collectAsStateWithLifecycle()
    val fraction = if (state.durationMs > 0L) {
        (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f)
    } else {
        0f
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = SonvraSpacing.Small),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SonvraSpacing.Small),
    ) {
        FilledIconButton(
            onClick = actions.onTogglePlayPause,
            modifier = Modifier.size(SonvraSizes.Medium),
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = stringResource(
                    if (isPlaying) R.string.player_pause else R.string.player_play,
                ),
                modifier = Modifier.size(SonvraSizes.Glyph),
            )
        }
        LinearWavyProgressIndicator(
            progress = { fraction },
            modifier = Modifier
                .weight(1f)
                .height(SonvraSpacing.Small),
        )
    }
}

/** Connected switch between the artwork pane and the lyrics/queue panes. */
@Composable
private fun PanelToggleGroup(
    showLyrics: Boolean,
    showQueue: Boolean,
    onToggleLyrics: () -> Unit,
    onToggleQueue: () -> Unit,
) {
    Surface(
        shape = SonvraShapes.Pill,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier.padding(SonvraSpacing.ExtraSmall),
            horizontalArrangement = Arrangement.spacedBy(SonvraSpacing.Hairline),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GroupToggle(
                checked = showLyrics,
                onCheckedChange = { onToggleLyrics() },
                icon = Icons.Filled.Lyrics,
                contentDescription = stringResource(
                    if (showLyrics) R.string.lyrics_hide else R.string.lyrics_show,
                ),
            )
            GroupToggle(
                checked = showQueue,
                onCheckedChange = { onToggleQueue() },
                icon = Icons.AutoMirrored.Filled.List,
                contentDescription = stringResource(R.string.queue_title),
            )
        }
    }
}

@Composable
private fun ArtworkBlock(
    artworkUri: String?,
    title: String,
    artist: String,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    skeleton: Boolean = false,
) {
    val scale by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0.90f,
        animationSpec = spatialSpec(),
        label = "artworkScale",
    )
    val corner by animateDpAsState(
        targetValue = if (isPlaying) 28.dp else 40.dp,
        animationSpec = spatialSpec(),
        label = "artworkCorner",
    )
    BoxWithConstraints(modifier = modifier, contentAlignment = Alignment.Center) {
        val edge = minOf(maxWidth, maxHeight)
        val artShape = RoundedCornerShape(corner)
        TrackArtwork(
            artworkUri = artworkUri,
            modifier = Modifier
                .size(edge)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .skeleton(skeleton, artShape),
            cornerRadius = corner,
            shape = artShape,
            contentDescription = "$title by $artist",
            resolution = ArtworkResolution.Hero,
        )
    }
}

/**
 * Title with a soft end fade so long names dissolve into the surface instead
 * of ending in a hard cut. The fade only covers the tail of the text slot.
 */
@Composable
private fun TrackTitleRow(
    title: String,
    artist: String,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
    skeleton: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    val fadeColor = MaterialTheme.colorScheme.surface
    Column(modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                style = if (emphasized) {
                    MaterialTheme.typography.headlineMediumEmphasized
                } else {
                    MaterialTheme.typography.headlineSmallEmphasized
                },
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Clip,
                modifier = Modifier
                    .weight(1f)
                    .skeleton(skeleton, SonvraShapes.Small)
                    .drawWithContent {
                        drawContent()
                        val fadeWidth = size.width * 0.16f
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(Color.Transparent, fadeColor),
                                startX = size.width - fadeWidth,
                                endX = size.width,
                            ),
                            topLeft = Offset(size.width - fadeWidth, 0f),
                            size = Size(fadeWidth, size.height),
                        )
                    },
            )
            if (trailing != null) {
                Spacer(Modifier.width(SonvraSpacing.Small))
                trailing()
            }
        }
        Spacer(Modifier.height(SonvraSpacing.ExtraSmall))
        Text(
            text = artist,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.skeleton(skeleton, SonvraShapes.Small),
        )
    }
}

@Composable
private fun LyricsToggle(showLyrics: Boolean, onToggle: () -> Unit) {
    Surface(
        onClick = onToggle,
        shape = SonvraShapes.Small,
        color = if (showLyrics) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        contentColor = if (showLyrics) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        modifier = Modifier.size(SonvraSizes.TopBarAction),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Filled.Lyrics,
                contentDescription = stringResource(
                    if (showLyrics) R.string.lyrics_hide else R.string.lyrics_show,
                ),
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@Composable
private fun IssueRow(state: PlaybackUiState, actions: PlaybackActions) {
    state.issue?.let { issue ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SonvraSpacing.Large, vertical = SonvraSpacing.ExtraSmall),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = playbackIssueText(issue),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.weight(1f),
            )
            if (issue.retryable) {
                TextButton(onClick = actions.onRetryPlayback) {
                    Text(stringResource(R.string.playback_retry))
                }
            }
            TextButton(onClick = actions.onDismissIssue) {
                Text(stringResource(R.string.action_close))
            }
        }
    }
}

@Composable
private fun SeekSection(
    progress: kotlinx.coroutines.flow.StateFlow<PlaybackProgress>,
    stats: PlaybackStats,
    isPlaying: Boolean,
    onSeek: (Long) -> Unit,
    onOpenStats: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val playbackProgress by progress.collectAsStateWithLifecycle()
    var scrubFraction by remember { mutableStateOf<Float?>(null) }
    val displayPositionMs = scrubFraction?.let { fraction ->
        SeekBarMath.positionForFraction(fraction, playbackProgress.durationMs)
    } ?: playbackProgress.positionMs

    Column(modifier = modifier.fillMaxWidth()) {
        WavySeekBar(
            positionMs = playbackProgress.positionMs,
            durationMs = playbackProgress.durationMs,
            isSeekable = playbackProgress.isSeekable,
            isPlaying = isPlaying,
            scrubFraction = scrubFraction,
            onScrubFractionChange = { scrubFraction = it },
            onSeek = onSeek,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = formatTime(displayPositionMs),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            AudioInfoChip(stats = stats, onClick = onOpenStats)
            Spacer(Modifier.weight(1f))
            Text(
                text = formatTime(playbackProgress.durationMs),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Played part is a wavy line whose amplitude rises while audio plays and
 * flattens on pause. The [Slider] owns the real full-width track and thumb
 * slots so tap/drag bounds match the visual bar and stay normalized in 0..1
 * even when duration arrives after prepare.
 */
@Composable
internal fun WavySeekBar(
    positionMs: Long,
    durationMs: Long,
    isSeekable: Boolean,
    isPlaying: Boolean,
    scrubFraction: Float?,
    onScrubFractionChange: (Float?) -> Unit,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val seekEnabled = isSeekable && durationMs > 0L
    val latestDuration by rememberUpdatedState(durationMs)
    val latestOnSeek by rememberUpdatedState(onSeek)
    // Plain array, not state: the committed fraction is only read inside the
    // gesture callback, so writing it must not invalidate the composition.
    val pendingFraction = remember { FloatArray(1) { -1f } }
    val sliderState = rememberSliderState(
        value = SeekBarMath.fractionForPosition(positionMs, durationMs),
        trackRange = 0f..1f,
    )

    LaunchedEffect(seekEnabled) {
        if (!seekEnabled) {
            pendingFraction[0] = -1f
            onScrubFractionChange(null)
            sliderState.value = 0f
        }
    }

    LaunchedEffect(positionMs, durationMs, scrubFraction) {
        if (scrubFraction == null && !sliderState.isDragging) {
            sliderState.value = SeekBarMath.fractionForPosition(positionMs, durationMs)
        }
    }

    val animatorsEnabled = rememberAnimatorsEnabled()
    val waveAmplitude = if (isPlaying && animatorsEnabled) 1f else 0f
    val thumbColor = if (seekEnabled) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest
    }

    Slider(
        state = sliderState,
        onValueChange = { next ->
            if (!seekEnabled) return@Slider
            val clamped = next.coerceIn(0f, 1f)
            sliderState.value = clamped
            pendingFraction[0] = clamped
            onScrubFractionChange(clamped)
        },
        onValueChangeFinished = {
            val committed = if (pendingFraction[0] >= 0f) {
                pendingFraction[0]
            } else {
                sliderState.value.coerceIn(0f, 1f)
            }
            pendingFraction[0] = -1f
            onScrubFractionChange(null)
            if (seekEnabled && latestDuration > 0L) {
                latestOnSeek(SeekBarMath.positionForFraction(committed, latestDuration))
            }
        },
        enabled = seekEnabled,
        thumb = { _ ->
            Canvas(modifier = Modifier.size(SonvraSizes.SeekThumb)) {
                drawCircle(
                    color = thumbColor,
                    radius = size.minDimension / 2f,
                )
            }
        },
        track = { state ->
            val trackFraction = state.value.coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(SonvraSizes.TouchTarget),
                contentAlignment = Alignment.Center,
            ) {
                LinearWavyProgressIndicator(
                    progress = { trackFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(SonvraSpacing.Medium)
                        .clearAndSetSemantics {},
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    stopSize = 0.dp,
                    // Captured by value so pausing swaps the lambda and rebuilds the wave cache.
                    amplitude = { waveAmplitude },
                )
            }
        },
        modifier = modifier
            .fillMaxWidth()
            .height(SonvraSizes.TouchTarget),
    )
}

/** Compact codec / sample rate / bitrate readout; opens the stats sheet. */
@Composable
private fun AudioInfoChip(stats: PlaybackStats, onClick: () -> Unit) {
    val parts = listOfNotNull(
        stats.codecLabel(stringResource(R.string.stats_lossless)),
        stats.sampleRateHz?.takeIf { it > 0 }?.let { "${it / 1000.0} kHz" },
        stats.bitrateKbps?.takeIf { it > 0 }?.let { "$it kbps" },
    )
    if (parts.isEmpty()) return
    Surface(
        onClick = onClick,
        shape = SonvraShapes.Pill,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Text(
            text = parts.joinToString(" · "),
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            modifier = Modifier.padding(
                horizontal = SonvraSpacing.Medium,
                vertical = SonvraSpacing.ExtraSmall,
            ),
        )
    }
}

@Composable
private fun TransportSection(
    state: PlaybackUiState,
    actions: PlaybackActions,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(SonvraSpacing.Medium),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(SonvraSpacing.Small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TransportPill(
                icon = Icons.Filled.SkipPrevious,
                contentDescription = stringResource(R.string.player_previous),
                onClick = actions.onPrevious,
            )
            PlayPausePill(isPlaying = state.isPlaying, onToggle = actions.onTogglePlayPause)
            TransportPill(
                icon = Icons.Filled.SkipNext,
                contentDescription = stringResource(R.string.player_next),
                onClick = actions.onNext,
            )
        }
        TransportModeGroup(state = state, actions = actions)
    }
}

@Composable
private fun TransportPill(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    FilledTonalIconButton(
        onClick = onClick,
        shapes = IconButtonShapes(
            shape = SonvraShapes.Pill,
            pressedShape = SonvraShapes.Small,
        ),
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
        modifier = Modifier.size(
            width = SonvraSizes.TransportPillWidth,
            height = SonvraSizes.PlayButtonHeight,
        ),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(SonvraSizes.GlyphLarge),
        )
    }
}

/** Stadium while playing, rounded square while paused or pressed. */
@Composable
private fun PlayPausePill(isPlaying: Boolean, onToggle: () -> Unit) {
    FilledIconButton(
        onClick = onToggle,
        shapes = IconButtonShapes(
            shape = animatedPlayPauseShape(isPlaying, SonvraSizes.PlayButtonHeight),
            pressedShape = SonvraShapes.Small,
        ),
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
        ),
        modifier = Modifier.size(
            width = SonvraSizes.PlayButtonWidth,
            height = SonvraSizes.PlayButtonHeight,
        ),
    ) {
        Icon(
            imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
            contentDescription = stringResource(
                if (isPlaying) R.string.player_pause else R.string.player_play,
            ),
            modifier = Modifier.size(SonvraSizes.ExtraSmall),
        )
    }
}

/** Darker connected container holding the persistent playback modes. */
@Composable
private fun TransportModeGroup(state: PlaybackUiState, actions: PlaybackActions) {
    val shuffleState = stringResource(
        if (state.shuffleEnabled) R.string.player_state_on else R.string.player_state_off,
    )
    Surface(
        shape = SonvraShapes.Pill,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(
            modifier = Modifier.padding(SonvraSpacing.ExtraSmall),
            horizontalArrangement = Arrangement.spacedBy(SonvraSpacing.Hairline),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GroupToggle(
                checked = state.shuffleEnabled,
                onCheckedChange = { actions.onToggleShuffle() },
                icon = Icons.Filled.Shuffle,
                contentDescription = stringResource(R.string.player_shuffle),
                modifier = Modifier.semantics { stateDescription = shuffleState },
            )
            RepeatToggle(repeatMode = state.repeatMode, onCycle = actions.onCycleRepeat)
        }
    }
}

/** One toggle inside a connected group: checked state morphs the shape. */
@Composable
private fun GroupToggle(
    checked: Boolean,
    onCheckedChange: () -> Unit,
    icon: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    FilledTonalIconToggleButton(
        checked = checked,
        onCheckedChange = { onCheckedChange() },
        shapes = IconButtonDefaults.toggleableShapes(
            shape = SonvraShapes.GroupInner,
            pressedShape = SonvraShapes.Small,
            checkedShape = SonvraShapes.Pill,
        ),
        colors = IconButtonDefaults.filledTonalIconToggleButtonColors(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        modifier = modifier
            .size(SonvraSizes.Medium)
            .semantics { this.contentDescription = contentDescription },
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(SonvraSizes.Glyph),
        )
    }
}

@Composable
private fun RepeatToggle(repeatMode: RepeatMode, onCycle: () -> Unit) {
    val repeatState = stringResource(
        when (repeatMode) {
            RepeatMode.OFF -> R.string.player_state_off
            RepeatMode.ALL -> R.string.player_repeat_all
            RepeatMode.ONE -> R.string.player_repeat_one
        },
    )
    Box {
        GroupToggle(
            checked = repeatMode != RepeatMode.OFF,
            onCheckedChange = onCycle,
            icon = Icons.Filled.Repeat,
            contentDescription = stringResource(R.string.player_repeat),
            modifier = Modifier.semantics { stateDescription = repeatState },
        )
        if (repeatMode == RepeatMode.ONE) {
            Text(
                text = stringResource(R.string.player_repeat_one_badge),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = SonvraSpacing.Small, end = SonvraSpacing.Small),
            )
        }
    }
}

private fun formatTime(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "%d:%02d".format(minutes, seconds)
}

/** Decorative wave motion is dropped when the system disables animators. */
@Composable
private fun rememberAnimatorsEnabled(): Boolean {
    val context = LocalContext.current
    return remember(context) { ValueAnimator.areAnimatorsEnabled() }
}

@Preview(widthDp = 412, heightDp = 915, showBackground = true)
@Composable
private fun NowPlayingPortraitPreview() {
    NowPlayingPreviewContent(darkTheme = false)
}

@Preview(widthDp = 412, heightDp = 915, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun NowPlayingPortraitDarkPreview() {
    NowPlayingPreviewContent(darkTheme = true)
}

@Preview(widthDp = 915, heightDp = 412, showBackground = true)
@Composable
private fun NowPlayingLandscapePreview() {
    NowPlayingPreviewContent(darkTheme = false)
}

@Preview(widthDp = 915, heightDp = 412, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun NowPlayingLandscapeDarkPreview() {
    NowPlayingPreviewContent(darkTheme = true)
}

@Preview(widthDp = 640, heightDp = 360, showBackground = true)
@Composable
private fun NowPlayingSmallLandscapePreview() {
    NowPlayingPreviewContent(darkTheme = false)
}

@Preview(widthDp = 640, heightDp = 360, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun NowPlayingSmallLandscapeDarkPreview() {
    NowPlayingPreviewContent(darkTheme = true)
}

@Preview(widthDp = 800, heightDp = 360, showBackground = true)
@Composable
private fun NowPlayingWideLandscapePreview() {
    NowPlayingPreviewContent(darkTheme = false)
}

@Preview(widthDp = 800, heightDp = 360, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun NowPlayingWideLandscapeDarkPreview() {
    NowPlayingPreviewContent(darkTheme = true)
}

@Preview(widthDp = 1280, heightDp = 800, showBackground = true)
@Composable
private fun NowPlayingTabletPreview() {
    NowPlayingPreviewContent(darkTheme = false)
}

@Preview(widthDp = 1280, heightDp = 800, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun NowPlayingTabletDarkPreview() {
    NowPlayingPreviewContent(darkTheme = true)
}

@Preview(widthDp = 673, heightDp = 841, showBackground = true)
@Composable
private fun NowPlayingFoldablePreview() {
    NowPlayingPreviewContent(darkTheme = false)
}

@Preview(widthDp = 673, heightDp = 841, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun NowPlayingFoldableDarkPreview() {
    NowPlayingPreviewContent(darkTheme = true)
}

@Preview(widthDp = 412, heightDp = 915, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun LyricsScreenPreview() {
    val track = Track(
        id = "preview-1",
        title = "Aurora Drift",
        artist = "Sonvra Test Tones",
        album = "Debug Sessions",
        durationMs = 24_000L,
    )
    SonvraTheme(darkTheme = true, dynamicColor = false, amoled = false) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            Column(modifier = Modifier.fillMaxSize()) {
                LyricsPanel(
                    state = LyricsUiState.Synced(
                        listOf(
                            LyricLine(0L, "Aurora on the dashboard"),
                            LyricLine(4_000L, "Drifting past the city line"),
                            LyricLine(8_000L, "Every sign points back to you"),
                            LyricLine(12_000L, "And the radio repeats"),
                        ),
                    ),
                    positionMs = { 9_000L },
                    onSeek = {},
                    onRetry = {},
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = SonvraSpacing.ExtraSmall),
                )
                CompactLyricsPlayer(
                    state = PlaybackUiState(
                        connected = true,
                        isPlaying = true,
                        current = track,
                        queue = listOf(track),
                        repeatMode = RepeatMode.ALL,
                        stats = PlaybackStats(
                            codec = "flac",
                            sampleRateHz = 44_100,
                            bitrateKbps = 1411,
                        ),
                    ),
                    current = track,
                    progress = kotlinx.coroutines.flow.MutableStateFlow(
                        PlaybackProgress(positionMs = 9_000L, durationMs = 24_000L),
                    ),
                    actions = PlaybackActions(),
                    downloads = DownloadActions(),
                    onToggleLyrics = {},
                    onOpenQueue = {},
                    onOpenStats = {},
                    onAddToPlaylist = {},
                )
            }
        }
    }
}

@Composable
private fun NowPlayingPreviewContent(darkTheme: Boolean) {
    val track = Track(
        id = "preview-1",
        title = "Aurora Drift",
        artist = "Sonvra Test Tones",
        album = "Debug Sessions",
        durationMs = 24_000L,
    )
    SonvraTheme(darkTheme = darkTheme, dynamicColor = false, amoled = false) {
        NowPlayingScreen(
            state = PlaybackUiState(
                connected = true,
                isPlaying = true,
                current = track,
                queue = listOf(track),
                repeatMode = RepeatMode.ALL,
                stats = PlaybackStats(
                    codec = "flac",
                    sampleRateHz = 44_100,
                    bitrateKbps = 1411,
                ),
            ),
            progress = kotlinx.coroutines.flow.MutableStateFlow(
                PlaybackProgress(positionMs = 8_000L, durationMs = 24_000L),
            ),
            actions = PlaybackActions(),
            lyricsState = LyricsUiState.Synced(
                listOf(
                    LyricLine(0L, "Aurora on the dashboard"),
                    LyricLine(8_000L, "Drifting past the city line"),
                ),
            ),
            backProgress = 0f,
            onCollapse = {},
            onOpenQueue = {},
            onOpenStats = {},
            onAddToPlaylist = {},
            onRequestLyrics = {},
            onRetryLyrics = {},
        )
    }
}
