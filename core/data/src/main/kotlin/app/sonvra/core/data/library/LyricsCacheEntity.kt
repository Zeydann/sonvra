package app.sonvra.core.data.library

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Cached lyrics for one M4 track identity. Track ids are content URIs, so the
 * pair of source id and track id is the stable key. Lookup metadata is stored
 * for diagnostics and so a renamed file can still show why a match was made.
 */
@Entity(
    tableName = "lyrics_cache",
    primaryKeys = ["sourceId", "sourceTrackId"],
)
data class LyricsCacheEntity(
    val sourceId: String,
    val sourceTrackId: String,
    val title: String,
    val artist: String,
    val albumName: String?,
    val durationMs: Long,
    val providerId: String,
    val instrumental: Boolean,
    val plainText: String?,
    val syncedLinesJson: String?,
    val fetchedAtMs: Long,
    val lastAccessedAtMs: Long,
)
