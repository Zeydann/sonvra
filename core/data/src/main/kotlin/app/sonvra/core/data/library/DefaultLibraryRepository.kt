package app.sonvra.core.data.library

import app.sonvra.core.data.home.HomeCacheDao
import app.sonvra.core.domain.Album
import app.sonvra.core.domain.Artist
import app.sonvra.core.domain.HomeSectionType
import app.sonvra.core.domain.LibraryRepository
import app.sonvra.core.domain.LibraryScanResult
import app.sonvra.core.domain.LibraryView
import app.sonvra.core.domain.LOCAL_SOURCE_ID
import app.sonvra.core.domain.Track
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicLong

@Singleton
class DefaultLibraryRepository @Inject constructor(
    private val dao: LibraryDao,
    private val scanner: LibraryScanner,
    private val playDao: TrackPlayDao,
    private val homeCacheDao: HomeCacheDao,
    private val favoriteDao: FavoriteTrackDao,
) : LibraryRepository {

    private val scanMutex = Mutex()
    private val scanCounter = AtomicLong(System.currentTimeMillis())

    @Volatile
    private var lastScanAtMs: Long = 0L

    override fun tracks(): Flow<List<Track>> =
        dao.observeTracks().map { rows -> rows.map { it.toDomain() } }

    override fun librarySongs(view: LibraryView): Flow<List<Track>> =
        dao.observeTracksWithStats().map { rows ->
            LibraryViewLogic.apply(rows.map { it.toDomain() }, view)
        }

    override fun libraryAlbums(view: LibraryView): Flow<List<Album>> =
        dao.observeTracksWithStats().map { rows ->
            LibraryViewLogic.albums(rows.map { it.toDomain() }, view)
        }

    override fun libraryArtists(view: LibraryView): Flow<List<Artist>> =
        dao.observeTracksWithStats().map { rows ->
            LibraryViewLogic.artists(rows.map { it.toDomain() }, view)
        }

    override fun favoriteTracks(): Flow<List<Track>> = combine(
        dao.observeFavorites().map { rows -> rows.map { it.toDomain() } },
        favoriteDao.observeAll().map { rows -> rows.map { it.toDomain() } },
    ) { local, remote ->
        (local + remote).sortedBy { it.title.lowercase() }
    }

    override fun downloadedTracks(): Flow<List<Track>> =
        dao.observeDownloads().map { rows -> rows.map { it.toDomain() } }

    override fun recentTracks(limit: Int): Flow<List<Track>> =
        dao.observeRecent(limit).map { rows -> rows.map { it.toDomain() } }

    override fun recentlyPlayedTracks(limit: Int): Flow<List<Track>> =
        dao.observeRecentlyPlayed(limit).map { rows -> rows.map { it.toDomain() } }

    override fun albums(): Flow<List<Album>> =
        dao.observeAlbums().map { rows -> rows.map { it.toDomain() } }

    override fun artists(): Flow<List<Artist>> =
        dao.observeArtists().map { rows -> rows.map { it.toDomain() } }

    override fun albumTracks(albumId: String): Flow<List<Track>> {
        val id = albumId.toLongOrNull() ?: return flowOf(emptyList())
        return dao.observeAlbumTracks(id).map { rows -> rows.map { it.toDomain() } }
    }

    override fun artistTracks(artist: String): Flow<List<Track>> =
        dao.observeArtistTracks(artist).map { rows -> rows.map { it.toDomain() } }

    override fun searchTracks(query: String): Flow<List<Track>> {
        val source = if (query.isBlank()) dao.observeTracks() else dao.searchTracks(query.trim())
        return source.map { rows -> rows.map { it.toDomain() } }
    }

    override fun searchAlbums(query: String): Flow<List<Album>> {
        val source = if (query.isBlank()) dao.observeAlbums() else dao.searchAlbums(query.trim())
        return source.map { rows -> rows.map { it.toDomain() } }
    }

    override fun searchArtists(query: String): Flow<List<Artist>> {
        val source = if (query.isBlank()) dao.observeArtists() else dao.searchArtists(query.trim())
        return source.map { rows -> rows.map { it.toDomain() } }
    }

    override suspend fun track(id: String): Track? = dao.trackById(id)?.toDomain()

    override suspend fun searchNow(query: String, limit: Int): List<Track> =
        dao.allTracks()
            .filter { LibrarySearch.matches(it, query) }
            .sortedBy { it.title.lowercase() }
            .take(limit)
            .map { it.toDomain() }

    override suspend fun setFavorite(trackId: String, favorite: Boolean) {
        scanMutex.withLock { dao.setFavorite(trackId, favorite) }
    }

    override suspend fun setFavorite(track: Track, favorite: Boolean) {
        if (track.sourceId == LOCAL_SOURCE_ID || track.sourceId.isBlank()) {
            scanMutex.withLock { dao.setFavorite(track.id, favorite) }
        } else if (favorite) {
            favoriteDao.upsert(track.toFavoriteEntity(System.currentTimeMillis()))
        } else {
            favoriteDao.delete(track.sourceId, track.id)
        }
    }

    override suspend fun scan(): LibraryScanResult = scanMutex.withLock { performScan() }

    override suspend fun ensureFresh() {
        if (isFresh()) return
        scanMutex.withLock {
            if (!isFresh()) performScan()
        }
    }

    private fun isFresh(): Boolean {
        val last = lastScanAtMs
        return last > 0L && System.currentTimeMillis() - last < FRESH_WINDOW_MS
    }

    private fun nextScanToken(): Long =
        scanCounter.updateAndGet { previous ->
            maxOf(previous + 1L, System.currentTimeMillis())
        }

    private suspend fun performScan(): LibraryScanResult {
        val scanned = try {
            scanner.scan()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return LibraryScanResult(permissionGranted = true, error = e.message)
        } ?: return LibraryScanResult(permissionGranted = false)

        val token = nextScanToken()
        val favorites = dao.allTracks()
            .asSequence()
            .filter { it.isFavorite }
            .map { it.id }
            .toSet()

        dao.upsertAll(
            scanned.map { row -> row.toEntity(scanToken = token, isFavorite = row.id in favorites) },
        )
        val removed = dao.deleteStale(token)
        playDao.deleteOrphanLocalPlays()
        if (removed > 0) {
            homeCacheDao.deleteByType(HomeSectionType.FROM_ARTIST.name)
        }
        lastScanAtMs = token

        return LibraryScanResult(
            permissionGranted = true,
            scannedCount = scanned.size,
            removedCount = removed,
        )
    }

    private companion object {
        const val FRESH_WINDOW_MS = 60_000L
    }
}
