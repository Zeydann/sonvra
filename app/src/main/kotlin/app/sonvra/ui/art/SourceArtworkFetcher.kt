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
        return SourceFetchResult(
            source = ImageSource(Buffer().write(bytes), options.fileSystem),
            mimeType = null,
            dataSource = DataSource.NETWORK,
        )
    }

    class Factory(
        private val repository: MusicRepository,
    ) : Fetcher.Factory<Uri> {
        override fun create(
            data: Uri,
            options: Options,
            imageLoader: ImageLoader,
        ): Fetcher? = if (data.scheme == SourceArtwork.SCHEME) {
            SourceArtworkFetcher(data, options, repository)
        } else {
            null
        }
    }
}
