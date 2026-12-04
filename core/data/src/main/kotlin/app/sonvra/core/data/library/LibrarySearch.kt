package app.sonvra.core.data.library

/** Case-insensitive matching used by on-device search and its unit tests. */
object LibrarySearch {

    fun matches(track: LibraryTrackEntity, query: String): Boolean {
        val needle = query.trim()
        if (needle.isEmpty()) return true
        return track.title.contains(needle, ignoreCase = true) ||
            track.artist.contains(needle, ignoreCase = true) ||
            track.album.contains(needle, ignoreCase = true)
    }
}
