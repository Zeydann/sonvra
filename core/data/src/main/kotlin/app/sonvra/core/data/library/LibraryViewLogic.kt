package app.sonvra.core.data.library

import app.sonvra.core.domain.Album
import app.sonvra.core.domain.Artist
import app.sonvra.core.domain.LibraryFilter
import app.sonvra.core.domain.LibraryFilterKind
import app.sonvra.core.domain.LibrarySortField
import app.sonvra.core.domain.LibraryView
import app.sonvra.core.domain.SortDirection
import app.sonvra.core.domain.Track

/**
 * Pure view math: filter tracks, then derive albums and artists from the same
 * filtered set so every surface agrees on counts. Kept out of Room so it can be
 * unit tested and so a surface with no rows costs one list pass, not SQL.
 */
object LibraryViewLogic {

    fun apply(tracks: List<Track>, view: LibraryView): List<Track> =
        sort(tracks.filter { matches(it, view.filter) }, view)

    fun albums(tracks: List<Track>, view: LibraryView): List<Album> =
        albumAggregates(apply(tracks, view))
            .sortedWith(albumComparator(view))
            .map { it.album }

    fun artists(tracks: List<Track>, view: LibraryView): List<Artist> =
        artistAggregates(apply(tracks, view))
            .sortedWith(artistComparator(view))
            .map { it.artist }

    fun matches(track: Track, filter: LibraryFilter): Boolean = when (filter.kind) {
        LibraryFilterKind.ALL -> true
        LibraryFilterKind.LIKED -> track.isFavorite
        LibraryFilterKind.DOWNLOADED -> track.sourceId == "local"
        LibraryFilterKind.ARTIST ->
            !filter.value.isNullOrBlank() && track.artist.equals(filter.value, ignoreCase = true)
        LibraryFilterKind.ALBUM ->
            !filter.value.isNullOrBlank() && track.album.orEmpty().equals(
                filter.value,
                ignoreCase = true,
            )
    }

    fun artistsForFilter(tracks: List<Track>): List<String> =
        tracks.map { it.artist }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
            .sortedBy { it.lowercase() }

    fun albumsForFilter(tracks: List<Track>): List<String> =
        tracks.mapNotNull { it.album?.takeIf(String::isNotBlank) }
            .distinctBy { it.lowercase() }
            .sortedBy { it.lowercase() }

    private fun sort(tracks: List<Track>, view: LibraryView): List<Track> {
        val comparator = when (view.sortField) {
            LibrarySortField.ARTIST -> compareBy<Track>(
                { it.artist.lowercase() },
                { it.title.lowercase() },
            )
            LibrarySortField.ALBUM -> compareBy<Track>(
                { it.album.orEmpty().lowercase() },
                { it.title.lowercase() },
            )
            LibrarySortField.DATE_ADDED ->
                compareBy<Track> { it.dateAddedSeconds }.thenBy { it.title.lowercase() }
            LibrarySortField.MOST_PLAYED ->
                compareBy<Track> { it.playCount }.thenBy { it.title.lowercase() }
            LibrarySortField.DURATION ->
                compareBy<Track> { it.durationMs }.thenBy { it.title.lowercase() }
            LibrarySortField.TITLE ->
                compareBy<Track> { it.title.lowercase() }.thenBy { it.artist.lowercase() }
        }
        return tracks.sortedWith(comparator.withDirection(view.direction))
    }

    private data class AlbumAggregate(
        val album: Album,
        val latestAdded: Long,
        val totalPlays: Int,
        val totalDurationMs: Long,
    )

    private fun albumAggregates(tracks: List<Track>): List<AlbumAggregate> =
        tracks.groupBy { track ->
            track.albumId?.takeIf { it.isNotBlank() }
                ?: "album:${track.artist.lowercase()}:${track.album.orEmpty().lowercase()}"
        }.map { (id, rows) ->
            AlbumAggregate(
                album = Album(
                    id = id,
                    title = rows.first().album.orEmpty(),
                    artist = rows.first().artist,
                    artworkUri = rows.firstNotNullOfOrNull { it.artworkUri },
                    trackCount = rows.size,
                ),
                latestAdded = rows.maxOf { it.dateAddedSeconds },
                totalPlays = rows.sumOf { it.playCount },
                totalDurationMs = rows.sumOf { it.durationMs },
            )
        }

    private data class ArtistAggregate(
        val artist: Artist,
        val latestAdded: Long,
        val totalPlays: Int,
        val totalDurationMs: Long,
    )

    private fun artistAggregates(tracks: List<Track>): List<ArtistAggregate> =
        tracks.filter { it.artist.isNotBlank() }
            .groupBy { it.artist.lowercase() }
            .map { (_, rows) ->
                ArtistAggregate(
                    artist = Artist(
                        id = rows.first().artist,
                        name = rows.first().artist,
                        artworkUri = rows.firstNotNullOfOrNull { it.artworkUri },
                        trackCount = rows.size,
                    ),
                    latestAdded = rows.maxOf { it.dateAddedSeconds },
                    totalPlays = rows.sumOf { it.playCount },
                    totalDurationMs = rows.sumOf { it.durationMs },
                )
            }

    private fun albumComparator(view: LibraryView): Comparator<AlbumAggregate> {
        val comparator = when (view.sortField) {
            LibrarySortField.ARTIST ->
                compareBy<AlbumAggregate> { it.album.artist.lowercase() }
                    .thenBy { it.album.title.lowercase() }
            LibrarySortField.DATE_ADDED -> compareBy<AlbumAggregate> { it.latestAdded }
                .thenBy { it.album.title.lowercase() }
            LibrarySortField.MOST_PLAYED -> compareBy<AlbumAggregate> { it.totalPlays }
                .thenBy { it.album.title.lowercase() }
            LibrarySortField.DURATION -> compareBy<AlbumAggregate> { it.totalDurationMs }
                .thenBy { it.album.title.lowercase() }
            else -> compareBy<AlbumAggregate> { it.album.title.lowercase() }
                .thenBy { it.album.artist.lowercase() }
        }
        return comparator.withDirection(view.direction)
    }

    private fun artistComparator(view: LibraryView): Comparator<ArtistAggregate> {
        val comparator = when (view.sortField) {
            LibrarySortField.DATE_ADDED -> compareBy<ArtistAggregate> { it.latestAdded }
                .thenBy { it.artist.name.lowercase() }
            LibrarySortField.MOST_PLAYED -> compareBy<ArtistAggregate> { it.totalPlays }
                .thenBy { it.artist.name.lowercase() }
            LibrarySortField.DURATION -> compareBy<ArtistAggregate> { it.totalDurationMs }
                .thenBy { it.artist.name.lowercase() }
            else -> compareBy<ArtistAggregate> { it.artist.name.lowercase() }
        }
        return comparator.withDirection(view.direction)
    }

    private fun <T> Comparator<T>.withDirection(direction: SortDirection): Comparator<T> =
        if (direction == SortDirection.DESCENDING) reversed() else this
}
