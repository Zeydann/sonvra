package app.sonvra.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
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
import app.sonvra.core.designsystem.theme.SonvraTheme
import app.sonvra.core.playback.PlaybackProgress
import app.sonvra.core.playback.PlaybackUiState
import app.sonvra.core.playback.RepeatMode
import app.sonvra.core.domain.LyricLine
import app.sonvra.core.domain.Track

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
    val shuffleState = stringResource(
        if (state.shuffleEnabled) R.string.player_state_on else R.string.player_state_off,
    )
    var showLyrics by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(showLyrics, current?.sourceId, current?.id) {
        val track = current
        if (showLyrics && track != null) onRequestLyrics(track)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .graphicsLayer {
                val progress = backProgress.coerceIn(0f, 1f)
                scaleX = 1f - 0.06f * progress
                scaleY = 1f - 0.06f * progress
            }
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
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
            IconButton(onClick = { showLyrics = !showLyrics }) {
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
                    onRetry = { current?.let(onRetryLyrics) },
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                BoxWithConstraints {
                    val edge = minOf(maxWidth, maxHeight)
                    TrackArtwork(
                        artworkUri = current?.artworkUri,
                        modifier = Modifier.size(edge),
                        cornerRadius = 24.dp,
                        contentDescription = current?.let { "${it.title} by ${it.artist}" },
                    )
                }
            }
            if (state.loading) {
                // Sits over the artwork so the cover stays in place while the
                // first stream URL is resolved.
                CircularProgressIndicator(
                    modifier = Modifier.size(48.dp),
                    strokeWidth = 3.dp,
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
        ) {
            Text(
                text = current?.title.orEmpty(),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = current?.artist.orEmpty(),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        PlaybackSlider(
            positionMs = playbackProgress.positionMs,
            durationMs = playbackProgress.durationMs,
            onSeek = actions.onSeek,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .padding(bottom = 16.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconToggleButton(
                checked = state.shuffleEnabled,
                onCheckedChange = { actions.onToggleShuffle() },
                modifier = Modifier.semantics {
                    stateDescription = shuffleState
                },
            ) {
                Icon(
                    imageVector = Icons.Filled.Shuffle,
                    contentDescription = stringResource(R.string.player_shuffle),
                    tint = if (state.shuffleEnabled) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }

            IconButton(onClick = actions.onPrevious) {
                Icon(
                    imageVector = Icons.Filled.SkipPrevious,
                    contentDescription = stringResource(R.string.player_previous),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(32.dp),
                )
            }

            FilledIconButton(
                onClick = actions.onTogglePlayPause,
                modifier = Modifier.size(64.dp),
            ) {
                Icon(
                    imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = stringResource(
                        if (state.isPlaying) R.string.player_pause else R.string.player_play,
                    ),
                    modifier = Modifier.size(32.dp),
                )
            }

            IconButton(onClick = actions.onNext) {
                Icon(
                    imageVector = Icons.Filled.SkipNext,
                    contentDescription = stringResource(R.string.player_next),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(32.dp),
                )
            }

            RepeatButton(
                repeatMode = state.repeatMode,
                onClick = actions.onCycleRepeat,
            )
        }
    }
}

@Composable
private fun RepeatButton(
    repeatMode: RepeatMode,
    onClick: () -> Unit,
) {
    val active = repeatMode != RepeatMode.OFF
    val repeatState = stringResource(
        when (repeatMode) {
            RepeatMode.OFF -> R.string.player_state_off
            RepeatMode.ALL -> R.string.player_repeat_all
            RepeatMode.ONE -> R.string.player_repeat_one
        },
    )
    IconButton(
        onClick = onClick,
        modifier = Modifier.semantics {
            stateDescription = repeatState
        },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Filled.Repeat,
                contentDescription = stringResource(R.string.player_repeat),
                tint = if (active) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(28.dp),
            )
            if (repeatMode == RepeatMode.ONE) {
                Text(
                    text = stringResource(R.string.player_repeat_one_badge),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(top = 8.dp),
                )
            }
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
        Slider(
            state = sliderState,
            onValueChange = { sliderState.value = it },
            onValueChangeFinished = { onSeek(sliderState.value.toLong()) },
            enabled = duration > 0L,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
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

@Preview(showBackground = true)
@Composable
private fun NowPlayingPreview() {
    val track = Track(
        id = "preview-1",
        title = "Aurora Drift",
        artist = "Sonvra Test Tones",
        album = "Debug Sessions",
        durationMs = 24_000L,
    )
    SonvraTheme(darkTheme = false, dynamicColor = false, amoled = false) {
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
