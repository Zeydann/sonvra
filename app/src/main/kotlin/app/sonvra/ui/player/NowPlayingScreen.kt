@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package app.sonvra.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconButtonShapes
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.sonvra.R
import app.sonvra.core.designsystem.component.SonvraLoadingIndicator
import app.sonvra.core.designsystem.theme.SonvraShapes
import app.sonvra.core.designsystem.theme.SonvraSizes
import app.sonvra.core.designsystem.theme.SonvraTheme
import app.sonvra.core.designsystem.theme.animatedPlayPauseShape
import app.sonvra.core.designsystem.theme.effectsSpec
import app.sonvra.core.designsystem.theme.spatialSpec
import app.sonvra.core.playback.PlaybackProgress
import app.sonvra.core.playback.PlaybackUiState
import app.sonvra.core.playback.RepeatMode
import app.sonvra.core.domain.LyricLine
import app.sonvra.core.domain.Track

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
) {
    val current = state.current
    val playbackProgress by progress.collectAsStateWithLifecycle()
    // Feed the lyrics panel through a stable provider so the 500 ms position
    // updates do not recompose the panel or its lines.
    val lyricsPosition = rememberUpdatedState(playbackProgress.positionMs)
    val lyricsPositionProvider = remember { { lyricsPosition.value } }
    var showLyrics by rememberSaveable { mutableStateOf(false) }
    var showQueue by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(showLyrics, current?.sourceId, current?.id) {
        val track = current
        if (showLyrics && track != null) onRequestLyrics(track)
    }

    Surface(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                val progress = backProgress.coerceIn(0f, 1f)
                scaleX = 1f - 0.06f * progress
                scaleY = 1f - 0.06f * progress
            },
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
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
                    playbackProgress = playbackProgress,
                    actions = actions,
                    lyricsState = lyricsState,
                    lyricsPositionProvider = lyricsPositionProvider,
                    showLyrics = showLyrics,
                    showQueue = showQueue,
                    onToggleLyrics = { showLyrics = !showLyrics; showQueue = false },
                    onToggleQueue = { showQueue = !showQueue; showLyrics = false },
                    onCollapse = onCollapse,
                    onOpenStats = onOpenStats,
                    onAddToPlaylist = onAddToPlaylist,
                    onRetryLyrics = { current?.let(onRetryLyrics) },
                )
            } else {
                PortraitContent(
                    state = state,
                    current = current,
                    playbackProgress = playbackProgress,
                    actions = actions,
                    lyricsState = lyricsState,
                    lyricsPositionProvider = lyricsPositionProvider,
                    showLyrics = showLyrics,
                    onToggleLyrics = { showLyrics = !showLyrics },
                    onCollapse = onCollapse,
                    onOpenQueue = onOpenQueue,
                    onOpenStats = onOpenStats,
                    onAddToPlaylist = onAddToPlaylist,
                    onRetryLyrics = { current?.let(onRetryLyrics) },
                )
            }
        }
    }
}

