package app.sonvra.core.domain

/** Which library surface a sort and filter choice belongs to. */
enum class LibrarySurface {
    SONGS,
    ALBUMS,
    ARTISTS,
}

/** Fields the user can sort a library surface by. */
enum class LibrarySortField {
    TITLE,
    ARTIST,
    ALBUM,
    DATE_ADDED,
    MOST_PLAYED,
    DURATION,
}

enum class SortDirection {
    ASCENDING,
    DESCENDING,
    ;

    fun toggled(): SortDirection =
        if (this == ASCENDING) DESCENDING else ASCENDING
}

enum class LibraryFilterKind {
    ALL,
    LIKED,
    DOWNLOADED,
    ARTIST,
    ALBUM,
}

/**
 * A filter is either a built-in bucket or an exact artist/album name.
 * Matching is case-insensitive so "Dr. MAD" and "Dr. Mad" stay together.
 */
data class LibraryFilter(
    val kind: LibraryFilterKind = LibraryFilterKind.ALL,
    val value: String? = null,
) {
    fun description(): String = when (kind) {
        LibraryFilterKind.ALL -> "all"
        LibraryFilterKind.LIKED -> "liked"
        LibraryFilterKind.DOWNLOADED -> "downloaded"
        LibraryFilterKind.ARTIST -> "artist:$value"
        LibraryFilterKind.ALBUM -> "album:$value"
    }

    companion object {
        fun parse(raw: String?): LibraryFilter {
            if (raw.isNullOrBlank()) return LibraryFilter()
            return when {
                raw == "liked" -> LibraryFilter(LibraryFilterKind.LIKED)
                raw == "downloaded" -> LibraryFilter(LibraryFilterKind.DOWNLOADED)
                raw.startsWith("artist:") ->
                    LibraryFilter(LibraryFilterKind.ARTIST, raw.removePrefix("artist:"))
                raw.startsWith("album:") ->
                    LibraryFilter(LibraryFilterKind.ALBUM, raw.removePrefix("album:"))
                else -> LibraryFilter()
            }
        }
    }
}

/** Sort and filter selection for one surface. */
data class LibraryView(
    val sortField: LibrarySortField = LibrarySortField.TITLE,
    val direction: SortDirection = SortDirection.ASCENDING,
    val filter: LibraryFilter = LibraryFilter(),
)
