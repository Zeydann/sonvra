@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package app.sonvra.ui.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.sonvra.R
import app.sonvra.core.designsystem.theme.SonvraShapes
import app.sonvra.core.designsystem.theme.SonvraSpacing
import app.sonvra.core.designsystem.theme.effectsSpec
import app.sonvra.core.designsystem.theme.groupedItemShape
import app.sonvra.core.designsystem.theme.spatialSpec
import app.sonvra.core.playback.PlaybackUiState
import app.sonvra.core.playback.QueueDrag

/**
 * Reusable Material 3 Expressive grouped queue list: sculpted outer/inner card
 * corners, tonal primary highlight for the active track, live spring-animated
 * drag-to-reorder with neighbor displacement and haptics, and calm remove buttons.
 */
@Composable
fun QueueList(
    state: PlaybackUiState,
    actions: PlaybackActions,
    modifier: Modifier = Modifier,
) {
    val rowHeight = 68.dp
    val rowPitchPx = with(LocalDensity.current) { (rowHeight + SonvraSpacing.Hairline).toPx() }
    val haptic = LocalHapticFeedback.current
    val moveUpLabel = stringResource(R.string.queue_move_up)
    val moveDownLabel = stringResource(R.string.queue_move_down)
    var draggingIndex by remember { mutableStateOf<Int?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }

    val hoverIndex = draggingIndex?.let { from ->
        QueueDrag.targetIndex(
            from = from,
            dragDyPx = dragOffset,
            rowHeightPx = rowPitchPx.toInt().coerceAtLeast(1),
            size = state.queue.size,
        )
    }

    LaunchedEffect(hoverIndex) {
        if (draggingIndex != null && hoverIndex != null && hoverIndex != draggingIndex) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(
            start = SonvraSpacing.Medium,
            end = SonvraSpacing.Medium,
            bottom = SonvraSpacing.Large,
        ),
        verticalArrangement = Arrangement.spacedBy(SonvraSpacing.Hairline),
    ) {
        itemsIndexed(
            items = state.queue,
            // The queue allows the same track twice, so the media id alone is
            // not unique; qualify it with the position.
            key = { index, track -> "${track.sourceId}:${track.id}#$index" },
            contentType = { _, _ -> "queue_track" },
        ) { index, track ->
            val isCurrent = index == state.currentIndex
            val isDragging = draggingIndex == index
            val targetContainer = when {
                isDragging -> MaterialTheme.colorScheme.secondaryContainer
                isCurrent -> MaterialTheme.colorScheme.primaryContainer
                else -> MaterialTheme.colorScheme.surfaceContainerHigh
            }
            val containerColor by animateColorAsState(
                targetValue = targetContainer,
                animationSpec = effectsSpec(),
                label = "queueRowContainer",
            )
            val liftScale by animateFloatAsState(
                targetValue = if (isDragging) 1.03f else 1f,
                animationSpec = spatialSpec(),
                label = "queueRowScale",
            )
            val liftElevation by animateDpAsState(
                targetValue = if (isDragging) 10.dp else 0.dp,
                animationSpec = spatialSpec(),
                label = "queueRowElevation",
            )
            val neighborShift by animateFloatAsState(
                targetValue = QueueDrag.neighborShiftSteps(index, draggingIndex, hoverIndex) * rowPitchPx,
                animationSpec = spatialSpec(),
                label = "queueNeighborShift",
            )
            val titleColor = when {
                isDragging -> MaterialTheme.colorScheme.onSecondaryContainer
                isCurrent -> MaterialTheme.colorScheme.onPrimaryContainer
                else -> MaterialTheme.colorScheme.onSurface
            }
            val secondaryColor = when {
                isDragging -> MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                isCurrent -> MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f)
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            val itemShape = if (isDragging) {
                SonvraShapes.Card
            } else {
                groupedItemShape(index, state.queue.size)
            }

            Row(
                modifier = Modifier
                    .animateItem(placementSpec = spatialSpec())
                    .fillMaxWidth()
                    .heightIn(min = rowHeight)
                    .zIndex(if (isDragging) 2f else 0f)
                    .graphicsLayer {
                        translationY = if (isDragging) dragOffset else neighborShift
                        scaleX = liftScale
                        scaleY = liftScale
                    }
                    .shadow(elevation = liftElevation, shape = itemShape)
                    .clip(itemShape)
                    .background(containerColor)
                    .pointerInput(index, state.queue.size) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                draggingIndex = index
                                dragOffset = 0f
                            },
                            onDrag = { change, amount ->
                                dragOffset += amount.y
                                change.consume()
                            },
                            onDragEnd = {
                                val from = draggingIndex
                                if (from != null) {
                                    val to = QueueDrag.targetIndex(
                                        from = from,
                                        dragDyPx = dragOffset,
                                        rowHeightPx = rowPitchPx.toInt().coerceAtLeast(1),
                                        size = state.queue.size,
                                    )
                                    if (to != from) actions.onMoveQueueItem(from, to)
                                }
                                draggingIndex = null
                                dragOffset = 0f
                            },
                            onDragCancel = {
                                draggingIndex = null
                                dragOffset = 0f
                            },
                        )
                    }
                    .clickable { actions.onQueueItemClick(index) }
                    .semantics {
                        customActions = buildList {
                            if (index > 0) {
                                add(
                                    CustomAccessibilityAction(moveUpLabel) {
                                        actions.onMoveQueueItem(index, index - 1)
                                        true
                                    },
                                )
                            }
                            if (index < state.queue.lastIndex) {
                                add(
                                    CustomAccessibilityAction(moveDownLabel) {
                                        actions.onMoveQueueItem(index, index + 1)
                                        true
                                    },
                                )
                            }
                        }
                    }
                    .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Filled.DragHandle,
                    contentDescription = stringResource(R.string.queue_reorder),
                    tint = secondaryColor,
                    modifier = Modifier.size(20.dp),
                )
                TrackArtwork(
                    artworkUri = track.artworkUri,
                    modifier = Modifier
                        .padding(start = 10.dp)
                        .size(44.dp),
                    shape = SonvraShapes.Small,
                    contentDescription = "${track.title} by ${track.artist}",
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp),
                ) {
                    Text(
                        text = track.title,
                        style = if (isCurrent) {
                            MaterialTheme.typography.titleMediumEmphasized
                        } else {
                            MaterialTheme.typography.titleSmallEmphasized
                        },
                        color = titleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (isCurrent) {
                            stringResource(R.string.queue_now_playing)
                        } else {
                            track.artist
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = secondaryColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = { actions.onRemoveQueueItem(index) }) {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = stringResource(R.string.queue_remove),
                        tint = secondaryColor,
                    )
                }
            }
        }
    }
}
