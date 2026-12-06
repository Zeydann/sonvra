package app.sonvra.core.playback

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import app.sonvra.core.domain.DownloadVerifier
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Media3 is the same player that will read the file offline, so preparing with
 * it is the honest check: extractor support, codec lookup and container all
 * have to succeed, not just "the file has bytes".
 *
 * Runs on the main looper because an [ExoPlayer] must be built and driven
 * there. A prepare that hangs is a failure after [TIMEOUT_MS].
 */
@Singleton
class Media3DownloadVerifier @Inject constructor(
    @ApplicationContext private val context: Context,
) : DownloadVerifier {

    override suspend fun canPlay(path: String): Boolean {
        val file = File(path)
        if (!file.isFile || file.length() <= 0L) return false
        return withContext(Dispatchers.Main) {
            withTimeoutOrNull(TIMEOUT_MS) { prepare(file) } == true
        }
    }

    private suspend fun prepare(file: File): Boolean = suspendCancellableCoroutine { continuation ->
        val player = ExoPlayer.Builder(context).build()
        continuation.invokeOnCancellation { player.release() }
        val listener = object : Player.Listener {
            private var settled = false

            override fun onPlaybackStateChanged(state: Int) {
                if (settled) return
                when (state) {
                    Player.STATE_READY -> {
                        settled = true
                        player.release()
                        if (continuation.isActive) continuation.resume(true)
                    }

                    Player.STATE_ENDED -> {
                        settled = true
                        player.release()
                        if (continuation.isActive) continuation.resume(false)
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                if (settled) return
                settled = true
                player.release()
                if (continuation.isActive) continuation.resume(false)
            }
        }
        player.addListener(listener)
        player.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
        player.prepare()
    }

    private companion object {
        /** A local file either prepares in a moment or is not worth waiting for. */
        const val TIMEOUT_MS = 15_000L
    }
}
