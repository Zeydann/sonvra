package app.sonvra.core.playback

import android.content.ComponentName
import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import app.sonvra.core.domain.LOCAL_SOURCE_ID
import app.sonvra.core.domain.MusicRepository
import app.sonvra.core.domain.PlayHistoryRepository
import app.sonvra.core.domain.Quality
import app.sonvra.core.domain.Stream
import app.sonvra.core.domain.Track
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * UI-facing handle on the playback service. All queue state comes from the
 * MediaController, no local copy is kept.
 */
@Singleton
class PlaybackManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val musicRepository: MusicRepository,
    private val playHistoryRepository: PlayHistoryRepository,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    private val controllerFlow = MutableStateFlow<MediaController?>(null)
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var progressJob: Job? = null

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            publish(player)
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val item = mediaItem ?: return
            // Queue edits (add, remove, restore) also fire a transition for the
            // same item; those are not listens and must not inflate play counts.
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) return
            val sourceId = item.mediaMetadata.extras
                ?.getString(EXTRA_SOURCE_ID)
                ?.takeIf { it.isNotBlank() }
                ?: LOCAL_SOURCE_ID
            if (item.mediaId.isBlank()) return
            scope.launch {
                playHistoryRepository.recordPlay(sourceId, item.mediaId)
            }
        }
    }

    init {
        connect()
    }

    private fun connect() {
        if (controllerFuture != null) return
        val token = SessionToken(
            context,
            ComponentName(context, SonvraPlaybackService::class.java),
        )
        val future = MediaController.Builder(context, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                val controller = runCatching { future.get() }.getOrNull() ?: return@addListener
                controller.addListener(listener)
                controllerFlow.value = controller
                publish(controller)
                startProgressTicker()
            },
            MoreExecutors.directExecutor(),
        )
    }

    private fun startProgressTicker() {
        if (progressJob != null) return
        progressJob = scope.launch {
            while (isActive) {
                controllerFlow.value?.let { controller ->
                    if (controller.isPlaying) {
                        val base = _state.value
                        _state.value = base.copy(
                            positionMs = controller.currentPosition.coerceAtLeast(0L),
                            bufferedPositionMs = controller.bufferedPosition.coerceAtLeast(0L),
                            durationMs = controller.duration.validDuration(),
                        )
                    }
                }
                delay(PROGRESS_INTERVAL_MS)
            }
        }
    }

    suspend fun play(
        tracks: List<Track>,
        startIndex: Int = 0,
        quality: Quality = Quality.BEST,
    ) {
        if (tracks.isEmpty()) return
        val resolved = tracks.mapIndexedNotNull { index, track ->
            musicRepository.resolve(track, quality)?.let { stream -> index to track.toMediaItem(stream) }
        }
        if (resolved.isEmpty()) return
        val target = resolved.indexOfFirst { it.first >= startIndex }.takeIf { it >= 0 }
            ?: resolved.lastIndex

        val controller = awaitController() ?: return
        // Replacing media items does not regenerate ExoPlayer's shuffle
        // permutation. If the queue is created while shuffle is already on,
        // playback starts inside the old permutation and stops early. Toggle
        // the flag around the item change so the service rebuilds the order
        // with the selected track first.
        val shuffle = controller.shuffleModeEnabled
        if (shuffle) controller.shuffleModeEnabled = false
        controller.setMediaItems(resolved.map { it.second }, target, 0L)
        if (shuffle) controller.shuffleModeEnabled = true
        controller.prepare()
        controller.play()
    }

    /**
     * Appends resolved tracks to the current queue. With an empty queue this
     * starts playback so "add to queue" never behaves like a dead button.
     */
    suspend fun addToQueue(
        tracks: List<Track>,
        quality: Quality = Quality.BEST,
    ) {
        if (tracks.isEmpty()) return
        val resolved = tracks.mapNotNull { track ->
            musicRepository.resolve(track, quality)?.let { stream -> track.toMediaItem(stream) }
        }
        if (resolved.isEmpty()) return
        val controller = awaitController() ?: return
        if (controller.mediaItemCount == 0) {
            controller.setMediaItems(resolved, 0, 0L)
            controller.prepare()
            controller.play()
        } else {
            controller.addMediaItems(resolved)
        }
    }

    fun togglePlayPause() {
        controllerFlow.value?.let { controller ->
            if (controller.isPlaying) controller.pause() else controller.play()
        }
    }

    fun seekTo(positionMs: Long) {
        controllerFlow.value?.seekTo(positionMs.coerceAtLeast(0L))
    }

    fun next() {
        controllerFlow.value?.seekToNext()
    }

    fun previous() {
        controllerFlow.value?.seekToPrevious()
    }

    fun setShuffleEnabled(enabled: Boolean) {
        controllerFlow.value?.shuffleModeEnabled = enabled
    }

    fun cycleRepeatMode() {
        val controller = controllerFlow.value ?: return
        controller.repeatMode = when (_state.value.repeatMode) {
            RepeatMode.OFF -> Player.REPEAT_MODE_ALL
            RepeatMode.ALL -> Player.REPEAT_MODE_ONE
            RepeatMode.ONE -> Player.REPEAT_MODE_OFF
        }
    }

    fun moveQueueItem(from: Int, to: Int) {
        val controller = controllerFlow.value ?: return
        if (from == to) return
        if (from !in 0 until controller.mediaItemCount) return
        if (to !in 0 until controller.mediaItemCount) return
        controller.moveMediaItem(from, to)
    }

    fun removeQueueItem(index: Int) {
        val controller = controllerFlow.value ?: return
        if (index !in 0 until controller.mediaItemCount) return
        if (controller.mediaItemCount <= 1) {
            controller.stop()
            controller.clearMediaItems()
            return
        }
        controller.removeMediaItem(index)
    }

    fun seekToQueueItem(index: Int) {
        val controller = controllerFlow.value ?: return
        controller.seekToDefaultPosition(index)
    }

    private suspend fun awaitController(): MediaController? = withTimeoutOrNull(5_000L) {
        controllerFlow.filterNotNull().first()
    }

    private fun publish(player: Player) {
        val queue = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).toTrack() }
        _state.value = PlaybackUiState(
            connected = true,
            isPlaying = player.isPlaying,
            current = player.currentMediaItem?.toTrack(),
            queue = queue,
            currentIndex = player.currentMediaItemIndex.coerceAtLeast(0),
            positionMs = player.currentPosition.coerceAtLeast(0L),
            durationMs = player.duration.validDuration(),
            bufferedPositionMs = player.bufferedPosition.coerceAtLeast(0L),
            shuffleEnabled = player.shuffleModeEnabled,
            repeatMode = player.repeatMode.toRepeatMode(),
        )
    }

    private fun Track.toMediaItem(stream: Stream): MediaItem =
        MediaItem.Builder()
            .setMediaId(id)
            .setUri(stream.url)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(artist)
                    .setAlbumTitle(album)
                    .setArtworkUri(artworkUri?.let(android.net.Uri::parse))
                    .setExtras(android.os.Bundle().apply {
                        putLong(EXTRA_DURATION_MS, durationMs)
                        putString(EXTRA_SOURCE_ID, sourceId)
                    })
                    .build(),
            )
            .build()

    private fun MediaItem.toTrack(): Track {
        val metadata = mediaMetadata
        return Track(
            id = mediaId,
            title = metadata.title?.toString().orEmpty(),
            artist = metadata.artist?.toString().orEmpty(),
            album = metadata.albumTitle?.toString(),
            durationMs = metadata.extras?.getLong(EXTRA_DURATION_MS) ?: 0L,
            artworkUri = metadata.artworkUri?.toString(),
            sourceId = metadata.extras?.getString(EXTRA_SOURCE_ID).orEmpty(),
        )
    }

    private fun Long.validDuration(): Long =
        if (this == C.TIME_UNSET || this < 0L) 0L else this

    private fun Int.toRepeatMode(): RepeatMode = when (this) {
        Player.REPEAT_MODE_ALL -> RepeatMode.ALL
        Player.REPEAT_MODE_ONE -> RepeatMode.ONE
        else -> RepeatMode.OFF
    }

    private companion object {
        const val PROGRESS_INTERVAL_MS = 500L
        const val EXTRA_DURATION_MS = "sonvra.durationMs"
        const val EXTRA_SOURCE_ID = "sonvra.sourceId"
    }
}
