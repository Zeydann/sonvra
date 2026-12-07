package app.sonvra.core.data.home

import app.sonvra.core.data.library.LibraryDao
import app.sonvra.core.data.library.TrackPlayDao
import app.sonvra.core.data.settings.SettingsRepository
import app.sonvra.core.data.source.SourceRegistry
import app.sonvra.core.domain.HomeAlbum
import app.sonvra.core.domain.HomeFeed
import app.sonvra.core.domain.HomeFeedRepository
import app.sonvra.core.domain.HomeSection
import app.sonvra.core.domain.HomeSectionType
import app.sonvra.core.domain.HomeShelfState
import app.sonvra.core.domain.HomeTrack
import app.sonvra.core.domain.LibraryRepository
import app.sonvra.core.domain.LibrarySortField
import app.sonvra.core.domain.LibraryView
import app.sonvra.core.domain.MusicRepository
import app.sonvra.core.domain.MusicSource
import app.sonvra.core.domain.PlayHistoryRepository
import app.sonvra.core.domain.SortDirection
import app.sonvra.core.domain.SourceAlbum
import app.sonvra.core.domain.SourceAlbumDetail
import app.sonvra.core.domain.SourceError
import app.sonvra.core.domain.SourceResult
import app.sonvra.core.domain.SourceType
import app.sonvra.core.domain.Track
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Local-first Home feed.
 *
 * Local shelves come straight from Room, so Home paints offline and instantly.
 * Remote shelves are derived only from public YouTube Music calls, run at most
 * two at a time with a short timeout, cached for [CACHE_TTL_MS], and hidden
 * entirely when the source kill switch is off.
 */
