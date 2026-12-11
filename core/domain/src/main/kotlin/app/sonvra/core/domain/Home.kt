package app.sonvra.core.domain

import kotlinx.coroutines.flow.Flow

/** Which shelf a [HomeSection] represents. Localization and styling live in the UI. */
enum class HomeSectionType {
    HERO,
    QUICK_PICKS,
    AUTHENTICATED_HOME,
    PUBLIC_DISCOVERY,
    RECENTS,
    ALBUMS,
    FROM_ARTIST,
    BECAUSE_YOU_LISTENED,
    MOODS,
    NEW_IN_LIBRARY,
}

/** A track plus the artist group it came from, used by "From <artist>" shelves. */
data class HomeTrack(
    val track: Track,
    val groupLabel: String? = null,
)

/** A remotely fetched album or single rendered as a large square card. */
data class HomeAlbum(
    val id: String,
    val sourceId: String,
    val title: String,
    val artist: String,
    val artworkUri: String? = null,
    val releaseType: String? = null,
    val trackCount: Int = 0,
)

/**
 * One Home shelf. [isRemote] separates YouTube Music content from local data so
 * the kill switch can hide every remote shelf without recomputing local ones.
 */
data class HomeSection(
    val id: String,
    val type: HomeSectionType,
    val title: String? = null,
    val tracks: List<HomeTrack> = emptyList(),
    val albums: List<HomeAlbum> = emptyList(),
    val artistName: String? = null,
    val isRemote: Boolean = false,
    val isAuthenticated: Boolean = false,
    val loading: Boolean = false,
    val error: Boolean = false,
) {
    val isEmpty: Boolean
        get() = tracks.isEmpty() && albums.isEmpty()
}

data class HomeFeed(
    val sections: List<HomeSection> = emptyList(),
    val updatedAtMs: Long = 0L,
)

/** Per-shelf progress, so one slow or failed source cannot block another. */
data class HomeShelfState(
    val loading: Set<HomeSectionType> = emptySet(),
    val failed: Set<HomeSectionType> = emptySet(),
)

/**
 * Local-first Home data. [feed] must emit without touching the network; remote
 * shelves arrive later as cached rows and after [refresh].
 */
interface HomeFeedRepository {
    fun feed(): Flow<HomeFeed>

    /** Loading and failure flags for each remote shelf family. */
    val shelfState: Flow<HomeShelfState>

    /** True when the last refresh attempted remote shelves and at least one failed. */
    val refreshFailed: Flow<Boolean>

    /** Recomputes local shelves and, when enabled, remote enrichments. */
    suspend fun refresh(force: Boolean = false)

    suspend fun albumDetail(sourceId: String, albumId: String): SourceResult<SourceAlbumDetail>
}
