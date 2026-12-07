package app.sonvra.core.data.library

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.sonvra.core.domain.ImportedPlaylist
import app.sonvra.core.domain.PlaylistRemoteInfo
import app.sonvra.core.domain.ResyncMode
import app.sonvra.core.domain.Track
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlaylistImportRepositoryTest {

    private lateinit var db: SonvraDatabase
    private lateinit var repository: DefaultPlaylistRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, SonvraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = DefaultPlaylistRepository(db.playlistDao(), db.libraryDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun remote(id: String = "PL1") = PlaylistRemoteInfo(
        source = "YOUTUBE_ACCOUNT",
        remotePlaylistId = id,
        lastSyncedAtMs = 500L,
    )

    private fun track(id: String, sourceId: String = "yt", title: String = "Song $id") = Track(
        id = id,
        title = title,
        artist = "Artist",
        durationMs = 1_000L,
        sourceId = sourceId,
    )

    @Test
    fun createImportedPreservesRemoteOrder() = runTest {
        val created = repository.createImported(
            name = "Mix",
            remote = remote(),
            tracks = listOf(track("c"), track("a"), track("b")),
        )

        assertEquals(3, created.added)
        assertEquals(
            listOf("c", "a", "b"),
            db.playlistDao().entriesOnce(created.localPlaylistId).map { it.sourceTrackId },
        )
    }

    @Test
    fun createImportedDedupesBySourceAndTrack() = runTest {
        val created = repository.createImported(
            name = "Mix",
            remote = remote(),
            tracks = listOf(
                track("a"),
                track("a"),
                track("a", sourceId = "other"),
            ),
        )

        assertEquals(2, created.added)
        assertEquals(1, created.skipped)
    }

    @Test
    fun createImportedStoresRemoteInfo() = runTest {
        val created = repository.createImported("Mix", remote("PL9"), listOf(track("a")))
        val info = repository.remoteInfo(created.localPlaylistId).first()

        assertNotNull(info)
        assertEquals("PL9", info?.remotePlaylistId)
        assertEquals("YOUTUBE_ACCOUNT", info?.source)
        assertEquals(500L, info?.lastSyncedAtMs)
    }

    @Test
    fun aLocallyCreatedPlaylistHasNoRemoteOrigin() = runTest {
        val id = repository.create("Local")
        assertNull(repository.remoteInfo(id).first())
    }

    @Test
    fun resyncKeepMineAppendsOnlyNewRowsAndKeepsLocalEdits() = runTest {
        val created = repository.createImported(
            name = "Mix",
            remote = remote(),
            tracks = listOf(track("a"), track("b")),
        )
        // A row the user added locally, and one they removed from remote.
        repository.addTracks(created.localPlaylistId, listOf(track("local", sourceId = "manual")))

        val result = repository.resync(
            playlistId = created.localPlaylistId,
            remote = remote(),
            tracks = listOf(track("b"), track("c")),
            mode = ResyncMode.KEEP_MINE,
        )

        assertEquals(1, result.added)
        assertEquals(1, result.alreadyPresent)
        assertEquals(0, result.removed)
        assertEquals(
            listOf("a", "b", "local", "c"),
            db.playlistDao().entriesOnce(created.localPlaylistId).map { it.sourceTrackId },
        )
    }

    @Test
    fun resyncReplaceFromRemoteTakesOrderAndMembership() = runTest {
        val created = repository.createImported(
            name = "Mix",
            remote = remote(),
            tracks = listOf(track("a"), track("b")),
        )
        repository.addTracks(created.localPlaylistId, listOf(track("manual", sourceId = "manual")))

        val result = repository.resync(
            playlistId = created.localPlaylistId,
            remote = remote("PL2"),
            tracks = listOf(track("c"), track("a")),
            mode = ResyncMode.REPLACE_FROM_REMOTE,
        )

        assertEquals(1, result.added)
        assertEquals(1, result.alreadyPresent)
        assertEquals(2, result.removed)
        assertEquals(
            listOf("c", "a"),
            db.playlistDao().entriesOnce(created.localPlaylistId).map { it.sourceTrackId },
        )
        assertEquals("PL2", repository.remoteInfo(created.localPlaylistId).first()?.remotePlaylistId)
    }

    @Test
    fun resyncThatResolvesNothingDoesNotThrow() = runTest {
        val created = repository.createImported("Empty", remote(), listOf(track("a")))

        val result: ImportedPlaylist = repository.resync(
            playlistId = created.localPlaylistId,
            remote = remote(),
            tracks = emptyList(),
            mode = ResyncMode.REPLACE_FROM_REMOTE,
        )

        assertEquals(1, result.removed)
        assertEquals(emptyList<String>(), db.playlistDao().entriesOnce(created.localPlaylistId).map { it.sourceTrackId })
    }

    @Test
    fun resyncOfADeletedPlaylistReportsNothingWritten() = runTest {
        val result = repository.resync(
            playlistId = 999L,
            remote = remote(),
            tracks = listOf(track("a"), track("a")),
            mode = ResyncMode.KEEP_MINE,
        )

        assertEquals(999L, result.localPlaylistId)
        assertEquals(0, result.added)
        assertEquals(2, result.skipped)
    }
}