@Singleton
class DefaultHomeFeedRepository @Inject constructor(
    private val library: LibraryRepository,
    private val music: MusicRepository,
    private val registry: SourceRegistry,
    private val settings: SettingsRepository,
    private val cacheDao: HomeCacheDao,
    private val historyDao: TrackPlayDao,
    private val playHistory: PlayHistoryRepository,
) : HomeFeedRepository {

    private val remoteSemaphore = Semaphore(MAX_PARALLEL_REMOTE)
    private val remoteFailures = AtomicInteger(0)
    private val refreshFailedState = MutableStateFlow(false)
    private val shelfStates = MutableStateFlow(HomeShelfState())

    override val refreshFailed: Flow<Boolean> = refreshFailedState
    override val shelfState: Flow<HomeShelfState> = shelfStates

    override fun feed(): Flow<HomeFeed> = combine(
        playHistory.recent(RECENTS_LIMIT),
        library.recentTracks(NEW_LIMIT),
        settings.settings,
        cacheDao.observeAll(),
        shelfStates,
    ) { recent, newest, appSettings, cached, shelves ->
        buildFeed(
            recent = recent,
            newest = newest,
            remoteEnabled = appSettings.ytMusicEnabled,
            cached = cached,
            shelves = shelves,
        )
    }

    override suspend fun refresh(force: Boolean) {
        val source = activeYoutubeSource()
        if (source == null) {
            // Kill switch off: no remote shelf may survive in cache.
            cacheDao.clear()
            refreshFailedState.value = false
            shelfStates.value = HomeShelfState()
            return
        }
        if (!force && isFresh()) {
            refreshFailedState.value = false
            return
        }

        remoteFailures.set(0)
        shelfStates.value = HomeShelfState(loading = REMOTE_TYPES)
        val artists = topArtistNames()
        if (artists.isEmpty()) {
            // Below the history thresholds: no artist-derived shelf may survive,
            // including a stale one from a previous run.
            cacheDao.deleteByType(HomeSectionType.BECAUSE_YOU_LISTENED.name)
            cacheDao.deleteByType(HomeSectionType.FROM_ARTIST.name)
            cacheDao.deleteByType(HomeSectionType.ALBUMS.name)
            shelfStates.value = HomeShelfState()
            refreshFailedState.value = false
            return
        }
        val historyIds = historySeeds(source.id)

        // One job per shelf family, each written to Room the moment it is ready.
        // The feed observes that table, so shelves paint progressively instead of
        // waiting for the slowest mix. Partial failure only loses its own shelf.
        coroutineScope {
            launch {
                isolated(HomeSectionType.ALBUMS) {
                    HomeFeedLogic.albumShelf(fetchAlbums(source, artists))
                }?.let { writeShelf(it) }
            }
            launch {
                isolated(HomeSectionType.BECAUSE_YOU_LISTENED) {
                    HomeFeedLogic.mixShelf(fetchMixes(source, historyIds))
                }?.let { writeShelf(it) }
            }
            launch {
                isolated(HomeSectionType.FROM_ARTIST) {
                    val shelves = fetchArtistShelves(artists)
                    cacheDao.deleteByType(HomeSectionType.FROM_ARTIST.name)
                    shelves
                }?.forEach { writeShelf(it) }
            }
        }

        refreshFailedState.value = remoteFailures.get() > 0
    }

    private suspend fun writeShelf(section: HomeSection) {
        cacheDao.upsertAll(listOf(HomeCacheCodec.row(section, System.currentTimeMillis())))
    }

    /** One failing shelf counts a failure but cannot cancel its siblings. */
    private suspend fun <T> isolated(type: HomeSectionType, block: suspend () -> T?): T? {
        val failuresBefore = remoteFailures.get()
        val result = runCatching { block() }
        val error = result.exceptionOrNull()
        if (error is kotlinx.coroutines.CancellationException) throw error
        if (error != null) remoteFailures.incrementAndGet()
        val shelf = result.getOrNull()
        val failed = error != null ||
            remoteFailures.get() > failuresBefore &&
            (shelf == null || shelf is List<*> && shelf.isEmpty())
        shelfStates.update { previous ->
            previous.copy(
                loading = previous.loading - type,
                failed = if (failed) previous.failed + type else previous.failed - type,
            )
        }
        return shelf
    }

    override suspend fun albumDetail(
        sourceId: String,
        albumId: String,
    ): SourceResult<SourceAlbumDetail> {
        if (!settings.current().ytMusicEnabled) {
            return SourceResult.Failed(SourceError.Unsupported("YouTube Music is off"))
        }
        val source = registry.source(sourceId)
            ?: return SourceResult.Failed(SourceError.Unavailable("Source is not available"))
        return withTimeoutOrNull(ALBUM_TIMEOUT_MS) { source.albumDetail(albumId) }
            ?: SourceResult.Failed(SourceError.Timeout("Album timed out"))
    }

    private fun buildFeed(
        recent: List<Track>,
        newest: List<Track>,
        remoteEnabled: Boolean,
        cached: List<HomeCacheEntity>,
        shelves: HomeShelfState,
    ): HomeFeed {
        val remoteSections = HomeFeedLogic.visibleSections(
            sections = cached.map(HomeCacheCodec::decode)
                .filter { it.type in REMOTE_TYPES }
                .filterNot { it.isEmpty },
            remoteEnabled = remoteEnabled,
        )
        val mix = remoteSections
            .firstOrNull { it.type == HomeSectionType.BECAUSE_YOU_LISTENED }
        val heroTracks = mix?.tracks?.take(HERO_LIMIT)
            ?: recent.take(HERO_LIMIT).map { HomeTrack(it) }
        val placeholders = if (remoteEnabled) {
            REMOTE_TYPES
                .filter { type -> remoteSections.none { it.type == type } }
                .mapNotNull { type ->
                    when {
                        type in shelves.loading -> placeholder(type, loading = true)
                        type in shelves.failed -> placeholder(type, loading = false)
                        else -> null
                    }
                }
        } else {
            emptyList()
        }

        val sections = buildList {
            add(
                HomeSection(
                    id = SECTION_HERO,
                    type = HomeSectionType.HERO,
                    tracks = heroTracks,
                ),
            )
            if (recent.isNotEmpty()) {
                add(
                    HomeSection(
                        id = SECTION_RECENTS,
                        type = HomeSectionType.RECENTS,
                        tracks = recent.map { HomeTrack(it) },
                    ),
                )
            }
            addAll(remoteSections.filter { it.type == HomeSectionType.ALBUMS })
            addAll(placeholders.filter { it.type == HomeSectionType.ALBUMS })
            addAll(remoteSections.filter { it.type == HomeSectionType.FROM_ARTIST })
            addAll(placeholders.filter { it.type == HomeSectionType.FROM_ARTIST })
            addAll(remoteSections.filter { it.type == HomeSectionType.BECAUSE_YOU_LISTENED })
            addAll(placeholders.filter { it.type == HomeSectionType.BECAUSE_YOU_LISTENED })
            add(HomeSection(id = SECTION_MOODS, type = HomeSectionType.MOODS))
            if (newest.isNotEmpty()) {
                add(
                    HomeSection(
                        id = SECTION_NEW,
                        type = HomeSectionType.NEW_IN_LIBRARY,
                        tracks = newest.map { HomeTrack(it) },
                    ),
                )
            }
        }
        return HomeFeed(
            sections = sections,
            updatedAtMs = recent.firstOrNull()?.lastPlayedAtMs ?: 0L,
        )
    }

    private fun placeholder(type: HomeSectionType, loading: Boolean) = HomeSection(
        id = when (type) {
            HomeSectionType.ALBUMS -> SECTION_ALBUMS
            HomeSectionType.FROM_ARTIST -> SECTION_ARTIST_PENDING
            else -> SECTION_MIX
        },
        type = type,
        isRemote = true,
        loading = loading,
        error = !loading,
    )

    private suspend fun fetchAlbums(
        source: MusicSource,
        artists: List<String>,
    ): List<HomeAlbum> = coroutineScope {
        val results = artists.take(MAX_ARTISTS).map { artist ->
            async { remoteValue { source.searchAlbums(artist, ALBUM_LIMIT) } }
        }.awaitAll()
        results.filterNotNull()
            .flatten()
            .distinctBy { it.id }
            .take(ALBUM_LIMIT)
            .map { album -> album.toHome(source.id) }
    }

    private suspend fun fetchMixes(
        source: MusicSource,
        historyIds: List<String>,
    ): List<Track> {
        if (historyIds.isEmpty()) return emptyList()
        val mixes = coroutineScope {
            historyIds.take(MAX_MIX_SEEDS).map { id ->
                async { remoteValue { source.mix(id, MIX_LIMIT) } }
            }.awaitAll()
        }
        val history = historyIds.toSet()
        return HomeFeedLogic.dedupeMix(
            candidates = mixes.filterNotNull().flatten(),
            historyIds = history,
            limit = MIX_LIMIT,
        )
    }

    private suspend fun fetchArtistShelves(
        artists: List<String>,
    ): List<HomeSection> = coroutineScope {
        artists.take(MAX_ARTISTS).map { artist ->
            async {
                val groups = remoteValue {
                    SourceResult.Success(music.searchAll(artist, ARTIST_LIMIT))
                } ?: return@async null
                val tracks = groups
                    .filter { it.sourceType == SourceType.YOUTUBE_MUSIC }
                    .flatMap { it.tracks }
                    .distinctBy { it.id }
                    .take(ARTIST_LIMIT)
                if (tracks.isEmpty()) {
                    null
                } else {
                    HomeSection(
                        id = "$SECTION_ARTIST_PREFIX${artist.lowercase()}",
                        type = HomeSectionType.FROM_ARTIST,
                        tracks = tracks.map { HomeTrack(it, groupLabel = artist) },
                        artistName = artist,
                        isRemote = true,
                    )
                }
            }
        }.awaitAll().filterNotNull()
    }

    private suspend fun activeYoutubeSource(): MusicSource? {
        if (!settings.current().ytMusicEnabled) return null
        return registry.activeSources().firstOrNull { it.type == SourceType.YOUTUBE_MUSIC }
    }

    private suspend fun topArtistNames(): List<String> =
        HomeFeedLogic.qualifiedArtists(
            songs = library.librarySongs(
                LibraryView(
                    sortField = LibrarySortField.MOST_PLAYED,
                    direction = SortDirection.DESCENDING,
                ),
            ).first(),
            limit = MAX_ARTISTS,
        )

    private suspend fun historySeeds(sourceId: String): List<String> =
        historyDao.recentPlays(HISTORY_SCAN)
            .filter { it.sourceId == sourceId }
            .map { it.sourceTrackId }
            .distinct()
            .take(MAX_MIX_SEEDS)

    private suspend fun isFresh(): Boolean {
        val newest = cacheDao.newestAtMs() ?: return false
        return HomeFeedLogic.isFresh(
            nowMs = System.currentTimeMillis(),
            fetchedAtMs = newest,
            ttlMs = CACHE_TTL_MS,
        )
    }

    /** Runs one remote call inside the shared permit limit and a hard timeout. */
    private suspend fun <T> remoteValue(block: suspend () -> SourceResult<T>): T? {
        val value = withTimeoutOrNull(REMOTE_TIMEOUT_MS) {
            remoteSemaphore.withPermit {
                (block() as? SourceResult.Success)?.value
            }
        }
        if (value == null) remoteFailures.incrementAndGet()
        return value
    }

    private fun SourceAlbum.toHome(sourceId: String) = HomeAlbum(
        id = id,
        sourceId = sourceId,
        title = title,
        artist = artist,
        artworkUri = artworkUri,
        releaseType = releaseType,
        trackCount = trackCount,
    )

    private companion object {
        const val CACHE_TTL_MS = 6 * 60 * 60 * 1_000L
        const val REMOTE_TIMEOUT_MS = 3_000L
        const val ALBUM_TIMEOUT_MS = 8_000L
        const val MAX_PARALLEL_REMOTE = 4
        const val MAX_ARTISTS = 2
        const val MAX_MIX_SEEDS = 3
        const val HISTORY_SCAN = 60
        const val HERO_LIMIT = 5
        const val RECENTS_LIMIT = 24
        const val NEW_LIMIT = 12
        const val MIX_LIMIT = 20
        const val ALBUM_LIMIT = 10
        const val ARTIST_LIMIT = 6

        const val SECTION_HERO = "hero"
        const val SECTION_RECENTS = "recents"
        const val SECTION_ALBUMS = "albums"
        const val SECTION_MIX = "mix"
        const val SECTION_MOODS = "moods"
        const val SECTION_NEW = "new"
        const val SECTION_ARTIST_PREFIX = "artist:"
        const val SECTION_ARTIST_PENDING = "artist:pending"

        val REMOTE_TYPES = setOf(
            HomeSectionType.ALBUMS,
            HomeSectionType.FROM_ARTIST,
            HomeSectionType.BECAUSE_YOU_LISTENED,
        )
    }
}
