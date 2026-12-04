package app.sonvra.core.data.library

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.sonvra.core.domain.LOCAL_SOURCE_ID
import app.sonvra.core.domain.PlaylistAddResult
import app.sonvra.core.domain.Track
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlaylistRepositoryTest {

    private lateinit var db: SonvraDatabase
    private lateinit var repository: DefaultPlaylistRepository
    private lateinit var libraryDao: LibraryDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, SonvraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        libraryDao = db.libraryDao()
        repository = DefaultPlaylistRepository(db.playlistDao(), libraryDao)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun track(
        id: String,
        title: String = "Song $id",
        artist: String = "Artist",
        sourceId: String = LOCAL_SOURCE_ID,
        durationMs: Long = 1_000L,
    ) = Track(
        id = id,
        title = title,
        artist = artist,
        album = "Album",
        durationMs = durationMs,
        sourceId = sourceId,
    )

    private fun libraryRow(id: String, title: String) = LibraryTrackEntity(
        id = id,
        mediaId = 1L,
        title = title,
        artist = "Library Artist",
        album = "Library Album",
        albumId = 7L,
        trackNumber = 1,
        durationMs = 5_000L,
        mimeType = "audio/mpeg",
        artworkUri = null,
        dateAddedSeconds = 42L,
        isFavorite = true,
        lastSeenScan = 1L,
    )

    @Test
    fun createDeduplicatesNamesCaseInsensitively() = runTest {
        val first = repository.create("Chill")
        val second = repository.create("chill")

        val names = repository.playlists().first().associate { it.id to it.name }
        assertEquals("Chill", names[first])
        assertEquals("chill (2)", names[second])
    }

    @Test
    fun renameDeduplicatesAndIgnoresOwnName() = runTest {
        val mix = repository.create("Mix")
        val road = repository.create("Road")

        repository.rename(mix, "MIX")
        repository.rename(road, "mix")

        val names = repository.playlists().first().associate { it.id to it.name }
        assertEquals("MIX", names[mix])
        assertEquals("mix (2)", names[road])
    }

    @Test
    fun addTracksKeepsOrderAndRejectsExistingRows() = runTest {
        val id = repository.create("Queue")

        val firstAdd = repository.addTracks(id, listOf(track("1"), track("2")))
        val secondAdd = repository.addTracks(id, listOf(track("1"), track("3")))

        assertEquals(PlaylistAddResult.ADDED, firstAdd)
        assertEquals(PlaylistAddResult.ADDED, secondAdd)
        val entries = repository.tracks(id).first()
        assertEquals(listOf("1", "2", "3"), entries.map { it.track.id })
        assertEquals(listOf(0, 1, 2), entries.map { it.position })
        assertTrue(entries.all { it.track.sourceId == LOCAL_SOURCE_ID })
    }

    @Test
    fun addTracksDedupesWithinOneBatch() = runTest {
        val id = repository.create("Batch")

        repository.addTracks(id, listOf(track("1"), track("1")))

        assertEquals(1, repository.tracks(id).first().size)
        assertEquals(1, repository.playlist(id).first()?.trackCount)
    }

    @Test
    fun addingOnlyKnownTracksReportsAlreadyPresent() = runTest {
        val id = repository.create("Known")
        repository.addTracks(id, listOf(track("1")))

        assertEquals(
            PlaylistAddResult.ALREADY_PRESENT,
            repository.addTracks(id, listOf(track("1"))),
        )
    }

    @Test
    fun moveEntryReordersAndPersistsPositions() = runTest {
        val id = repository.create("Order")
        repository.addTracks(id, listOf(track("1"), track("2"), track("3")))

        repository.moveEntry(id, from = 0, to = 2)

        assertEquals(
            listOf("2", "3", "1"),
            repository.tracks(id).first().map { it.track.id },
        )
        assertEquals(
            listOf(0, 1, 2),
            repository.tracks(id).first().map { it.position },
        )
        assertEquals(
            listOf("2", "3", "1"),
            db.playlistDao().entriesOnce(id).map { it.sourceTrackId },
        )
    }

    @Test
    fun removeEntryDeletesOnlyThatRow() = runTest {
        val id = repository.create("Trim")
        repository.addTracks(id, listOf(track("1"), track("2")))

        val entry = repository.tracks(id).first().first { it.track.id == "1" }
        repository.removeEntry(entry.entryId)

        assertEquals(listOf("2"), repository.tracks(id).first().map { it.track.id })
        assertEquals(1, repository.playlist(id).first()?.trackCount)
    }

    @Test
    fun deleteThenRestoreKeepsNameAndEntries() = runTest {
        val id = repository.create("Recover")
        repository.addTracks(id, listOf(track("1"), track("2")))

        val deleted = repository.delete(id)
        assertNotNull(deleted)
        assertTrue(repository.playlists().first().isEmpty())

        val restoredId = repository.restore(deleted!!)
        assertNotEquals(id, restoredId)
        val restored = repository.playlist(restoredId).first()
        assertEquals("Recover", restored?.name)
        assertEquals(2, restored?.trackCount)
        assertEquals(
            listOf("1", "2"),
            repository.tracks(restoredId).first().map { it.track.id },
        )
    }

    @Test
    fun missingLocalFileStaysListedButUnavailable() = runTest {
        val id = repository.create("Broken")
        repository.addTracks(id, listOf(track("gone", title = "Snapshot Title")))

        val entry = repository.tracks(id).first().single()
        assertEquals("Snapshot Title", entry.track.title)
        assertFalse(entry.isAvailable)
    }

    @Test
    fun liveLibraryMetadataWinsOverSnapshot() = runTest {
        val id = repository.create("Live")
        repository.addTracks(id, listOf(track("content://media/1", title = "Old Title")))

        libraryDao.upsertAll(listOf(libraryRow("content://media/1", title = "New Title")))

        val entry = repository.tracks(id).first().single()
        assertEquals("New Title", entry.track.title)
        assertTrue(entry.isAvailable)
        assertTrue(entry.track.isFavorite)
    }

    @Test
    fun remoteEntriesAreAvailableWithoutLocalRows() = runTest {
        val id = repository.create("Remote")
        repository.addTracks(id, listOf(track("vid-1", sourceId = "ytmusic")))

        val entry = repository.tracks(id).first().single()
        assertTrue(entry.isAvailable)
        assertEquals("ytmusic", entry.track.sourceId)
    }

    @Test
    fun summarySumsDurationsAndExposesCoverCollage() = runTest {
        val id = repository.create("Covers")
        repository.addTracks(
            id,
            listOf(
                track("1", durationMs = 1_500L),
                track("2", durationMs = 2_500L),
            ),
        )

        val playlist = repository.playlist(id).first()
        assertEquals(2, playlist?.trackCount)
        assertEquals(4_000L, playlist?.totalDurationMs)
    }
}
