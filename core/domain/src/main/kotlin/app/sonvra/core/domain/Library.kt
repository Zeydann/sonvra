package app.sonvra.core.domain

/** An album assembled from the tracks stored on the device. */
data class Album(
    val id: String,
    val title: String,
    val artist: String,
    val artworkUri: String? = null,
    val trackCount: Int = 0,
)

/** An artist assembled from the tracks stored on the device. */
data class Artist(
    val id: String,
    val name: String,
    val artworkUri: String? = null,
    val trackCount: Int = 0,
)

/**
 * Outcome of a device scan. A scan that runs without the audio permission
 * reports [permissionGranted] = false and leaves the library untouched.
 */
data class LibraryScanResult(
    val permissionGranted: Boolean,
    val scannedCount: Int = 0,
    val removedCount: Int = 0,
    val error: String? = null,
)

/**
 * Device library. Every query is a cold [kotlinx.coroutines.flow.Flow] so the
 * UI follows Room changes without extra refresh calls.
 */
interface LibraryRepository {
    fun tracks(): kotlinx.coroutines.flow.Flow<List<Track>>
    fun librarySongs(view: LibraryView): kotlinx.coroutines.flow.Flow<List<Track>>
    fun libraryAlbums(view: LibraryView): kotlinx.coroutines.flow.Flow<List<Album>>
    fun libraryArtists(view: LibraryView): kotlinx.coroutines.flow.Flow<List<Artist>>
    fun favoriteTracks(): kotlinx.coroutines.flow.Flow<List<Track>>
    fun downloadedTracks(): kotlinx.coroutines.flow.Flow<List<Track>>
    fun recentTracks(limit: Int): kotlinx.coroutines.flow.Flow<List<Track>>
    /** Tracks actually played on this device, newest play first. */
    fun recentlyPlayedTracks(limit: Int): kotlinx.coroutines.flow.Flow<List<Track>>
    fun albums(): kotlinx.coroutines.flow.Flow<List<Album>>
    fun artists(): kotlinx.coroutines.flow.Flow<List<Artist>>
    fun albumTracks(albumId: String): kotlinx.coroutines.flow.Flow<List<Track>>
    fun artistTracks(artist: String): kotlinx.coroutines.flow.Flow<List<Track>>
    fun searchTracks(query: String): kotlinx.coroutines.flow.Flow<List<Track>>
    fun searchAlbums(query: String): kotlinx.coroutines.flow.Flow<List<Album>>
    fun searchArtists(query: String): kotlinx.coroutines.flow.Flow<List<Artist>>

    suspend fun track(id: String): Track?
    suspend fun searchNow(query: String, limit: Int): List<Track>
    suspend fun setFavorite(trackId: String, favorite: Boolean)

    /**
     * Likes or unlikes any track. Device library rows flip their stored flag;
     * a remote track is remembered as a favorite snapshot so the Liked list can
     * replay it later.
     */
    suspend fun setFavorite(track: Track, favorite: Boolean)

    /** Re-reads MediaStore. Always performs a scan. */
    suspend fun scan(): LibraryScanResult

    /** Scans only when the cached library is missing or older than the throttle. */
    suspend fun ensureFresh()
}
