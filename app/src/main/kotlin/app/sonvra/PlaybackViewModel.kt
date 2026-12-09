package app.sonvra

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.sonvra.core.domain.Track
import app.sonvra.core.playback.PlaybackManager
import app.sonvra.ui.player.PlaybackActions
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.launch

@HiltViewModel
class PlaybackViewModel @Inject constructor(
    private val playbackManager: PlaybackManager,
) : ViewModel() {

    val state = playbackManager.state
    val progress = playbackManager.progress

    val actions: PlaybackActions = PlaybackActions(
        onTogglePlayPause = playbackManager::togglePlayPause,
        onSeek = playbackManager::seekTo,
        onNext = playbackManager::next,
        onPrevious = playbackManager::previous,
        onToggleShuffle = {
            playbackManager.setShuffleEnabled(!playbackManager.state.value.shuffleEnabled)
        },
        onCycleRepeat = playbackManager::cycleRepeatMode,
        onMoveQueueItem = playbackManager::moveQueueItem,
        onRemoveQueueItem = playbackManager::removeQueueItem,
        onQueueItemClick = playbackManager::seekToQueueItem,
        onAddToQueue = { tracks ->
            viewModelScope.launch { playbackManager.addToQueue(tracks) }
        },
        onPlayTracks = { tracks, index ->
            viewModelScope.launch { playbackManager.play(tracks, index) }
        },
        onRetryPlayback = playbackManager::retry,
        onDismissIssue = playbackManager::dismissIssue,
        onDismiss = playbackManager::dismiss,
    )

    fun play(tracks: List<Track>, index: Int) {
        if (tracks.isEmpty()) return
        viewModelScope.launch { playbackManager.play(tracks, index.coerceIn(0, tracks.lastIndex)) }
    }

    /** Called when the YouTube Music kill switch turns off. */
    fun stopYoutubeMusicIfPlaying() {
        viewModelScope.launch { playbackManager.stopYoutubeMusicIfPlaying() }
    }
}
