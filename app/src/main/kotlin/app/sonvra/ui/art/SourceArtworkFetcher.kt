package app.sonvra.ui.art

import android.net.Uri
import app.sonvra.core.domain.MusicRepository
import app.sonvra.core.domain.SourceArtwork
import app.sonvra.core.domain.SourceResult
import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import coil3.size.pxOrElse
import okio.Buffer

/**
 * Resolves `sonvra-source://` artwork through the source that owns it. The
 * reference in the database carries no token, so a playlist entry can keep its
 * cover without storing a credential; the authenticated request happens here,
 * at display time.
 */
class SourceArtworkFetcher(
    private val uri: Uri,
    private val options: Options,
    private val repository: MusicRepository,
) : Fetcher {

    override suspend fun fetch(): FetchResult? {
        val reference = SourceArtwork.parse(uri.toString()) ?: return null
        val size = options.size.width.pxOrElse { 0 }.takeIf { it > 0 }
        val result = repository.coverArt(reference.sourceId, reference.artworkId, size)
        val bytes = (result as? SourceResult.Success)?.value ?: return null
        ArtworkSizeLog.fetched(reference.artworkId, size, bytes.size)
        return SourceFetchResult(
            source = ImageSource(Buffer().write(bytes), options.fileSystem),
            mimeType = null,
            dataSource = DataSource.NETWORK,
        )
    }

    class Factory(
        private val repository: MusicRepository,
    ) : Fetcher.Factory<Any> {

        override fun create(
            data: Any,
            options: Options,
            imageLoader: ImageLoader,
        ): Fetcher? {
            // Coil 3 maps strings to its own `coil3.Uri`, which is not the
            // android.net.Uri type. Compare the textual form so every shape works.
            val raw = data as? String ?: data.toString()
            if (!raw.startsWith("${SourceArtwork.SCHEME}://")) return null
            return SourceArtworkFetcher(Uri.parse(raw), options, repository)
        }
    }
}
