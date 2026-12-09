package app.sonvra.imports

import app.sonvra.core.domain.ImportMatchStatus
import app.sonvra.core.domain.ImportReviewItem
import app.sonvra.core.domain.ImportSkipReason
import app.sonvra.core.domain.ImportSource
import app.sonvra.core.domain.ImportedPlaylist
import app.sonvra.core.domain.MusicRepository
import app.sonvra.core.domain.PlaylistImportProgress
import app.sonvra.core.domain.PlaylistImportReview
import app.sonvra.core.domain.PlaylistImportWriter
import app.sonvra.core.domain.PlaylistImporter
import app.sonvra.core.domain.PlaylistRepository
import app.sonvra.core.domain.RemotePlaylistSummary
import app.sonvra.core.domain.ResyncMode
import app.sonvra.core.domain.SourceError
import app.sonvra.core.domain.SourceResult
import app.sonvra.core.domain.SpotifyPlaylistLinks
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Imports a public Spotify playlist: read the embed page for titles and
 * artists, then match each row against the sources already configured (for
 * example YouTube Music). Spotify itself only serves DRM audio, so nothing is
 * downloaded from it; the review lists every row that could not be matched
 * instead of dropping it silently.
 */
class SpotifyPlaylistImporter(
    private val client: OkHttpClient,
    private val musicRepository: MusicRepository,
    private val repository: PlaylistRepository,
) : PlaylistImporter {

    override val kind: ImportSource = ImportSource.SPOTIFY_LINK

    override val canListAccountPlaylists: Boolean = false

    override suspend fun listPlaylists(): SourceResult<List<RemotePlaylistSummary>> =
        SourceResult.Failed(SourceError.Unsupported("Paste a Spotify playlist link instead"))

    override suspend fun review(
        remotePlaylistId: String,
        onProgress: (PlaylistImportProgress) -> Unit,
    ): SourceResult<PlaylistImportReview> = withContext(Dispatchers.IO) {
        val playlistId = SpotifyPlaylistLinks.parseId(remotePlaylistId)
            ?: remotePlaylistId.trim().takeIf { SpotifyPlaylistLinks.canonicalEmbedUrl(it) != null }
            ?: return@withContext SourceResult.Failed(SourceError.InvalidInput(BAD_LINK))
        val url = SpotifyPlaylistLinks.canonicalEmbedUrl(playlistId)
            ?: return@withContext SourceResult.Failed(SourceError.InvalidInput(BAD_LINK))
        onProgress(PlaylistImportProgress.Fetching(page = 1, items = 0))

        val html = try {
            fetch(url)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return@withContext SourceResult.Failed(e.toSourceError())
        }
        val playlist = SpotifyEmbedParser.parse(html)
            ?: return@withContext SourceResult.Failed(
                SourceError.MalformedResponse(PLAYER_DATA_MISSING),
            )
        if (playlist.tracks.isEmpty()) {
            return@withContext SourceResult.Failed(SourceError.InvalidInput(EMPTY_PLAYLIST))
        }
        onProgress(
            PlaylistImportProgress.Fetching(
                page = 1,
                items = playlist.tracks.size,
                total = playlist.tracks.size,
            ),
        )

        val items = ArrayList<ImportReviewItem>(playlist.tracks.size)
        playlist.tracks.forEachIndexed { index, row ->
            currentCoroutineContext().ensureActive()
            val item = row.toReviewItem(index)
            items += if (row.playable) {
                val match = match(row)
                if (match == null) {
                    item.copy(status = ImportMatchStatus.NOT_FOUND, reason = ImportSkipReason.UNAVAILABLE)
                } else {
                    item.copy(status = ImportMatchStatus.MATCHED, track = match)
                }
            } else {
                item.copy(status = ImportMatchStatus.NOT_FOUND, reason = ImportSkipReason.UNAVAILABLE)
            }
            onProgress(PlaylistImportProgress.Matching(done = index + 1, total = playlist.tracks.size))
        }

        SourceResult.Success(
            PlaylistImportReview(
                source = kind,
                remotePlaylistId = playlistId,
                title = playlist.title,
                artworkUri = playlist.artworkUrl,
                items = items,
            ),
        )
    }

    override suspend fun importNew(
        review: PlaylistImportReview,
        name: String,
        onProgress: (PlaylistImportProgress) -> Unit,
    ): SourceResult<ImportedPlaylist> =
        PlaylistImportWriter(repository).importNew(name, review, onProgress)

    override suspend fun resync(
        review: PlaylistImportReview,
        playlistId: Long,
        mode: ResyncMode,
        onProgress: (PlaylistImportProgress) -> Unit,
    ): SourceResult<ImportedPlaylist> =
        PlaylistImportWriter(repository).resync(review, playlistId, mode, onProgress)

    private suspend fun match(row: SpotifyEmbedTrack): app.sonvra.core.domain.Track? {
        val query = listOf(row.title, row.artist)
            .filter { it.isNotBlank() }
            .joinToString(" ")
        if (query.isBlank()) return null
        val candidates = musicRepository.searchAll(query, SEARCH_LIMIT)
            .flatMap { it.tracks }
        return SpotifyTrackMatch.best(candidates, row.title, row.artist)
    }

    private fun fetch(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept-Language", "en")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw SpotifyHttpException(response.code)
            }
            return response.body?.string().orEmpty()
        }
    }

    private fun SpotifyEmbedTrack.toReviewItem(position: Int): ImportReviewItem =
        ImportReviewItem(
            position = position,
            videoId = id ?: "spotify:$position",
            title = title,
            artist = artist.ifBlank { UNKNOWN_ARTIST },
            durationMs = durationMs,
        )

    private fun Exception.toSourceError(): SourceError = when (this) {
        is SpotifyHttpException -> when (code) {
            401, 403 -> SourceError.Forbidden("Spotify refused the request")
            404 -> SourceError.Unavailable("Playlist not found")
            in 500..599 -> SourceError.Server(code = code)
            else -> SourceError.Unavailable("Spotify answered $code")
        }
        is java.net.SocketTimeoutException -> SourceError.Timeout(message ?: "Timed out")
        is IOException -> SourceError.Network(message ?: "Network error")
        else -> SourceError.MalformedResponse(message ?: javaClass.simpleName)
    }

    private class SpotifyHttpException(val code: Int) : IOException("HTTP $code")

    private companion object {
        const val SEARCH_LIMIT = 5
        const val BAD_LINK = "BAD_PLAYLIST_LINK"
        const val EMPTY_PLAYLIST = "EMPTY_PLAYLIST"
        const val PLAYER_DATA_MISSING = "SPOTIFY_PLAYER_DATA_MISSING"
        const val UNKNOWN_ARTIST = "Spotify"
        const val USER_AGENT = "Mozilla/5.0 (Linux; Android 14) Sonvra"
    }
}
