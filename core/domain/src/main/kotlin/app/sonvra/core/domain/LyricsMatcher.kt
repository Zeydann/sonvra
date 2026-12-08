package app.sonvra.core.domain

/**
 * Scores search results when an exact LRCLIB lookup misses. Title matters most,
 * then artist, then album, then duration. A duration that is far off acts as a
 * veto because a same-named live version or remix has different timing.
 */
object LyricsMatcher {

    const val DEFAULT_DURATION_TOLERANCE_MS = 10_000L
    private const val MIN_TITLE_SIMILARITY = 0.45
    private const val DEFAULT_MIN_SCORE = 0.55

    fun normalize(value: String): String = value
        .lowercase()
        .replace(Regex("""\([^)]*\)"""), " ")
        .replace(Regex("""\[[^]]*]"""), " ")
        .replace(Regex("""[^\p{L}\p{N} ]"""), " ")
        .replace(Regex("""\s+"""), " ")
        .trim()

    /**
     * Strips YouTube video suffixes such as `(Official Music Video)`,
     * `[Lyric Video]`, `(Live)`, and `feat.` segments so text-based lyrics
     * databases like LRCLIB and KuGou can match video titles cleanly.
     */
    fun cleanTitle(raw: String): String = raw
        .replace(
            Regex(
                """\s*[\(\[](?:official|lyric|lyrics|audio|music\s+video|live|visualizer|mv|hd|4k|remaster(?:ed)?|feat\.?|ft\.?)[^\)\]]*[\)\]]""",
                RegexOption.IGNORE_CASE,
            ),
            " ",
        )
        .replace(Regex("""\s+(?:feat\.?|ft\.?)\s+.*$""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""\s+"""), " ")
        .trim()
        .ifBlank { raw.trim() }

    /** Strips auto-generated YouTube channel suffixes like ` - Topic`. */
    fun cleanArtist(raw: String): String = raw
        .replace(Regex("""\s*-\s*Topic$""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""\s+"""), " ")
        .trim()
        .ifBlank { raw.trim() }

    fun similarity(a: String, b: String): Double {
        val left = normalize(a)
        val right = normalize(b)
        if (left.isEmpty() || right.isEmpty()) return 0.0
        if (left == right) return 1.0

        val levenshtein = 1.0 - levenshteinDistance(left, right).toDouble() /
            maxOf(left.length, right.length).coerceAtLeast(1)

        val leftTokens = left.split(' ').filter { it.isNotBlank() }.toSet()
        val rightTokens = right.split(' ').filter { it.isNotBlank() }.toSet()
        val union = leftTokens + rightTokens
        val tokenScore = if (union.isEmpty()) 0.0 else
            leftTokens.intersect(rightTokens).size.toDouble() / union.size

        return maxOf(levenshtein, tokenScore).coerceIn(0.0, 1.0)
    }

    fun score(
        query: LyricsQuery,
        candidate: LyricsCandidate,
        durationToleranceMs: Long = DEFAULT_DURATION_TOLERANCE_MS,
    ): Double {
        val titleScore = similarity(query.title, candidate.title)
        if (titleScore < MIN_TITLE_SIMILARITY) return 0.0

        val artistScore = if (query.artist.isBlank() || candidate.artist.isBlank()) 0.5
        else similarity(query.artist, candidate.artist)

        val albumScore = if (query.album.isNullOrBlank() || candidate.album.isNullOrBlank()) 0.5
        else similarity(query.album, candidate.album)

        val durationScore: Double
        var penalty = 0.0
        if (query.durationMs > 0 && candidate.durationMs > 0) {
            val difference = kotlin.math.abs(query.durationMs - candidate.durationMs)
            durationScore = (1.0 - difference.toDouble() / durationToleranceMs).coerceIn(0.0, 1.0)
            if (difference > durationToleranceMs) penalty = 0.15
        } else {
            durationScore = 0.5
        }

        return (titleScore * 0.55 + artistScore * 0.30 + albumScore * 0.05 + durationScore * 0.10 - penalty)
            .coerceIn(0.0, 1.0)
    }

    fun best(
        query: LyricsQuery,
        candidates: List<LyricsCandidate>,
        durationToleranceMs: Long = DEFAULT_DURATION_TOLERANCE_MS,
        minScore: Double = DEFAULT_MIN_SCORE,
    ): LyricsCandidate? = candidates
        .map { it to score(query, it, durationToleranceMs) }
        .filter { (_, value) -> value >= minScore }
        .maxByOrNull { (_, value) -> value }
        ?.first

    private fun levenshteinDistance(a: String, b: String): Int {
        val left = a.take(200)
        val right = b.take(200)
        if (left.isEmpty()) return right.length
        if (right.isEmpty()) return left.length

        var previous = IntArray(right.length + 1) { it }
        var current = IntArray(right.length + 1)

        for (i in 1..left.length) {
            current[0] = i
            for (j in 1..right.length) {
                val cost = if (left[i - 1] == right[j - 1]) 0 else 1
                current[j] = minOf(
                    current[j - 1] + 1,
                    previous[j] + 1,
                    previous[j - 1] + cost,
                )
            }
            val swap = previous
            previous = current
            current = swap
        }
        return previous[right.length]
    }
}
