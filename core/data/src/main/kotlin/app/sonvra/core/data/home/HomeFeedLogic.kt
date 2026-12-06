package app.sonvra.core.data.home

import app.sonvra.core.domain.HomeSection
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
}
