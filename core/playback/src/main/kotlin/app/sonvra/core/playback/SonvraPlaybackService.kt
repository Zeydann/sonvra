package app.sonvra.core.playback

import android.app.PendingIntent
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import okhttp3.OkHttpClient
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import javax.inject.Named

@androidx.annotation.OptIn(UnstableApi::class)
@AndroidEntryPoint
class SonvraPlaybackService : MediaSessionService() {

    @Inject
    lateinit var snapshotStore: PlaybackSnapshotStore

    @Inject
    @Named("playback")
    lateinit var okHttpClient: OkHttpClient

    @Inject
    lateinit var equalizerController: EqualizerController

    private lateinit var player: ExoPlayer
    private var mediaSession: MediaSession? = null
    private val handler = Handler(Looper.getMainLooper())
    private val saveTick = object : Runnable {
        override fun run() {
            saveSnapshot()
            handler.postDelayed(this, SAVE_INTERVAL_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()

        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(
                // DefaultDataSource routes content:// and file:// items to the
                // platform data sources; handing those to OkHttp directly made
                // every restored local queue fail with "Malformed URL" on cold
                // start. Network requests still go through the gated client.
                DefaultMediaSourceFactory(
                    DefaultDataSource.Factory(this, OkHttpDataSource.Factory(okHttpClient)),
                ),
            )
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
        // Audio-only player: skip decoding video tracks on HLS live stations
        // ("Listen together") and muxed fallback streams to save CPU and RAM.
        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
            .build()
        equalizerController.attach(player)

        restoreSnapshot()

        val sessionActivity = packageManager.getLaunchIntentForPackage(packageName)?.let { intent ->
            PendingIntent.getActivity(
                this,
                0,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }

        mediaSession = MediaSession.Builder(this, player)
            .apply { sessionActivity?.let(::setSessionActivity) }
            .build()

        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this).build().apply {
                setSmallIcon(R.drawable.ic_stat_playback)
            },
        )

        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                saveSnapshot()
                handler.removeCallbacks(saveTick)
                if (isPlaying) handler.postDelayed(saveTick, SAVE_INTERVAL_MS)
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                saveSnapshot()
            }

            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                // Queue edits that keep the current item (append, remove,
                // reorder) do not fire a transition, but they must still be
                // persisted for the next service start.
                saveSnapshot()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                saveSnapshot()
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                if (shuffleModeEnabled) {
                    handler.post { rebuildShuffleOrderFromCurrent() }
                }
                saveSnapshot()
            }
        })
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: android.content.Intent?) {
        saveSnapshot()
        if (!player.isPlaying) stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        saveSnapshot()
        equalizerController.release()
        handler.removeCallbacks(saveTick)
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }

    private fun saveSnapshot() {
        if (!::player.isInitialized) return
        if (player.mediaItemCount == 0) {
            snapshotStore.clear()
            return
        }

        val entries = (0 until player.mediaItemCount).mapNotNull { index ->
            val item = player.getMediaItemAt(index)
            val uri = item.localConfiguration?.uri?.toString() ?: return@mapNotNull null
            // Never persist a remote stream URL: it carries per-request auth.
            // Only local content can be replayed without re-resolving.
            if (!uri.startsWith("content://") && !uri.startsWith("file://")) {
                return@mapNotNull null
            }
            val metadata = item.mediaMetadata
            SavedQueueEntry(
                mediaId = item.mediaId,
                uri = uri,
                title = metadata.title?.toString().orEmpty(),
                artist = metadata.artist?.toString().orEmpty(),
                album = metadata.albumTitle?.toString(),
                durationMs = metadata.extras?.getLong(EXTRA_DURATION_MS) ?: 0L,
                artworkUri = metadata.extras?.getString(EXTRA_ARTWORK_URI)
                    ?: metadata.artworkUri?.toString(),
                sourceId = metadata.extras?.getString(EXTRA_SOURCE_ID).orEmpty(),
            )
        }
        if (entries.isEmpty()) return

        snapshotStore.save(
            SavedSession(
                entries = entries,
                index = player.currentMediaItemIndex.coerceIn(0, entries.lastIndex),
                positionMs = player.currentPosition.coerceAtLeast(0L),
                shuffle = player.shuffleModeEnabled,
                repeatMode = player.repeatMode,
            ),
        )
    }

    /**
     * Keeps a shuffled queue playable end to end. ExoPlayer only replaces the
     * shuffle permutation when new media items arrive, so a queue started (or
     * resumed) at an index that is not first in the permutation would stop when
     * the permutation's tail is reached. Rebuilding with the current item first
     * makes the next transitions cover every remaining track.
     */
    private fun rebuildShuffleOrderFromCurrent() {
        if (!::player.isInitialized || !player.shuffleModeEnabled) return
        val count = player.mediaItemCount
        if (count <= 1) return
        val current = player.currentMediaItemIndex
        if (current !in 0 until count) return
        if (player.shuffleOrder.firstIndex == current) return
        player.setShuffleOrder(
            ShuffleOrder.DefaultShuffleOrder(
                ShuffleCycle.permutation(current, count),
                System.nanoTime(),
            ),
        )
    }

    private fun restoreSnapshot() {
        val saved = snapshotStore.load() ?: return
        val pruned = saved.pruneMissing(::localUriExists)
        if (pruned == null) {
            snapshotStore.clear()
            return
        }
        if (pruned.entries.size != saved.entries.size) {
            snapshotStore.save(pruned)
        }
        val items = pruned.entries.map { entry ->
            MediaItem.Builder()
                .setMediaId(entry.mediaId)
                .setUri(entry.uri)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(entry.title)
                        .setArtist(entry.artist)
                        .setAlbumTitle(entry.album)
                        .setArtworkUri(notificationArtworkUri(entry.artworkUri))
                        .setExtras(android.os.Bundle().apply {
                            putLong(EXTRA_DURATION_MS, entry.durationMs)
                            putString(EXTRA_SOURCE_ID, entry.sourceId)
                            putString(EXTRA_ARTWORK_URI, entry.artworkUri)
                        })
                        .build(),
                )
                .build()
        }
        player.setMediaItems(items, pruned.index.coerceIn(0, items.lastIndex), pruned.positionMs)
        player.shuffleModeEnabled = pruned.shuffle
        player.repeatMode = pruned.repeatMode
        player.prepare()
    }

    private fun localUriExists(raw: String): Boolean {
        val uri = runCatching { android.net.Uri.parse(raw) }.getOrNull() ?: return false
        return when (uri.scheme) {
            "file" -> uri.path?.let { java.io.File(it).isFile } == true
            "content" -> runCatching {
                contentResolver.query(uri, arrayOf("_id"), null, null, null)?.use { it.moveToFirst() }
                    ?: false
            }.getOrDefault(false)
            else -> false
        }
    }

    private fun notificationArtworkUri(raw: String?): android.net.Uri? {
        if (raw.isNullOrBlank()) return null
        val uri = runCatching { android.net.Uri.parse(raw) }.getOrNull() ?: return null
        if (uri.scheme == "https" || uri.scheme == "http" ||
            uri.scheme == "content" || uri.scheme == "file"
        ) {
            return uri
        }
        val reference = app.sonvra.core.domain.SourceArtwork.parse(raw) ?: return null
        val resolved = runCatching { android.net.Uri.parse(reference.artworkId) }.getOrNull()
        return resolved?.takeIf { it.scheme == "https" }
    }

    private companion object {
        const val SAVE_INTERVAL_MS = 5_000L
        const val EXTRA_DURATION_MS = "sonvra.durationMs"
        const val EXTRA_SOURCE_ID = "sonvra.sourceId"
        const val EXTRA_ARTWORK_URI = "sonvra.artworkUri"
    }
}
