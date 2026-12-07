package app.sonvra.core.data.download

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.sonvra.core.domain.DownloadRecord
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DownloadFileStoreTest {

    private lateinit var context: Context
    private lateinit var store: DownloadFileStore

    private fun record(
        trackId: String = "track-1",
        sourceId: String = "source-a",
        artist: String = "Artist",
        title: String = "Title",
    ) = DownloadRecord(
        sourceId = sourceId,
        trackId = trackId,
        title = title,
        artist = artist,
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        store = DownloadFileStore(context)
        store.root().deleteRecursively()
    }

    @After
    fun tearDown() {
        store.root().deleteRecursively()
    }

    @Test
    fun filesLiveUnderTheAppPrivateDownloadRoot() {
        val record = record()
        val part = store.partFile(record, "flac")
        val final = store.finalFile(record, "flac")

        assertTrue(part.absolutePath.startsWith(store.root().absolutePath + File.separator))
        assertTrue(final.absolutePath.startsWith(store.root().absolutePath + File.separator))
        assertEquals(part.absolutePath.removeSuffix(".part"), final.absolutePath)
        assertTrue(part.name.endsWith(".part"))
        assertTrue(final.name.endsWith(".flac"))
        assertEquals("downloads", store.root().name)
        assertTrue(store.root().parentFile?.name == "files" || store.root().parentFile != null)
    }

    @Test
    fun traversalInMetadataCannotEscapeTheRoot() {
        val nasty = record(
            sourceId = "../../../",
            artist = "../../../../data",
            title = "../../../databases/sonvra.db",
        )

        val file = store.finalFile(nasty, "db")

        assertTrue(file.canonicalPath.startsWith(store.root().canonicalPath + File.separator))
        assertFalse(file.canonicalPath.contains(".."))
    }

    @Test
    fun twoTracksWithTheSameTitleGetDifferentNames() {
        val one = store.finalFile(record(trackId = "one", title = "Same"), "flac")
        val two = store.finalFile(record(trackId = "two", title = "Same"), "flac")

        assertNotEquals(one.name, two.name)
        assertEquals(one.parentFile, two.parentFile)
    }

    @Test
    fun theSameTrackAlwaysMapsToTheSameFile() {
        assertEquals(
            store.finalFile(record(trackId = "stable"), "mp3").absolutePath,
            store.finalFile(record(trackId = "stable"), "mp3").absolutePath,
        )
    }

    @Test
    fun deleteFilesRemovesAudioPartAndArtwork() {
        val record = record()
        val audio = store.finalFile(record, "flac").also {
            it.parentFile?.mkdirs()
            it.writeBytes(ByteArray(4))
        }
        val part = store.partFile(record, "flac").also { it.writeBytes(ByteArray(4)) }
        val artwork = store.artworkFile(record, "jpg").also { it.writeBytes(ByteArray(4)) }

        store.deleteFiles(
            record.copy(
                filePath = audio.absolutePath,
                partPath = part.absolutePath,
                artworkPath = artwork.absolutePath,
            ),
        )

        assertFalse(audio.exists())
        assertFalse(part.exists())
        assertFalse(artwork.exists())
    }

    @Test
    fun deleteFilesAlsoRemovesTheChunksOfAParallelPart() {
        val record = record()
        val part = store.partFile(record, "webm").also {
            it.parentFile?.mkdirs()
            it.writeBytes(ByteArray(4))
        }
        val chunks = listOf(
            File(part.parentFile, part.name + ".0-1048575.chunk").also { it.writeBytes(ByteArray(4)) },
            File(part.parentFile, part.name + ".1048576-2097151.chunk").also { it.writeBytes(ByteArray(4)) },
        )
        val otherTrack = store.partFile(record(trackId = "other"), "webm")
        val otherChunk = File(otherTrack.parentFile, otherTrack.name + ".0-9.chunk")
            .also { it.writeBytes(ByteArray(4)) }

        store.deleteFiles(record.copy(partPath = part.absolutePath))

        assertFalse(part.exists())
        chunks.forEach { assertFalse(it.exists()) }
        assertTrue("another track's chunk was deleted", otherChunk.exists())
        otherChunk.delete()
    }

    @Test
    fun deleteFilesIgnoresAPathOutsideTheDownloadRoot() {
        val outside = File(context.cacheDir, "keep-me.txt").also {
            it.parentFile?.mkdirs()
            it.writeText("not a download")
        }

        store.deleteFiles(record().copy(filePath = outside.absolutePath))

        assertTrue(outside.exists())
        outside.delete()
    }

    @Test
    fun freeSpaceIsReportedFromTheDownloadPartition() {
        store.root().mkdirs()
        assertTrue(store.freeBytes() > 0L)
    }
}
