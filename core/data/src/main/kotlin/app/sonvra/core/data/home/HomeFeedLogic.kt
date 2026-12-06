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

    /** Distinct artists from an already play-ranked list, case-insensitively. */
    fun topArtists(sortedTracks: List<Track>, limit: Int): List<String> =
        sortedTracks
            .map { it.artist.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
            .take(limit)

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
