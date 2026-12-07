package app.sonvra.source.ytmusic

import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.NewPipe

/**
 * NewPipe Extractor keeps its downloader in a process-wide static. Both the
 * search/playback source and the playlist importer go through this one entry
 * point so they never install a second downloader with different settings.
 */
internal object NewPipeRuntime {

    private val lock = Any()

    fun init(client: OkHttpClient) {
        synchronized(lock) {
            NewPipe.init(YoutubeMusicDownloader(client))
        }
    }
}
