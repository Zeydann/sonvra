package app.sonvra.core.data.home

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.sonvra.core.data.library.SonvraDatabase
import app.sonvra.core.data.network.CleartextPolicy
import app.sonvra.core.data.network.SourceHttp
import app.sonvra.core.data.settings.SettingsRepository
import app.sonvra.core.data.source.SecretStore
import app.sonvra.core.data.source.SourceFactory
import app.sonvra.core.data.source.SourceRegistry
import app.sonvra.core.domain.Album
import app.sonvra.core.domain.Artist
import app.sonvra.core.domain.BrowseNode
import app.sonvra.core.domain.BrowsePage
import app.sonvra.core.domain.HomeDiscoveryProvider
import app.sonvra.core.domain.HomeSection
import app.sonvra.core.domain.HomeSectionType
import app.sonvra.core.domain.HomeTrack
import app.sonvra.core.domain.LibraryRepository
import app.sonvra.core.domain.LibraryScanResult
import app.sonvra.core.domain.LibraryView
import app.sonvra.core.domain.MusicRepository
import app.sonvra.core.domain.MusicSource
import app.sonvra.core.domain.PlayHistoryRepository
import app.sonvra.core.domain.QualityLevel
import app.sonvra.core.domain.SearchPage
import app.sonvra.core.domain.SourceCapabilities
import app.sonvra.core.domain.SourceConfig
import app.sonvra.core.domain.SourceError
import app.sonvra.core.domain.SourceHealth
import app.sonvra.core.domain.SourceResult
import app.sonvra.core.domain.SourceSearchGroup
import app.sonvra.core.domain.SourceType
import app.sonvra.core.domain.StreamHandle
import app.sonvra.core.domain.Track
import app.sonvra.core.domain.YouTubeWebSessionController
import app.sonvra.core.domain.YouTubeWebSessionState
import java.io.File
import java.util.Optional
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DefaultHomeFeedRepositoryTest {

    @Test
    fun signedInShowsAuthenticatedShelvesAbovePublicAndHidesPoorShelves() = runTest {
        val env = testEnv(
            initialSession = YouTubeWebSessionState.SignedIn("Synthetic User"),
            publicShelves = listOf(
                HomeSection(
                    id = "discovery:0",
                    type = HomeSectionType.PUBLIC_DISCOVERY,
                    title = "Trending songs",
                    tracks = listOf(HomeTrack(Track(id = "pub-1", title = "Public Hit", artist = "Artist P", sourceId = "ytmusic"))),
                    isRemote = true,
                    isAuthenticated = false,
                ),
            ),
            authShelves = listOf(
                HomeSection(
                    id = "auth:0",
                    type = HomeSectionType.AUTHENTICATED_HOME,
                    title = "Quick picks",
                    tracks = listOf(HomeTrack(Track(id = "auth-1", title = "Personal Pick", artist = "Artist A", sourceId = "ytmusic"))),
                    isRemote = true,
                    isAuthenticated = true,
                ),
                // Empty shelf and blank-title shelf must be hidden.
                HomeSection(
                    id = "auth:empty",
                    type = HomeSectionType.AUTHENTICATED_HOME,
                    title = "Empty shelf",
                    isRemote = true,
                    isAuthenticated = true,
                ),
                HomeSection(
                    id = "auth:untitled",
                    type = HomeSectionType.AUTHENTICATED_HOME,
                    title = "   ",
                    tracks = listOf(HomeTrack(Track(id = "auth-2", title = "Untitled", artist = "Artist B", sourceId = "ytmusic"))),
                    isRemote = true,
                    isAuthenticated = true,
                ),
            ),
        )
        try {
            env.repository.refresh(force = true)
            val feed = env.repository.feed().first()
            val types = feed.sections.map { it.type }
            val authIdx = types.indexOf(HomeSectionType.AUTHENTICATED_HOME)
            val publicIdx = types.indexOf(HomeSectionType.PUBLIC_DISCOVERY)

            assertTrue("Authenticated shelf must be present", authIdx >= 0)
            assertTrue("Public discovery shelf must be present", publicIdx >= 0)
            assertTrue("Authenticated shelves must sit above public shelves", authIdx < publicIdx)

            val authSections = feed.sections.filter { it.type == HomeSectionType.AUTHENTICATED_HOME }
            assertEquals(1, authSections.size)
            assertEquals("Quick picks", authSections.single().title)
        } finally {
            env.close()
        }
    }

    @Test
    fun signedOutNeverLeaksAuthenticatedCacheAndSignOutWipesAuthRows() = runTest {
        val env = testEnv(
            initialSession = YouTubeWebSessionState.SignedIn("Synthetic User"),
            publicShelves = listOf(
                HomeSection(
                    id = "discovery:0",
                    type = HomeSectionType.PUBLIC_DISCOVERY,
                    title = "Charts",
                    tracks = listOf(HomeTrack(Track(id = "pub-1", title = "Chart Track", artist = "Artist C", sourceId = "ytmusic"))),
                    isRemote = true,
                    isAuthenticated = false,
                ),
            ),
            authShelves = listOf(
                HomeSection(
                    id = "auth:0",
                    type = HomeSectionType.AUTHENTICATED_HOME,
                    title = "Listen again",
                    tracks = listOf(HomeTrack(Track(id = "auth-1", title = "Private History", artist = "Artist H", sourceId = "ytmusic"))),
                    isRemote = true,
                    isAuthenticated = true,
                ),
            ),
        )
        try {
            env.repository.refresh(force = true)
            assertTrue(
                env.repository.feed().first().sections.any { it.type == HomeSectionType.AUTHENTICATED_HOME },
            )

            // Sign out: authenticated cache is wiped, feed hides auth shelves immediately,
            // public discovery remains intact.
            env.session.signOut()
            val afterSignOut = env.repository.feed().first()
            assertFalse(afterSignOut.sections.any { it.type == HomeSectionType.AUTHENTICATED_HOME })
            assertTrue(afterSignOut.sections.any { it.type == HomeSectionType.PUBLIC_DISCOVERY })
            assertTrue(env.db.homeCacheDao().allByAuthenticated(true).isEmpty())
            assertEquals(1, env.db.homeCacheDao().allByAuthenticated(false).size)
        } finally {
            env.close()
        }
    }

    @Test
    fun unauthorizedAuthHomeMarksSessionExpiredAndClearsAuthCache() = runTest {
        val env = testEnv(
            initialSession = YouTubeWebSessionState.SignedIn("Synthetic User"),
            publicShelves = emptyList(),
            authResult = SourceResult.Failed(SourceError.Unauthorized("Expired")),
        )
        try {
            env.repository.refresh(force = true)
            assertEquals(YouTubeWebSessionState.NeedsReauth, env.session.state.value)
            assertTrue(env.db.homeCacheDao().allByAuthenticated(true).isEmpty())
            assertFalse(env.repository.refreshFailed.first())
        } finally {
            env.close()
        }
    }

    private suspend fun testEnv(
        initialSession: YouTubeWebSessionState,
        publicShelves: List<HomeSection> = emptyList(),
        authShelves: List<HomeSection> = emptyList(),
        authResult: SourceResult<List<HomeSection>>? = null,
    ): TestEnv {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, SonvraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val prefsFile = File.createTempFile("home-feed-test-", ".preferences_pb")
        prefsFile.delete()
        val dataStore = PreferenceDataStoreFactory.create { prefsFile }
        val settings = SettingsRepository(dataStore)
        val registry = SourceRegistry(
            dao = db.sourceDao(),
            trackDao = db.sourceTrackDao(),
            secrets = FakeSecretStore(),
            http = SourceHttp(CleartextPolicy()),
            factories = setOf(FakeYoutubeFactory()),
            settings = settings,
        )
        registry.seedYoutubeMusicIfMissing()

        val session = FakeSessionController(initialSession, db.homeCacheDao())
        val discovery = object : HomeDiscoveryProvider {
            override suspend fun publicHome(sourceId: String): SourceResult<List<HomeSection>> =
                SourceResult.Success(publicShelves)

            override suspend fun authenticatedHome(sourceId: String): SourceResult<List<HomeSection>> =
                authResult ?: SourceResult.Success(authShelves)
        }
        val repo = DefaultHomeFeedRepository(
            library = FakeLibraryRepository(),
            music = FakeMusicRepository(),
            registry = registry,
            settings = settings,
            cacheDao = db.homeCacheDao(),
            historyDao = db.trackPlayDao(),
            playHistory = FakePlayHistoryRepository(),
            discovery = Optional.of(discovery),
            webSession = Optional.of(session),
        )
        return TestEnv(db, prefsFile, session, repo)
    }

    private data class TestEnv(
        val db: SonvraDatabase,
        val prefsFile: File,
        val session: FakeSessionController,
        val repository: DefaultHomeFeedRepository,
    ) {
        fun close() {
            db.close()
            prefsFile.delete()
        }
    }

    private class FakeSessionController(
        initial: YouTubeWebSessionState,
        private val cacheDao: HomeCacheDao,
    ) : YouTubeWebSessionController {
        private val _state = MutableStateFlow(initial)
        override val state: StateFlow<YouTubeWebSessionState> = _state

        override suspend fun validate(force: Boolean): YouTubeWebSessionState = _state.value

        override suspend fun onSignedIn(): YouTubeWebSessionState = _state.value

        override suspend fun signOut() {
            cacheDao.deleteByAuthenticated(true)
            _state.value = YouTubeWebSessionState.SignedOut
        }

        override suspend fun markExpired() {
            cacheDao.deleteByAuthenticated(true)
            _state.value = YouTubeWebSessionState.NeedsReauth
        }
    }

    private class FakeSecretStore : SecretStore {
        private val data = mutableMapOf<String, String>()
        override fun put(sourceId: String, secret: String) { data[sourceId] = secret }
        override fun get(sourceId: String): String? = data[sourceId]
        override fun remove(sourceId: String) { data.remove(sourceId) }
    }

    private class FakeYoutubeFactory : SourceFactory {
        override val type: SourceType = SourceType.YOUTUBE_MUSIC
        override fun create(
            config: SourceConfig,
            secret: String,
            client: okhttp3.OkHttpClient,
        ): MusicSource = object : MusicSource {
            override val id: String = config.id
            override val type: SourceType = SourceType.YOUTUBE_MUSIC
            override val displayName: String = config.displayName
            override val capabilities: SourceCapabilities = SourceCapabilities()
            override suspend fun health(): SourceHealth = SourceHealth.Ok()
            override suspend fun search(query: String, limit: Int, cursor: String?): SourceResult<SearchPage> =
                SourceResult.Success(SearchPage(emptyList()))
            override suspend fun browse(node: BrowseNode): SourceResult<BrowsePage> =
                SourceResult.Success(BrowsePage())
            override suspend fun stream(track: Track, level: QualityLevel): SourceResult<StreamHandle> =
                SourceResult.Missing("none")
            override suspend fun coverArt(coverArtId: String, sizePx: Int?): SourceResult<ByteArray> =
                SourceResult.Missing("none")
            override suspend fun star(trackId: String, starred: Boolean): SourceResult<Unit> =
                SourceResult.Success(Unit)
        }
    }

    private class FakeLibraryRepository : LibraryRepository {
        override fun tracks(): Flow<List<Track>> = flowOf(emptyList())
        override fun librarySongs(view: LibraryView): Flow<List<Track>> = flowOf(emptyList())
        override fun libraryAlbums(view: LibraryView): Flow<List<Album>> = flowOf(emptyList())
        override fun libraryArtists(view: LibraryView): Flow<List<Artist>> = flowOf(emptyList())
        override fun favoriteTracks(): Flow<List<Track>> = flowOf(emptyList())
        override fun downloadedTracks(): Flow<List<Track>> = flowOf(emptyList())
        override fun recentTracks(limit: Int): Flow<List<Track>> = flowOf(emptyList())
        override fun recentlyPlayedTracks(limit: Int): Flow<List<Track>> = flowOf(emptyList())
        override fun albums(): Flow<List<Album>> = flowOf(emptyList())
        override fun artists(): Flow<List<Artist>> = flowOf(emptyList())
        override fun albumTracks(albumId: String): Flow<List<Track>> = flowOf(emptyList())
        override fun artistTracks(artist: String): Flow<List<Track>> = flowOf(emptyList())
        override fun searchTracks(query: String): Flow<List<Track>> = flowOf(emptyList())
        override fun searchAlbums(query: String): Flow<List<Album>> = flowOf(emptyList())
        override fun searchArtists(query: String): Flow<List<Artist>> = flowOf(emptyList())
        override suspend fun track(id: String): Track? = null
        override suspend fun searchNow(query: String, limit: Int): List<Track> = emptyList()
        override suspend fun setFavorite(trackId: String, favorite: Boolean) = Unit
        override suspend fun setFavorite(track: Track, favorite: Boolean) = Unit
        override suspend fun scan(): LibraryScanResult = LibraryScanResult(permissionGranted = true)
        override suspend fun ensureFresh() = Unit
    }

    private class FakePlayHistoryRepository : PlayHistoryRepository {
        override fun recent(limit: Int): Flow<List<Track>> = flowOf(emptyList())
        override suspend fun recordPlay(track: Track) = Unit
    }

    private class FakeMusicRepository : MusicRepository {
        override suspend fun searchAll(query: String, limit: Int): List<SourceSearchGroup> = emptyList()
        override suspend fun resolve(
            track: Track,
            level: QualityLevel?,
            forceRefresh: Boolean,
        ): SourceResult<StreamHandle> = SourceResult.Missing("none")
        override suspend fun browse(sourceId: String, node: BrowseNode): SourceResult<BrowsePage> =
            SourceResult.Success(BrowsePage())
        override suspend fun coverArt(sourceId: String, artworkId: String, sizePx: Int?): SourceResult<ByteArray> =
            SourceResult.Missing("none")
        override suspend fun star(track: Track, starred: Boolean): SourceResult<Unit> =
            SourceResult.Success(Unit)
        override suspend fun sourceNames(): Map<String, String> = emptyMap()
        override suspend fun sourceType(sourceId: String): SourceType? = null
    }
}
