package app.sonvra.core.data.lyrics

import app.sonvra.core.domain.LyricLine
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** JSON keeps the cached timed lines independent of a raw LRC text format. */
internal object LyricsCacheCodec {

    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class Line(val t: Long, val x: String)

    fun encode(lines: List<LyricLine>): String? {
        if (lines.isEmpty()) return null
        return json.encodeToString(lines.map { Line(it.timeMs, it.text) })
    }

    fun decode(raw: String?): List<LyricLine> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            json.decodeFromString<List<Line>>(raw).map { LyricLine(it.t, it.x) }
        }.getOrDefault(emptyList())
    }
}
