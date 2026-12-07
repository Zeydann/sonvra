package app.sonvra.core.data.home

import app.sonvra.core.domain.HomeSection
import app.sonvra.core.domain.HomeSectionType
import app.sonvra.core.domain.HomeAlbum
import app.sonvra.core.domain.HomeTrack
import app.sonvra.core.domain.Track

/**
 * Pure Home rules, kept out of the Room and network plumbing so they can be
 * tested without a device: freshness, history de-duplication, artist ranking and
 * kill-switch visibility.
 */
internal object HomeFeedLogic {

    /** 6-hour TTL; an expired cache is shown but refreshed on the next request. */
    fun isFresh(nowMs: Long, fetchedAtMs: Long, ttlMs: Long): Boolean =
        fetchedAtMs > 0L && nowMs - fetchedAtMs < ttlMs

    /** Removes tracks already in play history and duplicate seeds across mixes. */
    fun dedupeMix(candidates: List<Track>, historyIds: Set<String>, limit: Int): List<Track> =
        candidates
            .filter { it.id !in historyIds }
            .distinctBy { it.id }
            .take(limit)

    /**
     * Artists that actually earned a history shelf: at least
     * [minTotalPlays] qualified plays across the library and at least
     * [minArtistPlays] for the artist itself. Unknown or blank artists never
     * qualify, so a phone full of unnamed WhatsApp audio produces no shelf.
     */
    fun qualifiedArtists(
        songs: List<Track>,
        limit: Int,
        minTotalPlays: Int = MIN_TOTAL_PLAYS,
        minArtistPlays: Int = MIN_ARTIST_PLAYS,
    ): List<String> {
        val known = songs.filter { it.playCount > 0 && it.artist.isKnownArtist() }
        if (known.sumOf { it.playCount } < minTotalPlays) return emptyList()
        return known
            .groupBy { it.artist.trim().lowercase() }
            .values
            .filter { group -> group.sumOf { it.playCount } >= minArtistPlays }
            .sortedByDescending { group -> group.sumOf { it.playCount } }
            .map { group -> group.first().artist.trim() }
            .take(limit)
    }

    private fun String.isKnownArtist(): Boolean {
        val normalized = trim().lowercase()
        return normalized.isNotEmpty() && normalized !in UNKNOWN_ARTISTS
    }

    private val UNKNOWN_ARTISTS = setOf("<unknown>", "unknown", "unknown artist")
    private const val MIN_TOTAL_PLAYS = 5
    private const val MIN_ARTIST_PLAYS = 2

    /** Remote shelves must disappear entirely when the source kill switch is off. */
    fun visibleSections(sections: List<HomeSection>, remoteEnabled: Boolean): List<HomeSection> =
        if (remoteEnabled) sections else sections.filterNot { it.isRemote }

    /** A shelf is absent when its own result is empty; a failed sibling cannot hide it. */
    fun albumShelf(albums: List<HomeAlbum>): HomeSection? =
        if (albums.isEmpty()) {
            null
        } else {
            HomeSection(
                id = "albums",
                type = HomeSectionType.ALBUMS,
                albums = albums,
                isRemote = true,
            )
        }

    fun mixShelf(tracks: List<Track>): HomeSection? =
        if (tracks.isEmpty()) {
            null
        } else {
            HomeSection(
                id = "mix",
                type = HomeSectionType.BECAUSE_YOU_LISTENED,
                tracks = tracks.map { HomeTrack(it) },
                isRemote = true,
            )
        }

    /**
     * Combines independent shelf results. Null means "that family failed or had
     * nothing"; the surviving shelves are returned unchanged.
     */
    fun remoteShelves(
        albums: HomeSection?,
        mix: HomeSection?,
        artistShelves: List<HomeSection>,
    ): List<HomeSection> = buildList {
        albums?.let(::add)
        mix?.let(::add)
        addAll(artistShelves)
    }
}
