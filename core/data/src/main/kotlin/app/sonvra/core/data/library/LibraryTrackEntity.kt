package app.sonvra.core.data.library

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One audio file found by [MediaStoreScanner]. [id] is the MediaStore content
 * URI, which is also the playable URI handed to the player.
 */
@Entity(
    tableName = "library_tracks",
    indices = [
        Index("albumId"),
        Index("artist"),
        Index("isFavorite"),
    ],
)
data class LibraryTrackEntity(
    @PrimaryKey val id: String,
    val mediaId: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val trackNumber: Int,
    val durationMs: Long,
    val mimeType: String?,
    val artworkUri: String?,
    val dateAddedSeconds: Long,
    val isFavorite: Boolean,
    val lastSeenScan: Long,
)
