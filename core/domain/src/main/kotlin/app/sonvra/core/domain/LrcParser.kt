package app.sonvra.core.domain

/**
 * Minimal, dependency-free LRC parser.
 *
 * Supported input:
 * - `[mm:ss]`, `[mm:ss.xx]`, `[mm:ss.xxx]`, and `[mm:ss:xx]` timestamps
 * - several timestamps on one line, each producing the same text
 * - `[offset:+/-ms]` applied to every timestamp
 * - metadata tags such as `[ti:...]`, `[ar:...]`, `[al:...]`
 * - Enhanced LRC word timings (`<mm:ss.xx>`) are stripped from the text
 *
 * Anything that is not a timestamp or a known metadata tag is ignored when the
 * file contains at least one timestamp. A file without timestamps is reported
 * as plain lyrics through [LrcParseResult.plainFallback].
 */
object LrcParser {

    private val timestampRegex = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val metadataRegex = Regex("""^\[([a-zA-Z]+):(.*)]$""")
    private val wordTimingRegex = Regex("""<\d{1,3}:\d{2}(?:[.:]\d{1,3})?>""")

    private val knownMetadata = setOf("ti", "ar", "al", "au", "by", "length", "re", "ve", "offset")

    data class Result(
        val lines: List<LyricLine>,
        val metadata: Map<String, String>,
        val offsetMs: Long,
        val plainFallback: String?,
    ) {
        val hasTimestamps: Boolean get() = lines.isNotEmpty()
    }

    fun parse(raw: String?): Result {
        if (raw.isNullOrBlank()) {
            return Result(emptyList(), emptyMap(), 0L, null)
        }

        val text = raw.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
        val metadata = LinkedHashMap<String, String>()
        val timed = mutableListOf<Pair<Long, String>>()
        var offsetMs = 0L
        var sawTimestamp = false
        var sawContent = false

        for (sourceLine in text.lines()) {
            val line = sourceLine.trim()
            if (line.isEmpty()) continue

            if (line.startsWith("[")) {
                val meta = metadataRegex.matchEntire(line)
                if (meta != null && meta.groupValues[1].lowercase() in knownMetadata) {
                    val key = meta.groupValues[1].lowercase()
                    val value = meta.groupValues[2].trim()
                    metadata[key] = value
                    if (key == "offset") offsetMs = parseOffset(value)
                    continue
                }
            }

            val matches = timestampRegex.findAll(line).toList()
            if (matches.isEmpty()) {
                // Untimed text is only meaningful when the whole file is plain.
                if (line.isNotBlank()) sawContent = true
                continue
            }

            sawTimestamp = true
            val contentStart = matches.last().range.last + 1
            val lyricText = line
                .substring(contentStart)
                .replace(wordTimingRegex, "")
                .trim()

            matches.forEach { match ->
                val minutes = match.groupValues[1].toLongOrNull() ?: return@forEach
                val seconds = match.groupValues[2].toLongOrNull() ?: return@forEach
                val fractionRaw = match.groupValues[3]
                val fractionMs = when (fractionRaw.length) {
                    0 -> 0L
                    1 -> fractionRaw.toLong() * 100
                    2 -> fractionRaw.toLong() * 10
                    else -> fractionRaw.take(3).toLong()
                }
                val rawTime = minutes * 60_000 + seconds * 1_000 + fractionMs
                timed += rawTime to lyricText
            }
        }

        if (!sawTimestamp) {
            val plain = text.trim().ifEmpty { null }
            return Result(emptyList(), metadata, offsetMs, plain)
        }

        val sorted = timed
            .map { (time, content) -> LyricLine((time + offsetMs).coerceAtLeast(0L), content) }
            .sortedBy { it.timeMs }
            .distinctBy { it.timeMs to it.text }
        val lines = retainInterludeMarkers(sorted)

        // A mixed file can contain timestamped junk and no lyric text. In that
        // case there is still plain-looking content worth showing.
        val plain = if (sawContent) null else text.trim().takeIf { lines.isEmpty() }
        return Result(lines, metadata, offsetMs, plain)
    }

    /**
     * Keeps blank timestamped lines only when they mark a real musical break
     * between two sung lines (at least [EXPLICIT_INTERLUDE_MIN_MS] long).
     * Leading, trailing, duplicate, and short empty timestamps are dropped.
     */
    private fun retainInterludeMarkers(sorted: List<LyricLine>): List<LyricLine> {
        val firstSung = sorted.indexOfFirst { it.text.isNotBlank() }
        val lastSung = sorted.indexOfLast { it.text.isNotBlank() }
        if (firstSung < 0 || lastSung < firstSung) return emptyList()

        val result = ArrayList<LyricLine>(lastSung - firstSung + 1)
        for (i in firstSung..lastSung) {
            val line = sorted[i]
            if (line.text.isNotBlank()) {
                result += line
                continue
            }
            if (result.lastOrNull()?.text?.isBlank() == true) continue
            val nextSungTime = (i + 1..lastSung)
                .firstOrNull { sorted[it].text.isNotBlank() }
                ?.let { sorted[it].timeMs }
                ?: continue
            if (nextSungTime - line.timeMs >= EXPLICIT_INTERLUDE_MIN_MS) {
                result += line
            }
        }
        return result
    }

    private fun parseOffset(value: String): Long {
        val normalized = value.replace("+", "").trim()
        return normalized.toLongOrNull() ?: 0L
    }

    private const val EXPLICIT_INTERLUDE_MIN_MS = 2_500L
}
