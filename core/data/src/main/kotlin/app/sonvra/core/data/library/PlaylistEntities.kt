package app.sonvra.core.data.library

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * [nameKey] is the case-folded name and carries the unique index, because
 * SQLite in Room tables cannot declare COLLATE NOCASE on an index column.
 */
@Entity(
    tableName = "playlists",
    indices = [
        Index(value = ["nameKey"], unique = true),
        Index(value = ["remoteSource", "remotePlaylistId"]),
    ],
)
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val nameKey: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    /** Set only for playlists imported from a remote service. */
    val remoteSource: String? = null,
    val remotePlaylistId: String? = null,
    val lastSyncedAtMs: Long = 0L,
)

/**
 * A playlist entry identifies its track by (sourceId, sourceTrackId), so the
 * same table accepts local files now and remote or imported tracks later.
 *
 * Metadata is snapshotted at add time. When the source still has the track the
 * repository prefers live library metadata; when it is gone the snapshot keeps
 * the row readable and lets playback skip it instead of crashing.
 */
@Entity(
    tableName = "playlist_tracks",
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index("playlistId"),
        Index(value = ["playlistId", "sourceId", "sourceTrackId"], unique = true),
        Index(value = ["sourceId", "sourceTrackId"]),
    ],
)
data class PlaylistTrackEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val playlistId: Long,
    val sourceId: String,
    val sourceTrackId: String,
    val title: String,
    val artist: String,
    val album: String?,
    val durationMs: Long,
    val artworkUri: String?,
    val mimeType: String?,
    val position: Int,
    val addedAtMs: Long,
)

/**
 * Aggregate start count per (sourceId, sourceTrackId). Metadata is snapshotted
 * on each play so a remote track stays readable in Recents while offline.
 */
@Entity(
    tableName = "track_play_stats",
    primaryKeys = ["sourceId", "sourceTrackId"],
)
data class TrackPlayEntity(
    val sourceId: String,
    val sourceTrackId: String,
    val playCount: Int,
    val lastPlayedAtMs: Long,
    val title: String = "",
    val artist: String = "",
    val album: String? = null,
    val durationMs: Long = 0L,
    val artworkUri: String? = null,
    val mimeType: String? = null,
)

/**
 * One Recents row. Local metadata is preferred from `library_tracks` (it stays
 * fresh after a rescan) and remote metadata comes from the play snapshot.
 */
data class RecentPlayRow(
    val sourceId: String,
    val sourceTrackId: String,
    val title: String,
    val artist: String,
    val album: String?,
    val durationMs: Long,
    val artworkUri: String?,
    val mimeType: String?,
    val playCount: Int,
    val lastPlayedAtMs: Long,
)

/** Projection for playlist covers, one row per artwork-bearing entry. */
data class PlaylistArtworkRow(
    @ColumnInfo(name = "playlistId") val playlistId: Long,
    @ColumnInfo(name = "artworkUri") val artworkUri: String,
)

/** Projection for playlist list rows. */
data class PlaylistSummaryRow(
    @ColumnInfo(name = "id") val id: Long,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "trackCount") val trackCount: Int,
    @ColumnInfo(name = "totalDurationMs") val totalDurationMs: Long,
    @ColumnInfo(name = "updatedAtMs") val updatedAtMs: Long,
    @ColumnInfo(name = "remoteSource") val remoteSource: String? = null,
    @ColumnInfo(name = "remotePlaylistId") val remotePlaylistId: String? = null,
    @ColumnInfo(name = "lastSyncedAtMs") val lastSyncedAtMs: Long = 0L,
)
