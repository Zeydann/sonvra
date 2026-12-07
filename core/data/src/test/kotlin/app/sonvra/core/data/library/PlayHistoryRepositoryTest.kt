package app.sonvra.core.data.library

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.sonvra.core.domain.LOCAL_SOURCE_ID
import app.sonvra.core.domain.Track
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlayHistoryRepositoryTest {

    private lateinit var db: SonvraDatabase
    private lateinit var repository: DefaultPlayHistoryRepository

    private fun localTrack(id: String, title: String = "Local") =
        Track(id = id, title = title, artist = "Artist", sourceId = LOCAL_SOURCE_ID)

    private fun remoteTrack(id: String) = Track(
        id = id,
        title = "traitor",
        artist = "Olivia Rodrigo",
        album = "SOUR",
        durationMs = 195_000L,
        artworkUri = "sonvra-source://ytmusic/https%3A%2F%2Fimg.example%2Fcover%3Dw120-h120",
        sourceId = "ytmusic",
    )

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, SonvraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = DefaultPlayHistoryRepository(db.trackPlayDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun recordPlayIncrementsCountAndStampsTime() = runTest {
        repository.recordPlay(localTrack("content://media/1"))
        repository.recordPlay(localTrack("content://media/1"))

        val stats = db.trackPlayDao().stats(LOCAL_SOURCE_ID, "content://media/1")
        assertEquals(2, stats?.playCount)
        assertTrue((stats?.lastPlayedAtMs ?: 0L) > 0L)
    }

    @Test
    fun statsFlowCanBeReadThroughDao() = runTest {
        repository.recordPlay(localTrack("content://media/2"))

        val stats = db.trackPlayDao().observeStats(LOCAL_SOURCE_ID, "content://media/2").first()
        assertEquals(1, stats?.playCount)
    }

    @Test
    fun blankTrackIdIsIgnored() = runTest {
        repository.recordPlay(Track(id = "", title = "x", artist = "a", sourceId = LOCAL_SOURCE_ID))

        assertEquals(null, db.trackPlayDao().stats(LOCAL_SOURCE_ID, ""))
    }

    @Test
    fun emptySourceIdFallsBackToLocal() = runTest {
        repository.recordPlay(Track(id = "content://media/3", title = "x", artist = "a", sourceId = ""))

        assertEquals(1, db.trackPlayDao().stats(LOCAL_SOURCE_ID, "content://media/3")?.playCount)
    }

    @Test
    fun remoteTrackKeepsMetadataForOfflineRecents() = runTest {
        repository.recordPlay(remoteTrack("dQw4w9WgXcQ"))

        val recent = repository.recent(10).first()
        assertEquals(1, recent.size)
        val track = recent.single()
        assertEquals("ytmusic", track.sourceId)
        assertEquals("dQw4w9WgXcQ", track.id)
        assertEquals("traitor", track.title)
        assertEquals("Olivia Rodrigo", track.artist)
        assertEquals("SOUR", track.album)
        assertEquals(195_000L, track.durationMs)
        assertTrue(track.artworkUri?.startsWith("sonvra-source://") == true)
    }

    @Test
    fun replayUpdatesOneRowAndMovesItToTheTop() = runTest {
        repository.recordPlay(remoteTrack("first"))
        repository.recordPlay(remoteTrack("second"))
        repository.recordPlay(remoteTrack("first"))

        val recent = repository.recent(10).first()
        assertEquals(2, recent.size)
        assertEquals("first", recent.first().id)
        assertEquals(2, recent.first().playCount)
    }

    @Test
    fun recentsMixLocalAndRemoteNewestFirst() = runTest {
        db.libraryDao().upsertAll(
            listOf(
                LibraryTrackEntity(
                    id = "local-1",
                    mediaId = 1L,
                    title = "Local One",
                    artist = "Artist",
                    album = "Album",
                    albumId = 1L,
                    trackNumber = 1,
                    durationMs = 10_000L,
                    mimeType = "audio/mpeg",
                    artworkUri = null,
                    dateAddedSeconds = 1_700_000_000L,
                    isFavorite = false,
                    lastSeenScan = 1L,
                ),
            ),
        )
        repository.recordPlay(localTrack("local-1", title = "Local One"))
        repository.recordPlay(remoteTrack("remote-1"))

        val recent = repository.recent(10).first()
        assertEquals(2, recent.size)
        assertEquals("remote-1", recent[0].id)
        assertEquals("local-1", recent[1].id)
        assertEquals(LOCAL_SOURCE_ID, recent[1].sourceId)
    }

    @Test
    fun missingLocalTrackIsHiddenFromRecentsAndPruned() = runTest {
        repository.recordPlay(localTrack("content://media/deleted", title = "Andromeda"))
        repository.recordPlay(remoteTrack("remote-1"))

        val recent = repository.recent(10).first()
        assertEquals(listOf("remote-1"), recent.map { it.id })
        assertEquals(listOf("remote-1"), db.trackPlayDao().recentPlays(10).map { it.sourceTrackId })

        val pruned = db.trackPlayDao().deleteOrphanLocalPlays()
        assertEquals(1, pruned)
        assertEquals(null, db.trackPlayDao().stats(LOCAL_SOURCE_ID, "content://media/deleted"))
        assertEquals(1, db.trackPlayDao().stats("ytmusic", "remote-1")?.playCount)
    }
}
