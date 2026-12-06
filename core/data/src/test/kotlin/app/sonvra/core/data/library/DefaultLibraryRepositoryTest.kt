package app.sonvra.core.data.library

import app.sonvra.core.domain.LibraryScanResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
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
        val repository = DefaultLibraryRepository(dao, scanner)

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
        val repository = DefaultLibraryRepository(
            dao,
            FakeScanner(rows = listOf(scanned(id = "u2"))),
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
        val repository = DefaultLibraryRepository(dao, FakeScanner(rows = null))

        val result = repository.scan()

        assertFalse(result.permissionGranted)
        assertEquals(before, dao.tracks.value)
    }

    @Test
    fun ensureFreshScansOnlyOnceWithinTheWindow() = runTest {
        val dao = FakeLibraryDao()
        val scanner = FakeScanner(rows = listOf(scanned(id = "u1")))
        val repository = DefaultLibraryRepository(dao, scanner)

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
        val repository = DefaultLibraryRepository(dao, FakeScanner(rows = emptyList()))

        repository.setFavorite("u1", true)

        assertTrue(dao.tracks.value.single().isFavorite)
    }

    @Test
    fun searchNowIsCaseInsensitiveAndLimited() = runTest {
        val dao = FakeLibraryDao()
        dao.seed(entity(id = "u1", title = "Night Bus", album = "Debug Sessions"))
        dao.seed(entity(id = "u2", title = "Aurora Drift", album = "Night Sketches"))
        dao.seed(entity(id = "u3", title = "Paper Lantern"))
        val repository = DefaultLibraryRepository(dao, FakeScanner(rows = emptyList()))

        val matches = repository.searchNow("night", 10)
        assertEquals(listOf("Aurora Drift", "Night Bus"), matches.map { it.title })

        val limited = repository.searchNow("n", 2)
        assertEquals(2, limited.size)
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
