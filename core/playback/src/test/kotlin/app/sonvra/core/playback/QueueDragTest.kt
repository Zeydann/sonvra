package app.sonvra.core.playback

import app.sonvra.core.domain.Track
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QueueDragTest {

    private fun track(id: Int) = Track(
        id = id.toString(),
        title = "Track $id",
        artist = "Artist",
    )

    private val items = (0..4).map(::track)

    @Test
    fun `target index follows drag distance`() {
        assertEquals(3, QueueDrag.targetIndex(from = 1, dragDyPx = 200f, rowHeightPx = 100, size = 5))
        assertEquals(0, QueueDrag.targetIndex(from = 1, dragDyPx = -200f, rowHeightPx = 100, size = 5))
    }

    @Test
    fun `target index clamps to queue bounds`() {
        assertEquals(4, QueueDrag.targetIndex(from = 4, dragDyPx = 900f, rowHeightPx = 100, size = 5))
        assertEquals(0, QueueDrag.targetIndex(from = 0, dragDyPx = -900f, rowHeightPx = 100, size = 5))
    }

    @Test
    fun `target index ignores invalid sizes`() {
        assertEquals(2, QueueDrag.targetIndex(from = 2, dragDyPx = 100f, rowHeightPx = 100, size = 0))
        assertEquals(2, QueueDrag.targetIndex(from = 2, dragDyPx = 100f, rowHeightPx = 0, size = 5))
    }

    @Test
    fun `move reorders forward and backward`() {
        assertEquals(listOf("0", "2", "3", "1", "4"), QueueDrag.move(items, 1, 3).map { it.id })
        assertEquals(listOf("1", "0", "2", "3", "4"), QueueDrag.move(items, 1, 0).map { it.id })
    }

    @Test
    fun `move ignores no-op and out of range`() {
        assertEquals(items, QueueDrag.move(items, 2, 2))
        assertEquals(items, QueueDrag.move(items, -1, 2))
        assertEquals(items, QueueDrag.move(items, 2, 9))
    }

    @Test
    fun `repeat mode cycles off all one`() {
        assertEquals(RepeatMode.ALL, RepeatMode.OFF.next())
        assertEquals(RepeatMode.ONE, RepeatMode.ALL.next())
        assertEquals(RepeatMode.OFF, RepeatMode.ONE.next())
    }

    @Test
    fun `saved session round trips`() {
        val session = SavedSession(
            entries = listOf(
                SavedQueueEntry(
                    mediaId = "a",
                    uri = "android.resource://app.sonvra/raw/tone",
                    title = "Tone",
                    artist = "Sonvra",
                    durationMs = 20_000L,
                ),
            ),
            index = 0,
            positionMs = 4_200L,
            shuffle = true,
            repeatMode = 2,
        )
        val json = Json
        val restored = json.decodeFromString<SavedSession>(
            json.encodeToString(SavedSession.serializer(), session),
        )
        assertEquals(session, restored)
        assertNull(PlaybackSnapshotStoreJson.decode("not json"))
    }

    private object PlaybackSnapshotStoreJson {
        private val json = Json { ignoreUnknownKeys = true }
        fun decode(raw: String): SavedSession? =
            runCatching { json.decodeFromString<SavedSession>(raw) }.getOrNull()
    }
}
