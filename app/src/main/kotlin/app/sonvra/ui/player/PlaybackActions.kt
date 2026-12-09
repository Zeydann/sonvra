package app.sonvra.ui.player

import app.sonvra.core.domain.Track

data class PlaybackActions(
    val onTogglePlayPause: () -> Unit = {},
    val onSeek: (Long) -> Unit = {},
    val onNext: () -> Unit = {},
    val onPrevious: () -> Unit = {},
    val onToggleShuffle: () -> Unit = {},
    val onCycleRepeat: () -> Unit = {},
    val onMoveQueueItem: (Int, Int) -> Unit = { _, _ -> },
    val onRemoveQueueItem: (Int) -> Unit = {},
    val onQueueItemClick: (Int) -> Unit = {},
    val onAddToQueue: (List<Track>) -> Unit = {},
    val onPlayTracks: (List<Track>, Int) -> Unit = { _, _ -> },
    val onRetryPlayback: () -> Unit = {},
    val onDismissIssue: () -> Unit = {},
    val onDismiss: () -> Unit = {},
)
