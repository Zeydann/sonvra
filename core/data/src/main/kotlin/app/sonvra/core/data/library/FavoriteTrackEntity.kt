package app.sonvra.core.data.library

import androidx.room.Entity

/**
 * A liked song that lives outside the device library, such as a YouTube Music
 * search result. It stores enough of the track to be replayed later, because
 * remote catalogs cannot be re-queried by id alone.
 */
@Entity(
    tableName = "favorite_tracks",
    primaryKeys = ["sourceId", "trackId"],
)
data class FavoriteTrackEntity(
    val sourceId: String,
    val trackId: String,
    val title: String,
    val artist: String,
    val album: String?,
    val durationMs: Long,
    val artworkUri: String?,
    val mimeType: String?,
    val addedAtMs: Long,
)
