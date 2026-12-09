package app.sonvra.imports

import app.sonvra.core.domain.Track

/**
 * Picks the source result that likely is the Spotify row it came from. Search
 * engines answer a query for "Song Artist" with duplicates, remixes and live
 * versions, so the title has to agree before a match is accepted; the artist
 * only breaks ties.
 */
internal object SpotifyTrackMatch {

    private val PARENTHETICAL = Regex("\\(.*?\\)|\\[.*?\\]")
    private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")

    fun best(candidates: List<Track>, title: String, artist: String): Track? {
        val wantedTitle = normalize(title)
        if (wantedTitle.isEmpty()) return null
        val wantedArtist = normalize(artist)
        return candidates
            .map { it to score(it, wantedTitle, wantedArtist) }
            .filter { it.second > 0 }
            .sortedWith(
                compareByDescending<Pair<Track, Int>> { it.second }
                    .thenBy { it.first.title.length },
            )
            .firstOrNull()
            ?.first
    }

    fun score(track: Track, wantedTitle: String, wantedArtist: String): Int {
        val title = normalize(track.title)
        if (title.isEmpty()) return 0
        var score = when {
            title == wantedTitle -> 3
            title.contains(wantedTitle) || wantedTitle.contains(title) -> 2
            else -> return 0
        }
        if (wantedArtist.isNotEmpty() && normalize(track.artist).contains(wantedArtist)) {
            score += 1
        }
        return score
    }

    fun normalize(value: String): String = value.lowercase()
        .replace(PARENTHETICAL, " ")
        .replace(NON_WORD, " ")
        .trim()
        .replace(Regex("\\s+"), " ")
}
