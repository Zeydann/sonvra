package app.sonvra.core.data.home

import app.sonvra.core.data.library.TrackPlayDao
import app.sonvra.core.data.settings.SettingsRepository
import app.sonvra.core.data.source.SourceRegistry
import app.sonvra.core.domain.HomeAlbum
import app.sonvra.core.domain.HomeDiscoveryProvider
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
import app.sonvra.core.domain.YouTubeWebSessionController
import app.sonvra.core.domain.YouTubeWebSessionState
import java.util.Optional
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
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Local-first Home feed.
 *
 * Local shelves come straight from Room, so Home paints offline and instantly.
 * Remote shelves include isolated InnerTube discovery shelves (public when
 * signed out, plus authenticated shelves above them when signed in) and
 * history-derived shelves once play thresholds are met. Authenticated rows are
 * stored under `authenticated = true`, never read while signed out, and cleared
 * on sign-out. Everything remote disappears when the source kill switch is off.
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
    private val discovery: Optional<HomeDiscoveryProvider> = Optional.empty(),
    private val webSession: Optional<YouTubeWebSessionController> = Optional.empty(),
) : HomeFeedRepository {

    private val remoteSemaphore = Semaphore(MAX_PARALLEL_REMOTE)
    private val remoteFailures = AtomicInteger(0)
    private val refreshFailedState = MutableStateFlow(false)
    private val shelfStates = MutableStateFlow(HomeShelfState())

    override val refreshFailed: Flow<Boolean> = refreshFailedState
    override val shelfState: Flow<HomeShelfState> = shelfStates

    override fun feed(): Flow<HomeFeed> {
        val sessionFlow: Flow<YouTubeWebSessionState> =
            webSession.orElse(null)?.state ?: flowOf(YouTubeWebSessionState.SignedOut)
        return combine(
            combine(
                playHistory.recent(RECENTS_LIMIT),
                library.recentTracks(NEW_LIMIT),
                settings.settings,
            ) { recent, newest, appSettings -> Triple(recent, newest, appSettings) },
            combine(
                cacheDao.observeByAuthenticated(false),
                cacheDao.observeByAuthenticated(true),
                sessionFlow,
                shelfStates,
            ) { publicCached, authCached, session, shelves ->
                CacheSnapshot(publicCached, authCached, session, shelves)
            },
        ) { (recent, newest, appSettings), snapshot ->
            val showAuthenticated = snapshot.session is YouTubeWebSessionState.SignedIn
            buildFeed(
                recent = recent,
                newest = newest,
                remoteEnabled = appSettings.ytMusicEnabled,
                publicCached = snapshot.publicCached,
                authenticatedCached = if (showAuthenticated) snapshot.authCached else emptyList(),
                signedIn = showAuthenticated,
                shelves = snapshot.shelves,
            )
        }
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

        val sessionController = webSession.orElse(null)
        val sessionState = sessionController?.validate(force = false)
            ?: YouTubeWebSessionState.SignedOut
        val isSignedIn = sessionState is YouTubeWebSessionState.SignedIn
        if (!isSignedIn) {
            // Never keep authenticated shelves around when signed out or expired.
            cacheDao.deleteByAuthenticated(true)
        }

        val publicFresh = !force && isFresh(authenticated = false, ttlMs = CACHE_TTL_MS)
        val authFresh = !isSignedIn || (!force && isFresh(authenticated = true, ttlMs = AUTH_CACHE_TTL_MS))
        if (publicFresh && authFresh) {
            refreshFailedState.value = false
            return
        }

        val provider = discovery.orElse(null)
        val artists = topArtistNames()
        val heardHistory = historyDao.recentPlays(HISTORY_SCAN)
        val heardIds = heardHistory.map { it.sourceTrackId }.toSet()
        val heardSignatures = heardHistory
            .map { HomeFeedLogic.trackSignature(it.title, it.artist) }
            .toSet()
        val historySeedPool = heardHistory
            .filter { it.sourceId == source.id }
            .map { it.sourceTrackId }
            .distinct()
            .take(HISTORY_SEED_POOL)

        if (artists.isEmpty()) {
            // Below the history thresholds: no artist-derived shelf may survive,
            // including a stale one from a previous run.
            cacheDao.deleteByTypeAndAuthenticated(HomeSectionType.FROM_ARTIST.name, false)
            cacheDao.deleteByTypeAndAuthenticated(HomeSectionType.ALBUMS.name, false)
        }

        val loadingTypes = buildSet {
            if (!publicFresh && provider != null) add(HomeSectionType.PUBLIC_DISCOVERY)
            if (isSignedIn && !authFresh && provider != null) add(HomeSectionType.AUTHENTICATED_HOME)
            if (!publicFresh) add(HomeSectionType.BECAUSE_YOU_LISTENED)
            if (!publicFresh && artists.isNotEmpty()) {
                add(HomeSectionType.ALBUMS)
                add(HomeSectionType.FROM_ARTIST)
            }
        }
        if (loadingTypes.isEmpty()) {
            refreshFailedState.value = false
            shelfStates.value = HomeShelfState()
            return
        }

        remoteFailures.set(0)
        shelfStates.value = HomeShelfState(loading = loadingTypes)

        // One job per shelf family, each written to Room the moment it is ready.
        // The feed observes that table, so shelves paint progressively instead of
        // waiting for the slowest mix. Partial failure only loses its own shelf.
        coroutineScope {
            if (HomeSectionType.AUTHENTICATED_HOME in loadingTypes && provider != null) {
                launch {
                    isolated(HomeSectionType.AUTHENTICATED_HOME) {
                        val result = withTimeoutOrNull(DISCOVERY_TIMEOUT_MS) {
                            provider.authenticatedHome(source.id)
                        }
                        when (result) {
                            is SourceResult.Success -> {
                                val valid = result.value.filter { !it.isEmpty && !it.title.isNullOrBlank() }
                                cacheDao.deleteByAuthenticated(true)
                                val now = System.currentTimeMillis()
                                cacheDao.upsertAll(
                                    valid.mapIndexed { index, section ->
                                        HomeCacheCodec.row(
                                            section = section.copy(isAuthenticated = true),
                                            fetchedAtMs = now,
                                            position = index,
                                        )
                                    },
                                )
                                valid
                            }
                            is SourceResult.Failed -> {
                                if (result.error is SourceError.Unauthorized) {
                                    sessionController?.markExpired()
                                    cacheDao.deleteByAuthenticated(true)
                                    // Session expiry is handled via NeedsReauth rather than retry loop.
                                    emptyList()
                                } else {
                                    remoteFailures.incrementAndGet()
                                    null
                                }
                            }
                            else -> {
                                remoteFailures.incrementAndGet()
                                null
                            }
                        }
                    }
                }
            }
            val publicDiscoveryJob = if (HomeSectionType.PUBLIC_DISCOVERY in loadingTypes && provider != null) {
                async {
                    isolated(HomeSectionType.PUBLIC_DISCOVERY) {
                        val result = withTimeoutOrNull(DISCOVERY_TIMEOUT_MS) {
                            provider.publicHome(source.id)
                        }
                        when (result) {
                            is SourceResult.Success -> {
                                val valid = result.value.filter { !it.isEmpty && !it.title.isNullOrBlank() }
                                cacheDao.deleteByTypeAndAuthenticated(
                                    HomeSectionType.PUBLIC_DISCOVERY.name,
                                    false,
                                )
                                val now = System.currentTimeMillis()
                                cacheDao.upsertAll(
                                    valid.mapIndexed { index, section ->
                                        HomeCacheCodec.row(
                                            section = section.copy(isAuthenticated = false),
                                            fetchedAtMs = now,
                                            position = PUBLIC_DISCOVERY_POSITION_BASE + index,
                                        )
                                    },
                                )
                                valid
                            }
                            else -> {
                                remoteFailures.incrementAndGet()
                                null
                            }
                        }
                    }
                }
            } else {
                null
            }
            if (HomeSectionType.ALBUMS in loadingTypes) {
                launch {
                    isolated(HomeSectionType.ALBUMS) {
                        HomeFeedLogic.albumShelf(fetchAlbums(source, artists))
                    }?.let { writeShelf(it) }
                }
            }
            if (HomeSectionType.BECAUSE_YOU_LISTENED in loadingTypes) {
                launch {
                    isolated(HomeSectionType.BECAUSE_YOU_LISTENED) {
                        val seeds = if (historySeedPool.isNotEmpty()) {
                            historySeedPool.shuffled().take(MAX_MIX_SEEDS)
                        } else {
                            val discoveryShelves = publicDiscoveryJob?.await().orEmpty()
                            discoveryShelves
                                .flatMap { it.tracks }
                                .map { it.track.id }
                                .distinct()
                                .shuffled()
                                .take(MAX_COLD_MIX_SEEDS)
                        }
                        HomeFeedLogic.mixShelf(
                            fetchMixes(
                                source = source,
                                seedIds = seeds,
                                heardIds = heardIds,
                                heardSignatures = heardSignatures,
                            ),
                        )
                    }?.let { writeShelf(it) }
                }
            }
            if (HomeSectionType.FROM_ARTIST in loadingTypes) {
                launch {
                    isolated(HomeSectionType.FROM_ARTIST) {
                        val shelves = fetchArtistShelves(artists)
                        cacheDao.deleteByTypeAndAuthenticated(HomeSectionType.FROM_ARTIST.name, false)
                        shelves
                    }?.forEachIndexed { index, section ->
                        writeShelf(section, position = ARTIST_POSITION_BASE + index)
                    }
                }
            }
        }

        refreshFailedState.value = remoteFailures.get() > 0
    }

    private suspend fun writeShelf(section: HomeSection, position: Int = section.type.ordinal * 100) {
        cacheDao.upsertAll(listOf(HomeCacheCodec.row(section, System.currentTimeMillis(), position)))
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
        val innerTubeFirst = albumId.startsWith("MPREb_") ||
            albumId.startsWith("VL") ||
            albumId.startsWith("RDCLAK")
        val provider = discovery.orElse(null)
        if (innerTubeFirst && provider != null) {
            val detail = withTimeoutOrNull(ALBUM_TIMEOUT_MS) {
                provider.collectionDetail(sourceId, albumId)
            }
            if (detail is SourceResult.Success) return detail
        }
        val source = registry.source(sourceId)
            ?: return SourceResult.Failed(SourceError.Unavailable("Source is not available"))
        val fallback = withTimeoutOrNull(ALBUM_TIMEOUT_MS) { source.albumDetail(albumId) }
        if (fallback is SourceResult.Success) return fallback
        if (!innerTubeFirst && provider != null) {
            val detail = withTimeoutOrNull(ALBUM_TIMEOUT_MS) {
                provider.collectionDetail(sourceId, albumId)
            }
            if (detail is SourceResult.Success) return detail
        }
        return fallback ?: SourceResult.Failed(SourceError.Timeout("Album timed out"))
    }

    private fun buildFeed(
        recent: List<Track>,
        newest: List<Track>,
        remoteEnabled: Boolean,
        publicCached: List<HomeCacheEntity>,
        authenticatedCached: List<HomeCacheEntity>,
        signedIn: Boolean,
        shelves: HomeShelfState,
    ): HomeFeed {
        val publicSections = HomeFeedLogic.visibleSections(
            sections = publicCached.map(HomeCacheCodec::decode)
                .filter { !it.isAuthenticated && it.type in PUBLIC_REMOTE_TYPES }
                .filterNot { it.isEmpty },
            remoteEnabled = remoteEnabled,
        )
        val authSections = if (signedIn) {
            HomeFeedLogic.visibleSections(
                sections = authenticatedCached.map(HomeCacheCodec::decode)
                    .filter { it.isAuthenticated && it.type == HomeSectionType.AUTHENTICATED_HOME }
                    .filterNot { it.isEmpty },
                remoteEnabled = remoteEnabled,
            )
        } else {
            emptyList()
        }

        val authHero = authSections.firstOrNull { it.tracks.isNotEmpty() }?.tracks
        val discoveryTracks = publicSections
            .filter { it.type == HomeSectionType.PUBLIC_DISCOVERY }
            .flatMap { it.tracks }
        val mix = publicSections
            .firstOrNull { it.type == HomeSectionType.BECAUSE_YOU_LISTENED }
        val quickPickTracks = if (remoteEnabled) {
            val primaryPool = (authHero.orEmpty() + mix?.tracks.orEmpty()).map { it.track }
            val secondaryPool = discoveryTracks.map { it.track }
            HomeFeedLogic.buildQuickPicks(
                primary = primaryPool,
                secondary = secondaryPool,
                limit = QUICK_PICKS_LIMIT,
            ).map { HomeTrack(it) }
        } else {
            emptyList()
        }
        val heroTracks = (authHero ?: mix?.tracks ?: discoveryTracks.takeIf { it.isNotEmpty() })
            ?.take(HERO_LIMIT)
            ?: recent.take(HERO_LIMIT).map { HomeTrack(it) }

        val activeRemoteTypes = buildSet {
            addAll(PUBLIC_REMOTE_TYPES)
            if (signedIn) add(HomeSectionType.AUTHENTICATED_HOME)
        }
        val allRemote = authSections + publicSections
        val placeholders = if (remoteEnabled) {
            activeRemoteTypes
                .filter { type -> allRemote.none { it.type == type } }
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
            if (quickPickTracks.size >= MIN_QUICK_PICKS) {
                add(
                    HomeSection(
                        id = SECTION_QUICK_PICKS,
                        type = HomeSectionType.QUICK_PICKS,
                        tracks = quickPickTracks,
                        isRemote = true,
                        isAuthenticated = signedIn,
                    ),
                )
            }
            if (recent.isNotEmpty()) {
                add(
                    HomeSection(
                        id = SECTION_RECENTS,
                        type = HomeSectionType.RECENTS,
                        tracks = recent.map { HomeTrack(it) },
                    ),
                )
            }
            // Put algorithmic unheard Song Mixes high on Home so discovery feels fresh.
            addAll(publicSections.filter { it.type == HomeSectionType.BECAUSE_YOU_LISTENED })
            addAll(placeholders.filter { it.type == HomeSectionType.BECAUSE_YOU_LISTENED })

            // Authenticated shelves sit above public discovery shelves.
            addAll(authSections)
            addAll(placeholders.filter { it.type == HomeSectionType.AUTHENTICATED_HOME })

            addAll(publicSections.filter { it.type == HomeSectionType.PUBLIC_DISCOVERY })
            addAll(placeholders.filter { it.type == HomeSectionType.PUBLIC_DISCOVERY })

            addAll(publicSections.filter { it.type == HomeSectionType.ALBUMS })
            addAll(placeholders.filter { it.type == HomeSectionType.ALBUMS })
            addAll(publicSections.filter { it.type == HomeSectionType.FROM_ARTIST })
            addAll(placeholders.filter { it.type == HomeSectionType.FROM_ARTIST })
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
            HomeSectionType.AUTHENTICATED_HOME -> SECTION_AUTH_PENDING
            HomeSectionType.PUBLIC_DISCOVERY -> SECTION_DISCOVERY_PENDING
            HomeSectionType.ALBUMS -> SECTION_ALBUMS
            HomeSectionType.FROM_ARTIST -> SECTION_ARTIST_PENDING
            else -> SECTION_MIX
        },
        type = type,
        isRemote = true,
        isAuthenticated = type == HomeSectionType.AUTHENTICATED_HOME,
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
        seedIds: List<String>,
        heardIds: Set<String>,
        heardSignatures: Set<String>,
    ): List<Track> {
        if (seedIds.isEmpty()) return emptyList()
        val mixes = coroutineScope {
            seedIds.map { id ->
                async { remoteValue { source.mix(id, MIX_LIMIT) } }
            }.awaitAll()
        }
        return HomeFeedLogic.buildDiscoveryMix(
            seedMixes = mixes.filterNotNull(),
            historyIds = heardIds + seedIds,
            heardSignatures = heardSignatures,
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

    private suspend fun isFresh(authenticated: Boolean, ttlMs: Long): Boolean {
        val newest = cacheDao.newestAtMs(authenticated) ?: return false
        return HomeFeedLogic.isFresh(
            nowMs = System.currentTimeMillis(),
            fetchedAtMs = newest,
            ttlMs = ttlMs,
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

    private data class CacheSnapshot(
        val publicCached: List<HomeCacheEntity>,
        val authCached: List<HomeCacheEntity>,
        val session: YouTubeWebSessionState,
        val shelves: HomeShelfState,
    )

    private companion object {
        const val CACHE_TTL_MS = 6 * 60 * 60 * 1_000L
        const val AUTH_CACHE_TTL_MS = 30 * 60 * 1_000L
        const val REMOTE_TIMEOUT_MS = 3_000L
        const val DISCOVERY_TIMEOUT_MS = 15_000L
        const val ALBUM_TIMEOUT_MS = 10_000L
        const val MAX_PARALLEL_REMOTE = 4
        const val MAX_ARTISTS = 2
        const val MAX_MIX_SEEDS = 4
        const val MAX_COLD_MIX_SEEDS = 3
        const val HISTORY_SEED_POOL = 30
        const val HISTORY_SCAN = 200
        const val HERO_LIMIT = 6
        const val QUICK_PICKS_LIMIT = 20
        const val MIN_QUICK_PICKS = 4
        const val RECENTS_LIMIT = 24
        const val NEW_LIMIT = 12
        const val MIX_LIMIT = 24
        const val ALBUM_LIMIT = 10
        const val ARTIST_LIMIT = 6

        const val PUBLIC_DISCOVERY_POSITION_BASE = 200
        const val ARTIST_POSITION_BASE = 500

        const val SECTION_HERO = "hero"
        const val SECTION_QUICK_PICKS = "quick_picks"
        const val SECTION_RECENTS = "recents"
        const val SECTION_AUTH_PENDING = "auth:pending"
        const val SECTION_DISCOVERY_PENDING = "discovery:pending"
        const val SECTION_ALBUMS = "albums"
        const val SECTION_MIX = "mix"
        const val SECTION_MOODS = "moods"
        const val SECTION_NEW = "new"
        const val SECTION_ARTIST_PREFIX = "artist:"
        const val SECTION_ARTIST_PENDING = "artist:pending"

        val PUBLIC_REMOTE_TYPES = setOf(
            HomeSectionType.PUBLIC_DISCOVERY,
            HomeSectionType.ALBUMS,
            HomeSectionType.FROM_ARTIST,
            HomeSectionType.BECAUSE_YOU_LISTENED,
        )
    }
}
