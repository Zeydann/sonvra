package app.sonvra.core.data.source

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One configured source, minus its secret. Secrets live only in the
 * Keystore-backed store, keyed by this row's id.
 */
@Entity(
    tableName = "sources",
    indices = [Index("priority")],
)
data class SourceEntity(
    @PrimaryKey val id: String,
    val type: String,
    val displayName: String,
    val serverUrl: String,
    val username: String,
    val enabled: Boolean,
    val priority: Int,
    val allowSelfSigned: Boolean,
    val allowCleartext: Boolean,
    val certificatePin: String?,
    val healthStatus: String,
    val healthDetail: String?,
    val lastCheckedAtMs: Long,
    val createdAtMs: Long,
)

/**
 * Cached catalogue rows from a remote source. Same (sourceId, sourceTrackId)
 * identity the rest of the app already uses, so a favourite or a playlist
 * entry points at the same thing whether it came from a server or the phone.
 */
@Entity(
    tableName = "source_tracks",
    primaryKeys = ["sourceId", "sourceTrackId"],
    indices = [Index("sourceId"), Index("lastSyncedAtMs")],
)
data class SourceTrackEntity(
    val sourceId: String,
    val sourceTrackId: String,
    val title: String,
    val artist: String,
    val album: String?,
    val albumId: String?,
    val durationMs: Long,
    val artworkUri: String?,
    val mimeType: String?,
    val isFavorite: Boolean,
    val lastSyncedAtMs: Long,
)
