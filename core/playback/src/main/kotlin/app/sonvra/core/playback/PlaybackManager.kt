package app.sonvra.core.playback

import android.content.ComponentName
import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.HttpDataSource
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import app.sonvra.core.domain.LOCAL_SOURCE_ID
import app.sonvra.core.domain.MusicRepository
import app.sonvra.core.domain.PlayHistoryRepository
import app.sonvra.core.domain.SourceError
import app.sonvra.core.domain.SourceResult
import app.sonvra.core.domain.StreamHandle
import app.sonvra.core.domain.Track
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.net.SocketTimeoutException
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

    /** Stream facts for the stats sheet, keyed by "sourceId:trackId". */
    private val handles = mutableMapOf<String, StreamHandle>()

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

        override fun onPlayerError(error: PlaybackException) {
            _state.value = _state.value.copy(issue = error.toIssue())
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
    ) {
        if (tracks.isEmpty()) return
        var issue: PlaybackIssue? = null
        val resolved = tracks.mapIndexedNotNull { index, track ->
            when (val result = musicRepository.resolve(track)) {
                is SourceResult.Success -> {
                    handles[track.key()] = result.value
                    index to track.toMediaItem(result.value)
                }
                is SourceResult.Failed -> {
                    issue = issue ?: result.error.toIssue()
                    null
                }
                is SourceResult.Missing -> {
                    issue = issue ?: PlaybackIssue(
                        kind = PlaybackIssueKind.NOT_FOUND,
                        retryable = false,
                    )
                    null
                }
            }
        }
        if (resolved.isEmpty()) {
            _state.value = _state.value.copy(
                issue = issue ?: PlaybackIssue(PlaybackIssueKind.UNKNOWN),
            )
            return
        }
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
        _state.value = _state.value.copy(issue = issue)
        controller.prepare()
        controller.play()
    }

    /**
     * Appends resolved tracks to the current queue. With an empty queue this
     * starts playback so "add to queue" never behaves like a dead button.
     */
    suspend fun addToQueue(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        var issue: PlaybackIssue? = null
        val resolved = tracks.mapNotNull { track ->
            when (val result = musicRepository.resolve(track)) {
                is SourceResult.Success -> {
                    handles[track.key()] = result.value
                    track.toMediaItem(result.value)
                }
                is SourceResult.Failed -> {
                    issue = issue ?: result.error.toIssue()
                    null
                }
                is SourceResult.Missing -> null
            }
        }
        if (resolved.isEmpty()) {
            if (issue != null) _state.value = _state.value.copy(issue = issue)
            return
        }
        val controller = awaitController() ?: return
        if (controller.mediaItemCount == 0) {
            controller.setMediaItems(resolved, 0, 0L)
            controller.prepare()
            controller.play()
        } else {
            controller.addMediaItems(resolved)
        }
        if (issue != null) _state.value = _state.value.copy(issue = issue)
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

    /** Retries the current item after a network or server error. */
    fun retry() {
        val controller = controllerFlow.value ?: return
        _state.value = _state.value.copy(issue = null)
        controller.prepare()
        controller.play()
    }

    fun dismissIssue() {
        _state.value = _state.value.copy(issue = null)
    }

    private suspend fun awaitController(): MediaController? = withTimeoutOrNull(5_000L) {
        controllerFlow.filterNotNull().first()
    }

    private fun publish(player: Player) {
        val queue = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).toTrack() }
        val current = player.currentMediaItem?.toTrack()
        _state.value = PlaybackUiState(
            connected = true,
            isPlaying = player.isPlaying,
            current = current,
            queue = queue,
            currentIndex = player.currentMediaItemIndex.coerceAtLeast(0),
            positionMs = player.currentPosition.coerceAtLeast(0L),
            durationMs = player.duration.validDuration(),
            bufferedPositionMs = player.bufferedPosition.coerceAtLeast(0L),
            shuffleEnabled = player.shuffleModeEnabled,
            repeatMode = player.repeatMode.toRepeatMode(),
            stats = statsOf(player, current),
            issue = _state.value.issue,
        )
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private fun statsOf(player: Player, current: Track?): PlaybackStats {
        val format: Format? = player.currentTracks.groups.firstOrNull()?.let { group ->
            (0 until group.length)
                .mapNotNull { index -> runCatching { group.getTrackFormat(index) }.getOrNull() }
                .firstOrNull { it.sampleMimeType != null }
        }
        val handle = current?.let { handles[it.key()] }
        if (format == null && handle == null) return PlaybackStats()
        // When the decoder has reported a format, it is the ground truth.
        // Falling back to the source's requested codec there once labelled a
        // decoded PCM stream as the mp3 that had been requested.
        return PlaybackStats(
            sourceName = handle?.sourceName.orEmpty(),
            codec = format?.codecs ?: if (format == null) handle?.codec else null,
            mimeType = format?.sampleMimeType ?: handle?.mimeType,
            bitrateKbps = format?.bitrate?.takeIf { it > 0 }?.let { it / 1_000 }
                ?: if (format == null) handle?.bitrateKbps else null,
            sampleRateHz = format?.sampleRate?.takeIf { it > 0 }
                ?: if (format == null) handle?.sampleRateHz else null,
            bitDepth = if (format == null) handle?.bitDepth else null,
            lossless = handle?.lossless == true,
            transcoded = handle?.transcoded == true,
            fromPlayer = format?.sampleMimeType != null,
        )
    }

    private fun PlaybackException.toIssue(): PlaybackIssue {
        val chain = generateSequence(this as Throwable) { it.cause }.toList()
        val http = chain.filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()
        if (http != null) {
            return when (val code = http.responseCode) {
                401 -> PlaybackIssue(PlaybackIssueKind.UNAUTHORIZED, code, retryable = false)
                403 -> PlaybackIssue(PlaybackIssueKind.FORBIDDEN, code, retryable = false)
                404 -> PlaybackIssue(PlaybackIssueKind.NOT_FOUND, code, retryable = false)
                in 500..599 -> PlaybackIssue(PlaybackIssueKind.SERVER, code)
                else -> PlaybackIssue(PlaybackIssueKind.SERVER, code)
            }
        }
        if (chain.any { it is SocketTimeoutException }) {
            return PlaybackIssue(PlaybackIssueKind.TIMEOUT)
        }
        if (chain.any { it is IOException }) {
            return PlaybackIssue(PlaybackIssueKind.NETWORK)
        }
        return PlaybackIssue(PlaybackIssueKind.UNKNOWN)
    }

    private fun SourceError.toIssue(): PlaybackIssue = when (this) {
        is SourceError.Unauthorized -> PlaybackIssue(
            PlaybackIssueKind.UNAUTHORIZED,
            retryable = false,
        )
        is SourceError.Forbidden -> PlaybackIssue(
            PlaybackIssueKind.FORBIDDEN,
            retryable = false,
        )
        is SourceError.Timeout -> PlaybackIssue(PlaybackIssueKind.TIMEOUT)
        is SourceError.Network -> PlaybackIssue(PlaybackIssueKind.NETWORK)
        is SourceError.Server -> PlaybackIssue(PlaybackIssueKind.SERVER, code)
        is SourceError.Unavailable -> PlaybackIssue(
            PlaybackIssueKind.SOURCE_UNAVAILABLE,
            retryable = false,
        )
        is SourceError.Unsupported, is SourceError.InvalidUrl, is SourceError.InvalidInput,
        is SourceError.MalformedResponse, is SourceError.Certificate, is SourceError.Cancelled,
        -> PlaybackIssue(PlaybackIssueKind.UNKNOWN, retryable = false)
    }

    private fun Track.key(): String = "$sourceId:$id"

    private fun Track.toMediaItem(stream: StreamHandle): MediaItem =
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
