package app.sonvra.imports

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** One playlist row as the public Spotify embed page describes it. */
internal data class SpotifyEmbedTrack(
    val id: String?,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val playable: Boolean,
)

internal data class SpotifyEmbedPlaylist(
    val title: String,
    val artworkUrl: String?,
    val tracks: List<SpotifyEmbedTrack>,
)

/**
 * Reads the playlist the Spotify embed page ships inside its `__NEXT_DATA__`
 * JSON. Only public metadata is read: title, cover, and track titles/artists.
 * No login, no cookie, no audio.
 */
internal object SpotifyEmbedParser {

    private val NEXT_DATA = Regex(
        "<script[^>]*id=\"__NEXT_DATA__\"[^>]*>(.*?)</script>",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )

    fun parse(html: String): SpotifyEmbedPlaylist? {
        val raw = NEXT_DATA.find(html)?.groupValues?.getOrNull(1) ?: return null
        val root = runCatching { Json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return null
        val entity = root
            .objectAt("props", "pageProps", "state", "data", "entity")
            ?: return null
        val title = entity.stringAt("name") ?: entity.stringAt("title") ?: return null
        if (title.isBlank()) return null
        val artwork = entity.objectAt("coverArt")
            ?.arrayAt("sources")
            ?.firstObjectOrNull()
            ?.stringAt("url")
        val tracks = entity.arrayAt("trackList").orEmpty().mapNotNull { element ->
            element.objectOrNull()?.toEmbedTrack()
        }
        return SpotifyEmbedPlaylist(
            title = title.trim(),
            artworkUrl = artwork,
            tracks = tracks,
        )
    }

    private fun JsonObject.toEmbedTrack(): SpotifyEmbedTrack? {
        val title = stringAt("title")?.trim().orEmpty()
        if (title.isBlank()) return null
        val uri = stringAt("uri").orEmpty()
        val id = uri.substringAfterLast(':').takeIf {
            uri.startsWith("spotify:track:") && it.isNotBlank()
        }
        val playable = booleanAt("isPlayable") != false
        val duration = longAt("duration") ?: 0L
        return SpotifyEmbedTrack(
            id = id,
            title = title,
            artist = stringAt("subtitle")?.trim().orEmpty(),
            durationMs = duration.coerceAtLeast(0L),
            playable = playable,
        )
    }

    private fun JsonObject.objectAt(vararg keys: String): JsonObject? {
        var current: JsonObject? = this
        for (key in keys) {
            current = current?.get(key)?.objectOrNull() ?: return null
        }
        return current
    }

    private fun JsonObject.stringAt(key: String): String? =
        (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

    private fun JsonObject.booleanAt(key: String): Boolean? =
        (get(key) as? JsonPrimitive)?.takeIf { !it.isString }?.let {
            it.contentOrNull?.toBooleanStrictOrNull()
        }

    private fun JsonObject.longAt(key: String): Long? =
        (get(key) as? JsonPrimitive)?.takeIf { !it.isString }?.contentOrNull?.toLongOrNull()

    private fun JsonObject.arrayAt(key: String): JsonArray? =
        get(key) as? JsonArray

    private fun JsonElement.objectOrNull(): JsonObject? = this as? JsonObject

    private fun JsonArray.firstObjectOrNull(): JsonObject? =
        firstOrNull()?.objectOrNull()
}