@Composable
private fun PortraitContent(
    state: PlaybackUiState,
    current: Track?,
    playbackProgress: PlaybackProgress,
    actions: PlaybackActions,
    lyricsState: LyricsUiState,
    lyricsPositionProvider: () -> Long,
    showLyrics: Boolean,
    onToggleLyrics: () -> Unit,
    onCollapse: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenStats: () -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onRetryLyrics: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onCollapse) {
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = stringResource(R.string.player_collapse),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onToggleLyrics) {
                Icon(
                    imageVector = Icons.Filled.Lyrics,
                    contentDescription = stringResource(
                        if (showLyrics) R.string.lyrics_hide else R.string.lyrics_show,
                    ),
                    tint = if (showLyrics) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            IconButton(
                onClick = { current?.let(onAddToPlaylist) },
                enabled = current != null,
            ) {
                Icon(
                    imageVector = Icons.Filled.PlaylistAdd,
                    contentDescription = stringResource(R.string.playlist_add_to),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onOpenStats) {
                Icon(
                    imageVector = Icons.Filled.GraphicEq,
                    contentDescription = stringResource(R.string.stats_title),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onOpenQueue) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.List,
                    contentDescription = stringResource(R.string.queue_title),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        IssueRow(state, actions)

        val loadingDescription = state.loadingTrack?.let { track ->
            stringResource(R.string.player_loading_track, track.title)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 24.dp, vertical = 8.dp)
                .semantics {
                    if (loadingDescription != null) contentDescription = loadingDescription
                },
            contentAlignment = Alignment.Center,
        ) {
            if (showLyrics) {
                LyricsPanel(
                    state = lyricsState,
                    positionMs = lyricsPositionProvider,
                    onSeek = actions.onSeek,
                    onRetry = onRetryLyrics,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                ArtworkBlock(
                    artworkUri = current?.artworkUri,
                    title = current?.title.orEmpty(),
                    artist = current?.artist.orEmpty(),
                    isPlaying = state.isPlaying,
                )
            }
            if (state.loading) {
                SonvraLoadingIndicator(modifier = Modifier.size(48.dp))
            }
        }

        TitleBlock(
            title = current?.title.orEmpty(),
            artist = current?.artist.orEmpty(),
            modifier = Modifier.padding(horizontal = 24.dp),
        )

        PlaybackSlider(
            positionMs = playbackProgress.positionMs,
            durationMs = playbackProgress.durationMs,
            onSeek = actions.onSeek,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )

        TransportRow(
            state = state,
            actions = actions,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .padding(bottom = 16.dp),
        )
    }
}

@Composable
private fun TwoPaneContent(
    state: PlaybackUiState,
    current: Track?,
    playbackProgress: PlaybackProgress,
    actions: PlaybackActions,
    lyricsState: LyricsUiState,
    lyricsPositionProvider: () -> Long,
    showLyrics: Boolean,
    showQueue: Boolean,
    onToggleLyrics: () -> Unit,
    onToggleQueue: () -> Unit,
    onCollapse: () -> Unit,
    onOpenStats: () -> Unit,
    onAddToPlaylist: (Track) -> Unit,
    onRetryLyrics: () -> Unit,
) {
    val panel = when {
        showLyrics -> PlayerPanel.Lyrics
        showQueue -> PlayerPanel.Queue
        else -> PlayerPanel.Controls
    }
    val panelEffects: FiniteAnimationSpec<Float> = effectsSpec()
    Box(modifier = Modifier.fillMaxSize()) {
        IconButton(
            onClick = onCollapse,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.KeyboardArrowDown,
                contentDescription = stringResource(R.string.player_collapse),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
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
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
                Spacer(Modifier.height(16.dp))
                ModeButtonsRow(
                    current = current,
                    showLyrics = showLyrics,
                    showQueue = showQueue,
                    onToggleLyrics = onToggleLyrics,
                    onToggleQueue = onToggleQueue,
                    onOpenStats = onOpenStats,
                    onAddToPlaylist = onAddToPlaylist,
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
                        transitionSpec = {
                            fadeIn(animationSpec = panelEffects) togetherWith
                                fadeOut(animationSpec = panelEffects)
                        },
                        label = "player-panel",
                    ) { target ->
                        when (target) {
                            PlayerPanel.Controls -> ControlsPane(
                                state = state,
                                current = current,
                                playbackProgress = playbackProgress,
                                actions = actions,
                            )
                            PlayerPanel.Lyrics -> LyricsPane(
                                state = lyricsState,
                                playbackProgress = playbackProgress,
                                isPlaying = state.isPlaying,
                                lyricsPositionProvider = lyricsPositionProvider,
                                actions = actions,
                                onRetryLyrics = onRetryLyrics,
                            )
                            PlayerPanel.Queue -> QueuePane(state, actions)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ControlsPane(
    state: PlaybackUiState,
    current: Track?,
    playbackProgress: PlaybackProgress,
    actions: PlaybackActions,
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
    ) {
        TitleBlock(
            title = current?.title.orEmpty(),
            artist = current?.artist.orEmpty(),
            emphasized = true,
        )
        Spacer(Modifier.height(8.dp))
        IssueRow(state, actions)
        Spacer(Modifier.height(8.dp))
        PlaybackSlider(
            positionMs = playbackProgress.positionMs,
            durationMs = playbackProgress.durationMs,
            onSeek = actions.onSeek,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(16.dp))
        TransportRow(state = state, actions = actions)
    }
}

@Composable
private fun LyricsPane(
    state: LyricsUiState,
    playbackProgress: PlaybackProgress,
    isPlaying: Boolean,
    lyricsPositionProvider: () -> Long,
    actions: PlaybackActions,
    onRetryLyrics: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        LyricsPanel(
            state = state,
            positionMs = lyricsPositionProvider,
            onSeek = actions.onSeek,
            onRetry = onRetryLyrics,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        )
        SlimControlStrip(state = playbackProgress, isPlaying = isPlaying, actions = actions)
    }
}

@Composable
private fun QueuePane(state: PlaybackUiState, actions: PlaybackActions) {
    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = stringResource(R.string.queue_title),
            style = MaterialTheme.typography.titleLargeEmphasized,
            modifier = Modifier.padding(vertical = 8.dp),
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
    state: PlaybackProgress,
    isPlaying: Boolean,
    actions: PlaybackActions,
) {
    val fraction = if (state.durationMs > 0L) {
        (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f)
    } else {
        0f
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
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
                modifier = Modifier.size(20.dp),
            )
        }
        LinearWavyProgressIndicator(
            progress = { fraction },
            modifier = Modifier
                .weight(1f)
                .height(6.dp),
        )
    }
}

@Composable
private fun ModeButtonsRow(
    current: Track?,
    showLyrics: Boolean,
    showQueue: Boolean,
    onToggleLyrics: () -> Unit,
    onToggleQueue: () -> Unit,
    onOpenStats: () -> Unit,
    onAddToPlaylist: (Track) -> Unit,
) {
    val selectedColors = IconButtonDefaults.filledTonalIconToggleButtonColors(
        checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
        checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilledTonalIconToggleButton(
            checked = showLyrics,
            onCheckedChange = { onToggleLyrics() },
            colors = selectedColors,
            modifier = Modifier.size(SonvraSizes.Medium),
        ) {
            Icon(
                imageVector = Icons.Filled.Lyrics,
                contentDescription = stringResource(
                    if (showLyrics) R.string.lyrics_hide else R.string.lyrics_show,
                ),
            )
        }
        FilledTonalIconToggleButton(
            checked = showQueue,
            onCheckedChange = { onToggleQueue() },
            colors = selectedColors,
            modifier = Modifier.size(SonvraSizes.Medium),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.List,
                contentDescription = stringResource(R.string.queue_title),
            )
        }
        FilledTonalIconButton(
            onClick = { current?.let(onAddToPlaylist) },
            enabled = current != null,
            modifier = Modifier.size(SonvraSizes.Medium),
        ) {
            Icon(
                imageVector = Icons.Filled.PlaylistAdd,
                contentDescription = stringResource(R.string.playlist_add_to),
            )
        }
        FilledTonalIconButton(
            onClick = onOpenStats,
            modifier = Modifier.size(SonvraSizes.Medium),
        ) {
            Icon(
                imageVector = Icons.Filled.GraphicEq,
                contentDescription = stringResource(R.string.stats_title),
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
) {
    val scale by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0.92f,
        animationSpec = spatialSpec(),
        label = "artworkScale",
    )
    BoxWithConstraints(modifier = modifier, contentAlignment = Alignment.Center) {
        val edge = minOf(maxWidth, maxHeight)
        TrackArtwork(
            artworkUri = artworkUri,
            modifier = Modifier
                .size(edge)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                },
            cornerRadius = 28.dp,
            contentDescription = "$title by $artist",
        )
    }
}

@Composable
private fun TitleBlock(
    title: String,
    artist: String,
    emphasized: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = if (emphasized) {
                MaterialTheme.typography.headlineMediumEmphasized
            } else {
                MaterialTheme.typography.headlineSmallEmphasized
            },
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = artist,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun IssueRow(state: PlaybackUiState, actions: PlaybackActions) {
    state.issue?.let { issue ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 4.dp),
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
private fun TransportRow(
    state: PlaybackUiState,
    actions: PlaybackActions,
    modifier: Modifier = Modifier,
) {
    val shuffleState = stringResource(
        if (state.shuffleEnabled) R.string.player_state_on else R.string.player_state_off,
    )
    val pressedShapes = IconButtonShapes(
        shape = SonvraShapes.Pill,
        pressedShape = SonvraShapes.Small,
    )
    val selectedColors = IconButtonDefaults.filledTonalIconToggleButtonColors(
        checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
        checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    )
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilledTonalIconToggleButton(
            checked = state.shuffleEnabled,
            onCheckedChange = { actions.onToggleShuffle() },
            colors = selectedColors,
            modifier = Modifier
                .size(SonvraSizes.Medium)
                .semantics { stateDescription = shuffleState },
        ) {
            Icon(
                imageVector = Icons.Filled.Shuffle,
                contentDescription = stringResource(R.string.player_shuffle),
                modifier = Modifier.size(20.dp),
            )
        }

        FilledTonalIconButton(
            onClick = actions.onPrevious,
            shapes = pressedShapes,
            modifier = Modifier.size(SonvraSizes.Medium),
        ) {
            Icon(
                imageVector = Icons.Filled.SkipPrevious,
                contentDescription = stringResource(R.string.player_previous),
                modifier = Modifier.size(24.dp),
            )
        }

        FilledIconButton(
            onClick = actions.onTogglePlayPause,
            shapes = IconButtonShapes(
                shape = animatedPlayPauseShape(state.isPlaying, SonvraSizes.ExtraLarge),
                pressedShape = SonvraShapes.Small,
            ),
            modifier = Modifier.size(SonvraSizes.ExtraLarge),
        ) {
            Icon(
                imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = stringResource(
                    if (state.isPlaying) R.string.player_pause else R.string.player_play,
                ),
                modifier = Modifier.size(32.dp),
            )
        }

        FilledTonalIconButton(
            onClick = actions.onNext,
            shapes = pressedShapes,
            modifier = Modifier.size(SonvraSizes.Medium),
        ) {
            Icon(
                imageVector = Icons.Filled.SkipNext,
                contentDescription = stringResource(R.string.player_next),
                modifier = Modifier.size(24.dp),
            )
        }

        RepeatToggle(
            repeatMode = state.repeatMode,
            onCycle = actions.onCycleRepeat,
            colors = selectedColors,
        )
    }
}

@Composable
private fun RepeatToggle(
    repeatMode: RepeatMode,
    onCycle: () -> Unit,
    colors: androidx.compose.material3.IconToggleButtonColors,
) {
    val active = repeatMode != RepeatMode.OFF
    val repeatState = stringResource(
        when (repeatMode) {
            RepeatMode.OFF -> R.string.player_state_off
            RepeatMode.ALL -> R.string.player_repeat_all
            RepeatMode.ONE -> R.string.player_repeat_one
        },
    )
    Box {
        FilledTonalIconToggleButton(
            checked = active,
            onCheckedChange = { onCycle() },
            colors = colors,
            modifier = Modifier
                .size(SonvraSizes.Medium)
                .semantics { stateDescription = repeatState },
        ) {
            Icon(
                imageVector = Icons.Filled.Repeat,
                contentDescription = stringResource(R.string.player_repeat),
                modifier = Modifier.size(20.dp),
            )
        }
        if (repeatMode == RepeatMode.ONE) {
            Text(
                text = stringResource(R.string.player_repeat_one_badge),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 2.dp, end = 6.dp),
            )
        }
    }
}

@Composable
private fun PlaybackSlider(
    positionMs: Long,
    durationMs: Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val duration = durationMs
    val maxValue = if (duration > 0L) duration.toFloat() else 1f
    val sliderState = rememberSliderState(
        value = positionMs.coerceIn(0L, duration.coerceAtLeast(0L)).toFloat(),
        trackRange = 0f..maxValue,
    )

    LaunchedEffect(positionMs, duration) {
        if (!sliderState.isDragging) {
            sliderState.value = positionMs.coerceIn(0L, duration.coerceAtLeast(0L)).toFloat()
        }
    }

    val displayPosition = if (sliderState.isDragging) {
        sliderState.value.toLong()
    } else {
        positionMs
    }

    Column(modifier = modifier) {
        Surface(
            shape = SonvraShapes.Pill,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Slider(
                state = sliderState,
                onValueChange = { sliderState.value = it },
                onValueChangeFinished = { onSeek(sliderState.value.toLong()) },
                enabled = duration > 0L,
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                    inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .padding(horizontal = 8.dp),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = formatTime(displayPosition),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = formatTime(duration),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
