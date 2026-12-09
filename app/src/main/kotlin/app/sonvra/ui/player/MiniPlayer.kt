@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package app.sonvra.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButtonShapes
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.sonvra.R
import app.sonvra.core.designsystem.component.SonvraLoadingIndicator
import app.sonvra.core.designsystem.theme.SonvraShapes
import app.sonvra.core.designsystem.theme.SonvraSizes
import app.sonvra.core.designsystem.theme.SonvraSpacing
import app.sonvra.core.designsystem.theme.SonvraTheme
import app.sonvra.core.designsystem.theme.animatedPlayPauseShape
import app.sonvra.core.designsystem.theme.spatialSpec
import app.sonvra.core.domain.Track
import app.sonvra.core.playback.PlaybackProgress
import app.sonvra.core.playback.PlaybackUiState
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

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
    val dismissDescription = stringResource(R.string.player_dismiss)
    val scope = rememberCoroutineScope()
    val settleSpec = spatialSpec<Float>()
    var widthPx by remember { mutableFloatStateOf(0f) }
    var dragX by remember { mutableFloatStateOf(0f) }
    val fadeSpan = widthPx.coerceAtLeast(1f)

    Surface(
        onClick = onExpand,
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { widthPx = it.width.toFloat() }
            .offset { IntOffset(dragX.roundToInt(), 0) }
            .graphicsLayer { alpha = (1f - abs(dragX) / fadeSpan).coerceIn(0f, 1f) }
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction(dismissDescription) {
                        actions.onDismiss()
                        true
                    },
                )
            }
            .draggable(
                orientation = Orientation.Horizontal,
                state = rememberDraggableState { delta -> dragX += delta },
                onDragStopped = { velocity ->
                    scope.launch {
                        if (MiniPlayerSwipe.shouldDismiss(dragX, widthPx, velocity)) {
                            val exit = MiniPlayerSwipe.exitOffsetPx(dragX, widthPx, velocity)
                            Animatable(dragX).animateTo(exit, tween(180)) { dragX = value }
                            actions.onDismiss()
                            dragX = 0f
                        } else {
                            Animatable(dragX).animateTo(0f, settleSpec) { dragX = value }
                        }
                    }
                },
            ),
        shape = RectangleShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 0.dp,
    ) {
        Column {
            HorizontalDivider(
                thickness = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = SonvraSpacing.Medium,
                        end = SonvraSpacing.Medium,
                        top = SonvraSpacing.Small,
                        bottom = SonvraSpacing.ExtraSmall,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(SonvraSpacing.ExtraSmall),
            ) {
                TrackArtwork(
                    artworkUri = current.artworkUri,
                    modifier = Modifier.size(SonvraSizes.Medium),
                    shape = SonvraShapes.Small,
                    contentDescription = "${current.title} by ${current.artist}",
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = SonvraSpacing.Small),
                ) {
                    Text(
                        text = current.title,
                        style = MaterialTheme.typography.titleMediumEmphasized,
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
                MiniTransportAction(
                    icon = Icons.Filled.SkipPrevious,
                    contentDescription = stringResource(R.string.player_previous),
                    onClick = actions.onPrevious,
                )
                if (state.loading) {
                    Box(
                        modifier = Modifier
                            .size(SonvraSizes.MiniPlay)
                            .semantics { contentDescription = loadingDescription },
                        contentAlignment = Alignment.Center,
                    ) {
                        SonvraLoadingIndicator(modifier = Modifier.size(SonvraSizes.ExtraSmall))
                    }
                } else {
                    FilledIconButton(
                        onClick = actions.onTogglePlayPause,
                        shapes = IconButtonShapes(
                            shape = animatedPlayPauseShape(state.isPlaying, SonvraSizes.MiniPlay),
                            pressedShape = SonvraShapes.Small,
                        ),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        modifier = Modifier.size(SonvraSizes.MiniPlay),
                    ) {
                        Icon(
                            imageVector = if (state.isPlaying) {
                                Icons.Filled.Pause
                            } else {
                                Icons.Filled.PlayArrow
                            },
                            contentDescription = stringResource(
                                if (state.isPlaying) R.string.player_pause else R.string.player_play,
                            ),
                            modifier = Modifier.size(SonvraSizes.GlyphLarge),
                        )
                    }
                }
                MiniTransportAction(
                    icon = Icons.Filled.SkipNext,
                    contentDescription = stringResource(R.string.player_next),
                    onClick = actions.onNext,
                )
            }
            MiniPlayerProgressBar(
                progress = progress,
                loading = state.loading,
            )
        }
    }
}

/** Isolates 100ms progress ticks so the MiniPlayer row never recomposes while playing. */
@Composable
private fun MiniPlayerProgressBar(
    progress: StateFlow<PlaybackProgress>,
    loading: Boolean,
) {
    if (loading) {
        LinearWavyProgressIndicator(
            modifier = Modifier
                .fillMaxWidth()
                .height(SonvraSpacing.Small),
        )
        return
    }
    val playbackProgress by progress.collectAsStateWithLifecycle()
    val fraction = if (playbackProgress.durationMs > 0L) {
        (playbackProgress.positionMs.toFloat() / playbackProgress.durationMs).coerceIn(0f, 1f)
    } else {
        0f
    }
    LinearWavyProgressIndicator(
        progress = { fraction },
        modifier = Modifier
            .fillMaxWidth()
            .height(SonvraSpacing.Small),
    )
}

@Composable
private fun MiniTransportAction(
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
        modifier = Modifier.size(SonvraSizes.MiniTransport),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(SonvraSizes.Glyph),
        )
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
