package app.sonvra.core.data.music

import app.sonvra.core.domain.QualityLevel
import app.sonvra.core.domain.StreamHandle
import java.net.URI
import java.util.concurrent.ConcurrentHashMap

/**
 * In-memory cache for resolved stream URLs. Signed URLs expire on their own
 * (YouTube puts an `expire` epoch-seconds parameter in the URL), so the entry
 * lifetime is taken from the URL and capped by a safety margin. Nothing is
 * written to disk: a signed URL must not survive the process, let alone a
 * backup.
 *
 * A missing or unparseable expiry uses a conservative default TTL.
 */
class StreamUrlCache(
    private val clock: () -> Long = System::currentTimeMillis,
    private val defaultTtlMs: Long = DEFAULT_TTL_MS,
    private val safetyMarginMs: Long = SAFETY_MARGIN_MS,
) {

    data class Key(
        val sourceId: String,
        val trackId: String,
        val level: QualityLevel,
        val upgradeChain: String = "",
    )

    private data class Entry(
        val handle: StreamHandle,
        val expiresAtMs: Long,
    )

    private val entries = ConcurrentHashMap<Key, Entry>()

    fun get(key: Key): StreamHandle? {
        val entry = entries[key] ?: return null
        if (entry.expiresAtMs <= clock()) {
            entries.remove(key, entry)
            return null
        }
        return entry.handle
    }

    fun put(key: Key, handle: StreamHandle) {
        if (!handle.url.startsWith("http", ignoreCase = true)) return
        val now = clock()
        val expiry = expiryMsFromUrl(handle.url)
        val expiresAt = if (expiry != null) {
            val usable = expiry - safetyMarginMs
            if (usable <= now) return
            usable
        } else {
            now + defaultTtlMs
        }
        entries[key] = Entry(handle, expiresAt)
    }

    fun remove(key: Key) {
        entries.remove(key)
    }

    fun clear() {
        entries.clear()
    }

    companion object {
        private const val DEFAULT_TTL_MS = 4 * 60_000L
        private const val SAFETY_MARGIN_MS = 60_000L

        /** `expire=1730000000` in seconds; null when absent or malformed. */
        fun expiryMsFromUrl(url: String): Long? {
            val query = runCatching { URI(url).rawQuery }.getOrNull() ?: return null
            val value = query.split('&')
                .firstOrNull { it.substringBefore('=') == "expire" }
                ?.substringAfter('=', "")
                ?.toLongOrNull()
                ?: return null
            if (value <= 0L) return null
            return value * 1_000L
        }
    }
}
