package app.sonvra.core.playback

import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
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
import app.sonvra.core.domain.QueueRadioProvider
import app.sonvra.core.domain.SourceError
import app.sonvra.core.domain.SourceResult
import app.sonvra.core.domain.SourceArtwork
import app.sonvra.core.domain.SourceType
import app.sonvra.core.domain.StreamHandle
import app.sonvra.core.domain.Track
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.Optional
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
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
    private val queueRadio: Optional<QueueRadioProvider> = Optional.empty(),
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    private val _progress = MutableStateFlow(PlaybackProgress())
    val progress: StateFlow<PlaybackProgress> = _progress.asStateFlow()

    /** Stream facts for the stats sheet, keyed by "sourceId:trackId". */
    private val handles = mutableMapOf<String, StreamHandle>()

    private val controllerFlow = MutableStateFlow<MediaController?>(null)
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var progressJob: Job? = null
    private var queueFillJob: Job? = null
    private var radioJob: Job? = null
    private var playGeneration = 0
    private var autoRetriedKey: String? = null
    private var lastPlayRequest: Pair<List<Track>, Int>? = null
    private var pendingPlay: Track? = null
    private var pendingRecorded = false
    private var pendingPositionMs = 0L

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            publish(player)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) {
                _state.value = _state.value.copy(loading = false, loadingTrack = null)
            }
            if (playbackState == Player.STATE_ENDED) {
                finalizePending(ended = true)
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val item = mediaItem ?: return
            val sourceId = item.mediaMetadata.extras
                ?.getString(EXTRA_SOURCE_ID)
                ?.takeIf { it.isNotBlank() }
                ?: LOCAL_SOURCE_ID
            if (item.mediaId.isBlank()) return
            val key = "$sourceId:${item.mediaId}"
            // Queue edits (add, remove, restore) also fire a transition for the
            // same item; those are not listens and must not inflate play counts.
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED &&
                pendingPlay?.key() == key
            ) {
                return
            }
            // Close the previous item before the new one becomes current: its
            // last observed position is the only evidence of a short track.
            finalizePending(ended = false)
            // A fresh item deserves a fresh retry budget; the old key must not
            // block a later expiry on the next track.
            if (_state.value.current?.key() != key) {
                autoRetriedKey = null
            }
            pendingPlay = item.toTrack().copy(sourceId = sourceId)
            pendingRecorded = false
            pendingPositionMs = 0L
            maybeTopUpRadioQueue()
        }

        override fun onPlayerError(error: PlaybackException) {
            val issue = error.toIssue()
            _state.value = _state.value.copy(loading = false, loadingTrack = null, issue = issue)
            val current = _state.value.current ?: return
            if (PlaybackRetry.shouldRefresh(issue, autoRetriedKey == current.key())) {
                autoRetriedKey = current.key()
                scope.launch { replug(current) }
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
                        val position = controller.currentPosition.coerceAtLeast(0L)
                        val sampledAt = SystemClock.elapsedRealtime()
                        val duration = controller.duration.validDuration()
                        val buffered = controller.bufferedPosition.coerceAtLeast(0L)
                        val seekable = duration > 0L && controller.isCurrentMediaItemSeekable
                        pendingPositionMs = position
                        maybeRecordPending(position)
                        _progress.value = PlaybackProgress(position, duration, buffered, seekable, sampledAt)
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
        val start = startIndex.coerceIn(0, tracks.lastIndex)
        val generation = ++playGeneration
        queueFillJob?.cancel()
        radioJob?.cancel()
        autoRetriedKey = null
        lastPlayRequest = tracks to start
        val controller = awaitController() ?: return
        if (generation != playGeneration) return
        _state.value = _state.value.copy(
            loading = true,
            loadingTrack = tracks[start],
            issue = null,
        )

        // Start with only the tapped track: a YouTube resolve costs about a
        // second per item, so resolving the whole queue first kept audio
        // waiting as long as the queue was. The rest is resolved in the
        // background and merged in without interrupting playback.
        val first = musicRepository.resolve(tracks[start])
        if (generation != playGeneration) return
        val handle = (first as? SourceResult.Success)?.value
        if (handle == null) {
            val issue = when (first) {
                is SourceResult.Failed -> first.error.toIssue()
                else -> PlaybackIssue(PlaybackIssueKind.NOT_FOUND, retryable = false)
            }
            _state.value = _state.value.copy(loading = false, loadingTrack = null, issue = issue)
            return
        }
        handles[tracks[start].key()] = handle
        val item = tracks[start].toMediaItem(handle)
        // Arm the play rule before the transition fires: the first track of a
        // new queue also arrives as PLAYLIST_CHANGED and would be skipped.
        finalizePending(ended = false)
        pendingPlay = tracks[start]
        pendingRecorded = false
        pendingPositionMs = 0L

        // Replacing media items does not regenerate ExoPlayer's shuffle
        // permutation. If the queue is created while shuffle is already on,
        // playback starts inside the old permutation and stops early. Toggle
        // the flag around the item change so the service rebuilds the order
        // with the selected track first.
        val shuffle = controller.shuffleModeEnabled
        if (shuffle) controller.shuffleModeEnabled = false
        controller.setMediaItems(listOf(item), 0, 0L)
        if (shuffle) controller.shuffleModeEnabled = true
        controller.prepare()
        controller.play()

        queueFillJob = scope.launch {
            fillQueue(tracks, start, controller, generation)
            extendQueueWithRadio(tracks[start], controller, generation)
        }
    }

    /**
     * Appends YouTube Music account-personalized Up Next suggestions to the
     * queue whenever a YouTube Music track is playing and the queue has room
     * for more upcoming songs.
     */
    private suspend fun extendQueueWithRadio(
        seedTrack: Track,
        controller: MediaController,
        generation: Int,
    ) {
        val radio = queueRadio.orElse(null) ?: return
        if (generation != playGeneration) return
        if (musicRepository.sourceType(seedTrack.sourceId) != SourceType.YOUTUBE_MUSIC) return

        val currentIndex = controller.currentMediaItemIndex.coerceAtLeast(0)
        val remaining = (controller.mediaItemCount - 1 - currentIndex).coerceAtLeast(0)
        if (remaining >= TARGET_UPCOMING_QUEUE) return

        val existingIds = (0 until controller.mediaItemCount)
            .map { controller.getMediaItemAt(it).mediaId }
            .toSet()

        val result = withTimeoutOrNull(RADIO_FETCH_TIMEOUT_MS) {
            radio.upNext(
                seedTrack = seedTrack,
                excludeIds = existingIds,
                limit = RADIO_BATCH_SIZE,
            )
        }
        val candidates = (result as? SourceResult.Success)?.value.orEmpty().shuffled()
        if (candidates.isEmpty() || generation != playGeneration) return

        // Resolve suggested streams in small parallel batches so the Queue
        // populates quickly without overloading the extractor.
        val limiter = Semaphore(RADIO_RESOLVE_CONCURRENCY)
        val resolved = coroutineScope {
            candidates.map { track ->
                async {
                    limiter.withPermit {
                        if (generation != playGeneration) return@withPermit null
                        val stream = (musicRepository.resolve(track) as? SourceResult.Success)?.value
                            ?: return@withPermit null
                        track to stream
                    }
                }
            }.awaitAll().filterNotNull()
        }
        if (resolved.isEmpty() || generation != playGeneration) return

        val liveIds = (0 until controller.mediaItemCount)
            .map { controller.getMediaItemAt(it).mediaId }
            .toMutableSet()
        val toAdd = mutableListOf<MediaItem>()
        resolved.forEach { (track, handle) ->
            if (liveIds.add(track.id)) {
                handles[track.key()] = handle
                toAdd += track.toMediaItem(handle)
            }
        }
        if (toAdd.isNotEmpty() && generation == playGeneration) {
            controller.addMediaItems(toAdd)
        }
    }

    private fun maybeTopUpRadioQueue() {
        val controller = controllerFlow.value ?: return
        if (queueFillJob?.isActive == true || radioJob?.isActive == true) return
        val currentIndex = controller.currentMediaItemIndex.coerceAtLeast(0)
        val remaining = (controller.mediaItemCount - 1 - currentIndex).coerceAtLeast(0)
        if (remaining > RADIO_LOW_WATERMARK) return
        val lastItem = if (controller.mediaItemCount > 0) {
            controller.getMediaItemAt(controller.mediaItemCount - 1).toTrack()
        } else {
            return
        }
        val generation = playGeneration
        radioJob = scope.launch {
            extendQueueWithRadio(lastItem, controller, generation)
        }
    }

    /**
     * Resolves the next track first, then the rest, and inserts each item as
     * soon as it is ready. That keeps the auto-advance buffer warm without
     * delaying the tapped track.
     */
    private suspend fun fillQueue(
        tracks: List<Track>,
        start: Int,
        controller: MediaController,
        generation: Int,
    ) {
        val order = buildList {
            for (index in start + 1..tracks.lastIndex) add(index)
            for (index in start - 1 downTo 0) add(index)
        }
        var afterKey = tracks[start].key()
        var beforeKey = tracks[start].key()
        for (index in order) {
            if (generation != playGeneration) return
            val result = musicRepository.resolve(tracks[index])
            if (generation != playGeneration) return
            if (result is SourceResult.Success) {
                val track = tracks[index]
                val item = track.toMediaItem(result.value)
                val anchor = if (index > start) afterKey else beforeKey
                if (!controller.insertItem(item, after = index > start, anchorKey = anchor)) {
                    return
                }
                handles[track.key()] = result.value
                if (index > start) afterKey = track.key() else beforeKey = track.key()
            }
        }
    }

    /** Finds an item by source/id, not by index, because the queue can be reordered. */
    private fun MediaController.insertItem(
        item: MediaItem,
        after: Boolean,
        anchorKey: String,
    ): Boolean {
        val anchorIndex = (0 until mediaItemCount).firstOrNull {
            getMediaItemAt(it).queueKey() == anchorKey
        } ?: return false
        val at = (anchorIndex + if (after) 1 else 0).coerceIn(0, mediaItemCount)
        val shuffle = shuffleModeEnabled
        if (shuffle) shuffleModeEnabled = false
        addMediaItems(at, listOf(item))
        if (shuffle) shuffleModeEnabled = true
        return true
    }

    /**
     * Appends resolved tracks to the current queue. With an empty queue this
     * starts playback so "add to queue" never behaves like a dead button.
     */
    suspend fun addToQueue(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        lastPlayRequest = null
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
        val controller = controllerFlow.value ?: return
        val duration = controller.duration.validDuration()
        if (duration > 0L && !controller.isCurrentMediaItemSeekable) return
        val clamped = if (duration > 0L) {
            positionMs.coerceIn(0L, duration)
        } else {
            positionMs.coerceAtLeast(0L)
        }
        controller.seekTo(clamped)
        _progress.value = _progress.value.copy(
            positionMs = clamped,
            sampledAtElapsedMs = SystemClock.elapsedRealtime(),
        )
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

    /** Stops playback when the user switches the YouTube Music source off. */
    suspend fun stopYoutubeMusicIfPlaying() {
        val current = _state.value.current ?: return
        if (musicRepository.sourceType(current.sourceId) != SourceType.YOUTUBE_MUSIC) return
        ++playGeneration
        queueFillJob?.cancel()
        radioJob?.cancel()
        lastPlayRequest = null
        handles.clear()
        controllerFlow.value?.let { controller ->
            controller.stop()
            controller.clearMediaItems()
        }
        _state.value = _state.value.copy(
            isPlaying = false,
            current = null,
            queue = emptyList(),
            currentIndex = 0,
            loading = false,
            loadingTrack = null,
            issue = null,
            stats = PlaybackStats(),
        )
    }

    /** Retries the current item after a network or server error. */
    fun retry() {
        val controller = controllerFlow.value ?: return
        val current = _state.value.current
        _state.value = _state.value.copy(issue = null)
        val request = lastPlayRequest
        if (current == null && request != null) {
            // The initial resolve failed before any item reached the player.
            // Replaying the original request is the only way back.
            scope.launch { play(request.first, request.second) }
        } else if (current != null && current.sourceId != LOCAL_SOURCE_ID) {
            // Signed stream URLs expire; retrying the old URI can only fail
            // again. Resolve a fresh one first.
            scope.launch { replug(current) }
        } else {
            controller.prepare()
            controller.play()
        }
    }

    /** Re-resolves a remote item and replaces it in place, keeping the queue. */
    private suspend fun replug(track: Track) {
        val generation = playGeneration
        _state.value = _state.value.copy(loading = true, loadingTrack = track, issue = null)
        val result = musicRepository.resolve(track, forceRefresh = true)
        val controller = awaitController() ?: return
        if (generation != playGeneration) return
        // Playback may have advanced or the user may have picked another
        // track while the URL was resolving. Never replace that newer item.
        if (_state.value.current?.key() != track.key()) return
        val handle = (result as? SourceResult.Success)?.value
        if (handle == null) {
            val issue = (result as? SourceResult.Failed)?.error?.toIssue()
                ?: PlaybackIssue(PlaybackIssueKind.NOT_FOUND, retryable = false)
            _state.value = _state.value.copy(loading = false, loadingTrack = null, issue = issue)
            return
        }
        val index = (0 until controller.mediaItemCount).firstOrNull {
            controller.getMediaItemAt(it).queueKey() == track.key()
        } ?: return
        handles[track.key()] = handle
        controller.replaceMediaItem(index, track.toMediaItem(handle))
        controller.prepare()
        controller.play()
    }

    fun dismissIssue() {
        _state.value = _state.value.copy(issue = null)
    }

    /**
     * Swiping the mini player away ends the session: playlist playback stops,
     * the queue is cleared, and the player chrome disappears.
     */
    fun dismiss() {
        ++playGeneration
        queueFillJob?.cancel()
        radioJob?.cancel()
        lastPlayRequest = null
        autoRetriedKey = null
        pendingPlay = null
        pendingRecorded = false
        pendingPositionMs = 0L
        handles.clear()
        controllerFlow.value?.let { controller ->
            controller.stop()
            controller.clearMediaItems()
        }
        _state.value = PlaybackUiState()
        _progress.value = PlaybackProgress()
    }

    private suspend fun awaitController(): MediaController? = withTimeoutOrNull(5_000L) {
        controllerFlow.filterNotNull().first()
    }

    private fun publish(player: Player) {
        val queue = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).toTrack() }
        val current = player.currentMediaItem?.toTrack()
        val previous = _state.value
        val position = player.currentPosition.coerceAtLeast(0L)
        val sampledAt = SystemClock.elapsedRealtime()
        val duration = player.duration.validDuration()
        val buffered = player.bufferedPosition.coerceAtLeast(0L)
        val seekable = duration > 0L && player.isCurrentMediaItemSeekable
        _progress.value = PlaybackProgress(position, duration, buffered, seekable, sampledAt)
        _state.value = PlaybackUiState(
            connected = true,
            isPlaying = player.isPlaying,
            current = current,
            loading = previous.loading,
            loadingTrack = previous.loadingTrack,
            queue = queue,
            currentIndex = player.currentMediaItemIndex.coerceAtLeast(0),
            shuffleEnabled = player.shuffleModeEnabled,
            repeatMode = player.repeatMode.toRepeatMode(),
            stats = statsOf(player, current),
            issue = previous.issue,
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
        return PlaybackStats(
            sourceName = handle?.sourceName.orEmpty(),
            codec = resolveCodec(
                formatCodecs = format?.codecs,
                formatMimeType = format?.sampleMimeType,
                sourceCodec = handle?.codec,
            ),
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

    private fun maybeRecordPending(positionMs: Long) {
        val track = pendingPlay ?: return
        if (pendingRecorded) return
        if (PlayRecordRule.qualifies(positionMs, track.durationMs, ended = false)) {
            recordPending(track)
        }
    }

    private fun finalizePending(ended: Boolean) {
        val track = pendingPlay ?: return
        if (!pendingRecorded && PlayRecordRule.qualifies(pendingPositionMs, track.durationMs, ended)) {
            recordPending(track)
        }
    }

    private fun recordPending(track: Track) {
        pendingRecorded = true
        scope.launch { playHistoryRepository.recordPlay(track) }
    }

    private fun Track.key(): String = "$sourceId:$id"

    private fun MediaItem.queueKey(): String {
        val sourceId = mediaMetadata.extras
            ?.getString(EXTRA_SOURCE_ID)
            ?.takeIf { it.isNotBlank() }
            ?: LOCAL_SOURCE_ID
        return "$sourceId:$mediaId"
    }

    private fun Track.toMediaItem(stream: StreamHandle): MediaItem =
        MediaItem.Builder()
            .setMediaId(id)
            .setUri(stream.url)
            .apply {
                if (!stream.mimeType.isNullOrBlank()) setMimeType(stream.mimeType)
            }
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(artist)
                    .setAlbumTitle(album)
                    .setArtworkUri(notificationArtworkUri(artworkUri))
                    .setExtras(android.os.Bundle().apply {
                        putLong(EXTRA_DURATION_MS, durationMs)
                        putString(EXTRA_SOURCE_ID, sourceId)
                        putString(EXTRA_ARTWORK_URI, artworkUri)
                    })
                    .build(),
            )
            .build()

    /**
     * Media3's notification bitmap loader understands only real URLs/content
     * URIs. A remote track stores a `sonvra-source://` reference, so resolve it
     * to the public HTTPS thumbnail for the notification and lock screen. No
     * credential is stored in that reference.
     */
    private fun notificationArtworkUri(raw: String?): android.net.Uri? {
        if (raw.isNullOrBlank()) return null
        val uri = runCatching { android.net.Uri.parse(raw) }.getOrNull() ?: return null
        if (uri.scheme == "https" || uri.scheme == "http" ||
            uri.scheme == "content" || uri.scheme == "file"
        ) {
            return android.net.Uri.parse(upgradeNotificationGoogleArt(raw))
        }
        val reference = SourceArtwork.parse(raw) ?: return null
        val upgraded = upgradeNotificationGoogleArt(reference.artworkId)
        val resolved = runCatching { android.net.Uri.parse(upgraded) }.getOrNull()
        return resolved?.takeIf { it.scheme == "https" }
    }

    private fun upgradeNotificationGoogleArt(raw: String): String {
        if (!raw.startsWith("https://", ignoreCase = true)) return raw
        val host = runCatching { java.net.URI(raw).host?.lowercase() }.getOrNull() ?: return raw
        val isGooglePhoto = host == "googleusercontent.com" ||
            host.endsWith(".googleusercontent.com") ||
            host == "ggpht.com" ||
            host.endsWith(".ggpht.com")
        if (!isGooglePhoto) return raw
        return raw.replace(GOOGLE_ART_SIZE_SUFFIX, "=w600-h600-l90-rj")
    }

    private fun MediaItem.toTrack(): Track {
        val metadata = mediaMetadata
        return Track(
            id = mediaId,
            title = metadata.title?.toString().orEmpty(),
            artist = metadata.artist?.toString().orEmpty(),
            album = metadata.albumTitle?.toString(),
            durationMs = metadata.extras?.getLong(EXTRA_DURATION_MS) ?: 0L,
            artworkUri = metadata.extras?.getString(EXTRA_ARTWORK_URI)
                ?: metadata.artworkUri?.toString(),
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
        const val PROGRESS_INTERVAL_MS = 50L
        const val TARGET_UPCOMING_QUEUE = 25
        const val RADIO_LOW_WATERMARK = 4
        const val RADIO_BATCH_SIZE = 15
        const val RADIO_RESOLVE_CONCURRENCY = 3
        const val RADIO_FETCH_TIMEOUT_MS = 8_000L
        const val EXTRA_DURATION_MS = "sonvra.durationMs"
        const val EXTRA_SOURCE_ID = "sonvra.sourceId"
        const val EXTRA_ARTWORK_URI = "sonvra.artworkUri"
        private val GOOGLE_ART_SIZE_SUFFIX = Regex("=(?:w\\d+-h\\d+|s\\d+)(?:-[A-Za-z0-9_]+)*$")
    }
}
