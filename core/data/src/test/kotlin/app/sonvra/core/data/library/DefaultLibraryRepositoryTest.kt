package app.sonvra.core.data.library

import app.sonvra.core.data.home.HomeCacheDao
import app.sonvra.core.data.home.HomeCacheEntity
import app.sonvra.core.domain.HomeSectionType
import app.sonvra.core.domain.LOCAL_SOURCE_ID
import app.sonvra.core.domain.LibraryScanResult
import app.sonvra.core.domain.Track
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultLibraryRepositoryTest {

    @Test
    fun scanStoresRowsAndKeepsFavorites() = runTest {
        val dao = FakeLibraryDao()
        dao.seed(entity(id = "u1", title = "Old title", favorite = true))
        val scanner = FakeScanner(
            rows = listOf(
                scanned(id = "u1", title = "New title"),
                scanned(id = "u2", title = "Second"),
            ),
        )
        val repository = DefaultLibraryRepository(dao, scanner, FakeTrackPlayDao(dao), FakeHomeCacheDao(), FakeFavoriteTrackDao())

        val result = repository.scan()

        assertEquals(LibraryScanResult(permissionGranted = true, scannedCount = 2, removedCount = 0), result)
        assertEquals(listOf("u1", "u2"), dao.tracks.value.map { it.id })
        assertEquals("New title", dao.tracks.value.first { it.id == "u1" }.title)
        assertTrue(dao.tracks.value.first { it.id == "u1" }.isFavorite)
        assertFalse(dao.tracks.value.first { it.id == "u2" }.isFavorite)
    }

    @Test
    fun scanRemovesRowsThatAreGoneFromTheDevice() = runTest {
        val dao = FakeLibraryDao()
        dao.seed(entity(id = "u1"))
        dao.seed(entity(id = "u2"))
        val playDao = FakeTrackPlayDao(dao)
        val homeCacheDao = FakeHomeCacheDao()
        val repository = DefaultLibraryRepository(
            dao,
            FakeScanner(rows = listOf(scanned(id = "u2"))),
            playDao,
            homeCacheDao,
            FakeFavoriteTrackDao(),
        )

        val result = repository.scan()

        assertEquals(1, result.removedCount)
        assertEquals(listOf("u2"), dao.tracks.value.map { it.id })
    }

    @Test
    fun scanWithoutPermissionLeavesLibraryUntouched() = runTest {
        val dao = FakeLibraryDao()
        dao.seed(entity(id = "u1"))
        val before = dao.tracks.value
        val repository = DefaultLibraryRepository(dao, FakeScanner(rows = null), FakeTrackPlayDao(dao), FakeHomeCacheDao(), FakeFavoriteTrackDao())

        val result = repository.scan()

        assertFalse(result.permissionGranted)
        assertEquals(before, dao.tracks.value)
    }

    @Test
    fun ensureFreshScansOnlyOnceWithinTheWindow() = runTest {
        val dao = FakeLibraryDao()
        val scanner = FakeScanner(rows = listOf(scanned(id = "u1")))
        val repository = DefaultLibraryRepository(dao, scanner, FakeTrackPlayDao(dao), FakeHomeCacheDao(), FakeFavoriteTrackDao())

        repository.ensureFresh()
        repository.ensureFresh()
        assertEquals(1, scanner.calls)

        repository.scan()
        assertEquals(2, scanner.calls)
    }

    @Test
    fun setFavoriteUpdatesTheRow() = runTest {
        val dao = FakeLibraryDao()
        dao.seed(entity(id = "u1", favorite = false))
        val repository = DefaultLibraryRepository(dao, FakeScanner(rows = emptyList()), FakeTrackPlayDao(dao), FakeHomeCacheDao(), FakeFavoriteTrackDao())

        repository.setFavorite("u1", true)

        assertTrue(dao.tracks.value.single().isFavorite)
    }

    @Test
    fun remoteFavoriteIsStoredListedAndRemoved() = runTest {
        val dao = FakeLibraryDao()
        val favoriteDao = FakeFavoriteTrackDao()
        val repository = DefaultLibraryRepository(
            dao,
            FakeScanner(rows = emptyList()),
            FakeTrackPlayDao(dao),
            FakeHomeCacheDao(),
            favoriteDao,
        )
        val remote = Track(id = "vid1", title = "Night Bus", artist = "Remote", sourceId = "ytmusic")

        repository.setFavorite(remote, true)

        val liked = repository.favoriteTracks().first()
        assertEquals(listOf("vid1"), liked.map { it.id })
        assertTrue(liked.single().isFavorite)
        assertEquals("ytmusic", liked.single().sourceId)
        assertTrue(dao.tracks.value.isEmpty())

        repository.setFavorite(remote, false)

        assertTrue(favoriteDao.rows.value.isEmpty())
        assertTrue(repository.favoriteTracks().first().none { it.id == "vid1" })
    }

    @Test
    fun searchNowIsCaseInsensitiveAndLimited() = runTest {
        val dao = FakeLibraryDao()
        dao.seed(entity(id = "u1", title = "Night Bus", album = "Debug Sessions"))
        dao.seed(entity(id = "u2", title = "Aurora Drift", album = "Night Sketches"))
        dao.seed(entity(id = "u3", title = "Paper Lantern"))
        val repository = DefaultLibraryRepository(dao, FakeScanner(rows = emptyList()), FakeTrackPlayDao(dao), FakeHomeCacheDao(), FakeFavoriteTrackDao())

        val matches = repository.searchNow("night", 10)
        assertEquals(listOf("Aurora Drift", "Night Bus"), matches.map { it.title })

        val limited = repository.searchNow("n", 2)
        assertEquals(2, limited.size)
    }

    @Test
    fun scanPrunesOrphanLocalHistoryFavoritesAndStaleArtistShelves() = runTest {
        val dao = FakeLibraryDao()
        dao.seed(entity(id = "u1", favorite = true))
        dao.seed(entity(id = "u2", favorite = true))
        val playDao = FakeTrackPlayDao(dao)
        playDao.upsert(
            TrackPlayEntity(
                sourceId = LOCAL_SOURCE_ID,
                sourceTrackId = "u1",
                playCount = 3,
                lastPlayedAtMs = 1_000L,
                title = "Gone Local",
                artist = "Dr. MAD",
            ),
        )
        playDao.upsert(
            TrackPlayEntity(
                sourceId = LOCAL_SOURCE_ID,
                sourceTrackId = "u2",
                playCount = 2,
                lastPlayedAtMs = 2_000L,
                title = "Surviving Local",
                artist = "Artist",
            ),
        )
        playDao.upsert(
            TrackPlayEntity(
                sourceId = "ytmusic",
                sourceTrackId = "vid1",
                playCount = 1,
                lastPlayedAtMs = 3_000L,
                title = "Remote Song",
                artist = "Remote Artist",
            ),
        )
        val homeCacheDao = FakeHomeCacheDao()
        homeCacheDao.upsertAll(
            listOf(
                HomeCacheEntity(
                    id = "artist:dr. mad",
                    type = HomeSectionType.FROM_ARTIST.name,
                    artistName = "Dr. MAD",
                    payloadJson = "{}",
                    fetchedAtMs = 1_000L,
                    position = 0,
                ),
                HomeCacheEntity(
                    id = "albums",
                    type = HomeSectionType.ALBUMS.name,
                    artistName = null,
                    payloadJson = "{}",
                    fetchedAtMs = 1_000L,
                    position = 1,
                ),
            ),
        )
        val repository = DefaultLibraryRepository(
            dao = dao,
            scanner = FakeScanner(rows = listOf(scanned(id = "u2"))),
            playDao = playDao,
            homeCacheDao = homeCacheDao,
            favoriteDao = FakeFavoriteTrackDao(),
        )

        val result = repository.scan()

        assertEquals(1, result.removedCount)
        assertEquals(listOf("u2"), dao.tracks.value.filter { it.isFavorite }.map { it.id })
        assertEquals(null, playDao.stats(LOCAL_SOURCE_ID, "u1"))
        assertEquals(2, playDao.stats(LOCAL_SOURCE_ID, "u2")?.playCount)
        assertEquals(1, playDao.stats("ytmusic", "vid1")?.playCount)
        assertEquals(listOf("albums"), homeCacheDao.all().map { it.id })
    }

    private class FakeLibraryDao : LibraryDao {
        val tracks = MutableStateFlow<List<LibraryTrackEntity>>(emptyList())

        fun seed(row: LibraryTrackEntity) {
            tracks.value = tracks.value + row
        }

        override fun observeTracks(): Flow<List<LibraryTrackEntity>> = tracks

        override fun observeTracksWithStats(): Flow<List<LibraryTrackWithStats>> =
            MutableStateFlow(
                tracks.value.map {
                    LibraryTrackWithStats(track = it, playCount = 0, lastPlayedAtMs = 0L)
                },
            )

        override suspend fun allTracksWithStats(): List<LibraryTrackWithStats> =
            tracks.value.map {
                LibraryTrackWithStats(track = it, playCount = 0, lastPlayedAtMs = 0L)
            }

        override fun observeFavorites(): Flow<List<LibraryTrackEntity>> =
            MutableStateFlow(tracks.value.filter { it.isFavorite })

        override fun observeDownloads(): Flow<List<LibraryTrackEntity>> = tracks

        override fun observeRecent(limit: Int): Flow<List<LibraryTrackEntity>> =
            flowOf(tracks.value.take(limit))

        override fun observeRecentlyPlayed(limit: Int): Flow<List<LibraryTrackWithStats>> =
            flowOf(emptyList())

        override fun observeAlbumTracks(albumId: Long): Flow<List<LibraryTrackEntity>> =
            flowOf(tracks.value.filter { it.albumId == albumId })

        override fun observeArtistTracks(artist: String): Flow<List<LibraryTrackEntity>> =
            flowOf(tracks.value.filter { it.artist == artist })

        override fun observeAlbums(): Flow<List<AlbumRow>> = flowOf(emptyList())

        override fun observeArtists(): Flow<List<ArtistRow>> = flowOf(emptyList())

        override fun searchTracks(query: String): Flow<List<LibraryTrackEntity>> =
            flowOf(emptyList())

        override fun searchAlbums(query: String): Flow<List<AlbumRow>> = flowOf(emptyList())

        override fun searchArtists(query: String): Flow<List<ArtistRow>> = flowOf(emptyList())

        override suspend fun trackById(id: String): LibraryTrackEntity? =
            tracks.value.firstOrNull { it.id == id }

        override suspend fun allTracks(): List<LibraryTrackEntity> = tracks.value

        override suspend fun upsertAll(tracks: List<LibraryTrackEntity>) {
            val merged = this.tracks.value.associateBy { it.id }.toMutableMap()
            tracks.forEach { merged[it.id] = it }
            this.tracks.value = merged.values.toList()
        }

        override suspend fun deleteStale(token: Long): Int {
            val stale = tracks.value.count { it.lastSeenScan != token }
            tracks.value = tracks.value.filter { it.lastSeenScan == token }
            return stale
        }

        override suspend fun setFavorite(id: String, favorite: Boolean) {
            tracks.value = tracks.value.map {
                if (it.id == id) it.copy(isFavorite = favorite) else it
            }
        }
    }

    private class FakeTrackPlayDao(
        private val libraryDao: FakeLibraryDao,
    ) : TrackPlayDao {
        private val rows = mutableListOf<TrackPlayEntity>()

        override suspend fun stats(sourceId: String, sourceTrackId: String): TrackPlayEntity? =
            rows.firstOrNull { it.sourceId == sourceId && it.sourceTrackId == sourceTrackId }

        override suspend fun upsert(stats: TrackPlayEntity) {
            rows.removeAll { it.sourceId == stats.sourceId && it.sourceTrackId == stats.sourceTrackId }
            rows.add(stats)
        }

        override fun observeStats(sourceId: String, sourceTrackId: String): Flow<TrackPlayEntity?> =
            flowOf(rows.firstOrNull { it.sourceId == sourceId && it.sourceTrackId == sourceTrackId })

        override suspend fun recentPlays(limit: Int): List<TrackPlayEntity> =
            rows.sortedByDescending { it.lastPlayedAtMs }.take(limit)

        override fun observeRecentPlays(limit: Int): Flow<List<RecentPlayRow>> = flowOf(emptyList())

        override suspend fun deleteOrphanLocalPlays(): Int {
            val existingIds = libraryDao.tracks.value.map { it.id }.toSet()
            val before = rows.size
            rows.removeAll { it.sourceId == LOCAL_SOURCE_ID && it.sourceTrackId !in existingIds }
            return before - rows.size
        }
    }

    private class FakeHomeCacheDao : HomeCacheDao {
        private val rows = MutableStateFlow<List<HomeCacheEntity>>(emptyList())

        override fun observeAll(): Flow<List<HomeCacheEntity>> = rows

        override fun observeByAuthenticated(authenticated: Boolean): Flow<List<HomeCacheEntity>> =
            rows.map { list -> list.filter { it.authenticated == authenticated } }

        override suspend fun all(): List<HomeCacheEntity> = rows.value

        override suspend fun allByAuthenticated(authenticated: Boolean): List<HomeCacheEntity> =
            rows.value.filter { it.authenticated == authenticated }

        override suspend fun upsertAll(rows: List<HomeCacheEntity>) {
            val merged = this.rows.value.associateBy { it.id }.toMutableMap()
            rows.forEach { merged[it.id] = it }
            this.rows.value = merged.values.toList()
        }

        override suspend fun clear() {
            rows.value = emptyList()
        }

        override suspend fun deleteByAuthenticated(authenticated: Boolean) {
            rows.value = rows.value.filterNot { it.authenticated == authenticated }
        }

        override suspend fun deleteByType(type: String) {
            rows.value = rows.value.filterNot { it.type == type }
        }

        override suspend fun deleteByTypeAndAuthenticated(type: String, authenticated: Boolean) {
            rows.value = rows.value.filterNot { it.type == type && it.authenticated == authenticated }
        }

        override suspend fun newestAtMs(): Long? = rows.value.maxOfOrNull { it.fetchedAtMs }

        override suspend fun newestAtMs(authenticated: Boolean): Long? =
            rows.value.filter { it.authenticated == authenticated }.maxOfOrNull { it.fetchedAtMs }
    }

    private class FakeFavoriteTrackDao : FavoriteTrackDao {
        val rows = MutableStateFlow<List<FavoriteTrackEntity>>(emptyList())

        override fun observeAll(): Flow<List<FavoriteTrackEntity>> = rows

        override suspend fun upsert(track: FavoriteTrackEntity) {
            rows.value = rows.value
                .filterNot { it.sourceId == track.sourceId && it.trackId == track.trackId } + track
        }

        override suspend fun delete(sourceId: String, trackId: String) {
            rows.value = rows.value.filterNot { it.sourceId == sourceId && it.trackId == trackId }
        }
    }

    private class FakeScanner(
        var rows: List<ScannedTrack>?,
        var calls: Int = 0,
    ) : LibraryScanner {
        override suspend fun scan(): List<ScannedTrack>? {
            calls += 1
            return rows
        }
    }

    private companion object {
        fun entity(
            id: String,
            title: String = "Track $id",
            album: String = "Album",
            favorite: Boolean = false,
        ) = LibraryTrackEntity(
            id = id,
            mediaId = id.hashCode().toLong(),
            title = title,
            artist = "Artist",
            album = album,
            albumId = 1L,
            trackNumber = 1,
            durationMs = 24_000L,
            mimeType = "audio/mpeg",
            artworkUri = null,
            dateAddedSeconds = 1_700_000_000L,
            isFavorite = favorite,
            lastSeenScan = 0L,
        )

        fun scanned(
            id: String,
            title: String = "Track $id",
        ) = ScannedTrack(
            id = id,
            mediaId = id.hashCode().toLong(),
            title = title,
            artist = "Artist",
            album = "Album",
            albumId = 1L,
            trackNumber = 1,
            durationMs = 24_000L,
            mimeType = "audio/mpeg",
            artworkUri = null,
            dateAddedSeconds = 1_700_000_000L,
        )
    }
}
