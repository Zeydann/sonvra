package app.sonvra.core.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SavedSessionPruneTest {

    private fun entry(id: String) = SavedQueueEntry(
        mediaId = id,
        uri = "content://media/external/audio/media/$id",
        title = "Track $id",
        artist = "Artist",
    )

    @Test
    fun returnsNullWhenAllEntriesAreMissing() {
        val session = SavedSession(entries = listOf(entry("1"), entry("2")), index = 0, positionMs = 4_000L)
        assertNull(session.pruneMissing { false })
    }

    @Test
    fun shiftsIndexAndKeepsPositionWhenEarlierEntryIsDropped() {
        val session = SavedSession(
            entries = listOf(entry("1"), entry("2"), entry("3")),
            index = 2,
            positionMs = 12_500L,
            shuffle = true,
            repeatMode = 1,
        )

        val pruned = session.pruneMissing { !it.endsWith("/1") }

        assertEquals(listOf("2", "3"), pruned?.entries?.map { it.mediaId })
        assertEquals(1, pruned?.index)
        assertEquals(12_500L, pruned?.positionMs)
        assertEquals(true, pruned?.shuffle)
        assertEquals(1, pruned?.repeatMode)
    }

    @Test
    fun resetsIndexAndPositionWhenActiveEntryIsDropped() {
        val session = SavedSession(
            entries = listOf(entry("1"), entry("2")),
            index = 0,
            positionMs = 9_000L,
        )

        val pruned = session.pruneMissing { !it.endsWith("/1") }

        assertEquals(listOf("2"), pruned?.entries?.map { it.mediaId })
        assertEquals(0, pruned?.index)
        assertEquals(0L, pruned?.positionMs)
    }
}
