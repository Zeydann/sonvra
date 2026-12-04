package app.sonvra.core.data.library

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Aggregated album row. [id] is the MediaStore album id as a string. */
data class AlbumRow(
    @ColumnInfo(name = "id") val id: Long,
    @ColumnInfo(name = "album") val album: String,
    @ColumnInfo(name = "artist") val artist: String?,
    @ColumnInfo(name = "artworkUri") val artworkUri: String?,
    @ColumnInfo(name = "trackCount") val trackCount: Int,
)

/** Aggregated artist row. [name] doubles as the stable id. */
data class ArtistRow(
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "artworkUri") val artworkUri: String?,
    @ColumnInfo(name = "trackCount") val trackCount: Int,
)

@Dao
interface LibraryDao {

    @Query("SELECT * FROM library_tracks ORDER BY title COLLATE NOCASE, artist COLLATE NOCASE")
    fun observeTracks(): Flow<List<LibraryTrackEntity>>

    @Query("SELECT * FROM library_tracks WHERE isFavorite = 1 ORDER BY title COLLATE NOCASE")
    fun observeFavorites(): Flow<List<LibraryTrackEntity>>

    @Query("SELECT * FROM library_tracks ORDER BY dateAddedSeconds DESC, title COLLATE NOCASE")
    fun observeDownloads(): Flow<List<LibraryTrackEntity>>

    @Query(
        "SELECT * FROM library_tracks ORDER BY dateAddedSeconds DESC, title COLLATE NOCASE " +
            "LIMIT :limit",
    )
    fun observeRecent(limit: Int): Flow<List<LibraryTrackEntity>>

    @Query(
        "SELECT * FROM library_tracks WHERE albumId = :albumId " +
            "ORDER BY trackNumber, title COLLATE NOCASE",
    )
    fun observeAlbumTracks(albumId: Long): Flow<List<LibraryTrackEntity>>

    @Query(
        "SELECT * FROM library_tracks WHERE artist = :artist COLLATE NOCASE " +
            "ORDER BY title COLLATE NOCASE",
    )
    fun observeArtistTracks(artist: String): Flow<List<LibraryTrackEntity>>

    @Query(
        "SELECT albumId AS id, album AS album, MIN(artist) AS artist, " +
            "MIN(artworkUri) AS artworkUri, COUNT(*) AS trackCount " +
            "FROM library_tracks GROUP BY albumId, album ORDER BY album COLLATE NOCASE",
    )
    fun observeAlbums(): Flow<List<AlbumRow>>

    @Query(
        "SELECT MIN(artist) AS name, MIN(artworkUri) AS artworkUri, COUNT(*) AS trackCount " +
            "FROM library_tracks WHERE artist != '' " +
            "GROUP BY artist COLLATE NOCASE ORDER BY name COLLATE NOCASE",
    )
    fun observeArtists(): Flow<List<ArtistRow>>

    @Query(
        "SELECT * FROM library_tracks WHERE title LIKE '%' || :query || '%' " +
            "OR artist LIKE '%' || :query || '%' OR album LIKE '%' || :query || '%' " +
            "ORDER BY title COLLATE NOCASE",
    )
    fun searchTracks(query: String): Flow<List<LibraryTrackEntity>>

    @Query(
        "SELECT albumId AS id, album AS album, MIN(artist) AS artist, " +
            "MIN(artworkUri) AS artworkUri, COUNT(*) AS trackCount " +
            "FROM library_tracks WHERE album LIKE '%' || :query || '%' " +
            "GROUP BY albumId, album ORDER BY album COLLATE NOCASE",
    )
    fun searchAlbums(query: String): Flow<List<AlbumRow>>

    @Query(
        "SELECT MIN(artist) AS name, MIN(artworkUri) AS artworkUri, COUNT(*) AS trackCount " +
            "FROM library_tracks WHERE artist LIKE '%' || :query || '%' AND artist != '' " +
            "GROUP BY artist COLLATE NOCASE ORDER BY name COLLATE NOCASE",
    )
    fun searchArtists(query: String): Flow<List<ArtistRow>>

    @Query("SELECT * FROM library_tracks WHERE id = :id")
    suspend fun trackById(id: String): LibraryTrackEntity?

    @Query("SELECT * FROM library_tracks")
    suspend fun allTracks(): List<LibraryTrackEntity>

    @Upsert
    suspend fun upsertAll(tracks: List<LibraryTrackEntity>)

    @Query("DELETE FROM library_tracks WHERE lastSeenScan != :token")
    suspend fun deleteStale(token: Long): Int

    @Query("UPDATE library_tracks SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: String, favorite: Boolean)
}
