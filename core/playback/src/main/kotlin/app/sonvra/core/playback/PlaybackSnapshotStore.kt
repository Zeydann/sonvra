package app.sonvra.core.playback

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class SavedQueueEntry(
    val mediaId: String,
    val uri: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val durationMs: Long = 0L,
    val artworkUri: String? = null,
    val sourceId: String = "",
)

@Serializable
data class SavedSession(
    val entries: List<SavedQueueEntry> = emptyList(),
    val index: Int = 0,
    val positionMs: Long = 0L,
    val shuffle: Boolean = false,
    val repeatMode: Int = 0,
) {
    /** Drops entries whose backing local URI no longer exists and remaps index/position. */
    fun pruneMissing(exists: (String) -> Boolean): SavedSession? {
        if (entries.isEmpty()) return null
        val activeIndex = index.coerceIn(0, entries.lastIndex)
        val surviving = ArrayList<SavedQueueEntry>(entries.size)
        var remappedIndex = -1
        for (i in entries.indices) {
            val entry = entries[i]
            if (!exists(entry.uri)) continue
            if (i == activeIndex) remappedIndex = surviving.size
            surviving.add(entry)
        }
        if (surviving.isEmpty()) return null
        val keptActive = remappedIndex >= 0
        return copy(
            entries = surviving,
            index = if (keptActive) remappedIndex else 0,
            positionMs = if (keptActive) positionMs.coerceAtLeast(0L) else 0L,
        )
    }
}

/**
 * Survives process death. Holds queue, index and position only, never tokens or
 * signed URLs beyond what is already needed to replay a queued stream.
 */
class PlaybackSnapshotStore(context: Context) {

    private val preferences = context.getSharedPreferences("playback_session", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    fun load(): SavedSession? = preferences.getString(KEY_SESSION, null)
        ?.let { raw -> runCatching { json.decodeFromString<SavedSession>(raw) }.getOrNull() }
        ?.takeIf { it.entries.isNotEmpty() }

    fun save(session: SavedSession) {
        preferences.edit()
            .putString(KEY_SESSION, json.encodeToString(SavedSession.serializer(), session))
            .apply()
    }

    fun clear() {
        preferences.edit().remove(KEY_SESSION).apply()
    }

    private companion object {
        const val KEY_SESSION = "session"
    }
}
