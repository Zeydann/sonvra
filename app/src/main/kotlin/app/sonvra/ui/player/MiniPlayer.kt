package app.sonvra.ui.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.sonvra.R
import app.sonvra.core.designsystem.theme.SonvraTheme
import app.sonvra.core.domain.Track
import app.sonvra.core.playback.PlaybackProgress
import app.sonvra.core.playback.PlaybackUiState
import kotlinx.coroutines.flow.StateFlow

@Composable
fun MiniPlayer(
    state: PlaybackUiState,
    progress: StateFlow<PlaybackProgress>,
    actions: PlaybackActions,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val current = state.current ?: state.loadingTrack ?: return
    val loadingDescription = stringResource(R.string.player_loading_track, current.title)
    val playbackProgress by progress.collectAsStateWithLifecycle()
    val fraction = if (playbackProgress.durationMs > 0L) {
        (playbackProgress.positionMs.toFloat() / playbackProgress.durationMs).coerceIn(0f, 1f)
    } else {
        0f
    }

    Surface(
        onClick = onExpand,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 3.dp,
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TrackArtwork(
                    artworkUri = current.artworkUri,
                    modifier = Modifier.size(44.dp),
                    cornerRadius = 10.dp,
                    contentDescription = "${current.title} by ${current.artist}",
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp),
                ) {
                    Text(
                        text = current.title,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = current.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (state.loading) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .semantics { contentDescription = loadingDescription },
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.dp,
                        )
                    }
                } else {
                    IconButton(onClick = actions.onTogglePlayPause) {
                        Icon(
                            imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = stringResource(
                                if (state.isPlaying) R.string.player_pause else R.string.player_play,
                            ),
                        )
                    }
                }
            }
            if (state.loading) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp),
                    gapSize = 0.dp,
                )
            } else {
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp),
                    gapSize = 0.dp,
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun MiniPlayerPreview() {
    val track = Track(
        id = "preview-1",
        title = "Aurora Drift",
        artist = "Sonvra Test Tones",
        durationMs = 24_000L,
    )
    SonvraTheme(darkTheme = false, dynamicColor = false, amoled = false) {
        MiniPlayer(
            state = PlaybackUiState(
                connected = true,
                isPlaying = true,
                current = track,
            ),
            progress = kotlinx.coroutines.flow.MutableStateFlow(
                PlaybackProgress(positionMs = 6_000L, durationMs = 24_000L),
            ),
            actions = PlaybackActions(),
            onExpand = {},
        )
    }
}


