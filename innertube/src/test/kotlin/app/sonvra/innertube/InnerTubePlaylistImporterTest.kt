package app.sonvra.innertube

import app.sonvra.core.domain.DeletedPlaylist
import app.sonvra.core.domain.ImportMatchStatus
import app.sonvra.core.domain.ImportSkipReason
import app.sonvra.core.domain.ImportSource
import app.sonvra.core.domain.ImportedPlaylist
import app.sonvra.core.domain.Playlist
import app.sonvra.core.domain.PlaylistAddResult
import app.sonvra.core.domain.PlaylistImportReview
import app.sonvra.core.domain.PlaylistImportWriter
import app.sonvra.core.domain.PlaylistRemoteInfo
import app.sonvra.core.domain.PlaylistRepository
import app.sonvra.core.domain.PlaylistTrack
import app.sonvra.core.domain.ResyncMode
import app.sonvra.core.domain.SourceResult
import app.sonvra.core.domain.Track
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InnerTubePlaylistImporterTest {

    @Test
    fun mapsPlayableUnavailableDeletedPrivateAndNonMusicItemsWithReasons() {
        val matched = InnerTubePlaylistImporter.mapToReviewItem(
            InnerTubeParsers.InnerTubePlaylistTrack(
                position = 0,
                videoId = "vid_ok_1",
                title = "Clear Horizon",
                artist = "Synth Trio",
                durationMs = 195_000L,
                isAvailable = true,
            ),
            sourceId = "ytmusic",
        )
        assertEquals(ImportMatchStatus.MATCHED, matched.status)
        assertNull(matched.reason)
        assertEquals("vid_ok_1", matched.track?.id)
        assertEquals("ytmusic", matched.track?.sourceId)

        val uncertain = InnerTubePlaylistImporter.mapToReviewItem(
            InnerTubeParsers.InnerTubePlaylistTrack(
                position = 1,
                videoId = "vid_no_artist",
                title = "Mystery Cut",
                artist = "",
                isAvailable = true,
            ),
            sourceId = "ytmusic",
        )
        assertEquals(ImportMatchStatus.UNCERTAIN, uncertain.status)
        assertEquals("vid_no_artist", uncertain.track?.id)

        val unavailable = InnerTubePlaylistImporter.mapToReviewItem(
            InnerTubeParsers.InnerTubePlaylistTrack(
                position = 2,
                videoId = null,
                title = "Greyed Out",
                artist = "Artist",
                isAvailable = false,
            ),
            sourceId = "ytmusic",
        )
        assertEquals(ImportMatchStatus.NOT_FOUND, unavailable.status)
        assertEquals(ImportSkipReason.UNAVAILABLE, unavailable.reason)
        assertNull(unavailable.track)

        val deleted = InnerTubePlaylistImporter.mapToReviewItem(
            InnerTubeParsers.InnerTubePlaylistTrack(
                position = 3,
                videoId = null,
                title = "[Deleted video]",
                artist = "",
                isAvailable = false,
                isDeleted = true,
            ),
            sourceId = "ytmusic",
        )
        assertEquals(ImportMatchStatus.NOT_FOUND, deleted.status)
        assertEquals(ImportSkipReason.DELETED, deleted.reason)

        val privateItem = InnerTubePlaylistImporter.mapToReviewItem(
            InnerTubeParsers.InnerTubePlaylistTrack(
                position = 4,
                videoId = null,
                title = "[Private video]",
                artist = "",
                isAvailable = false,
                isPrivate = true,
            ),
            sourceId = "ytmusic",
        )
        assertEquals(ImportMatchStatus.NOT_FOUND, privateItem.status)
        assertEquals(ImportSkipReason.PRIVATE, privateItem.reason)

        val podcast = InnerTubePlaylistImporter.mapToReviewItem(
            InnerTubeParsers.InnerTubePlaylistTrack(
                position = 5,
                videoId = "vid_pod_1",
                title = "Episode 1",
                artist = "Show",
                isAvailable = true,
                isNonMusic = true,
            ),
            sourceId = "ytmusic",
        )
        assertEquals(ImportMatchStatus.NOT_FOUND, podcast.status)
        assertEquals(ImportSkipReason.NOT_MUSIC, podcast.reason)
        assertNull(podcast.track)
    }

    @Test
    fun oneWayImportWritesOnlyPlayableTracksThroughPlaylistImportWriter() = runTest {
        val repo = FakePlaylistRepository()
        val items = listOf(
            InnerTubePlaylistImporter.mapToReviewItem(
                InnerTubeParsers.InnerTubePlaylistTrack(
                    position = 0,
                    videoId = "vid_a",
                    title = "First Song",
                    artist = "Artist A",
                    isAvailable = true,
                ),
                sourceId = "ytmusic",
            ),
            InnerTubePlaylistImporter.mapToReviewItem(
                InnerTubeParsers.InnerTubePlaylistTrack(
                    position = 1,
                    videoId = null,
                    title = "Unavailable Song",
                    artist = "Artist B",
                    isAvailable = false,
                ),
                sourceId = "ytmusic",
            ),
            InnerTubePlaylistImporter.mapToReviewItem(
                InnerTubeParsers.InnerTubePlaylistTrack(
                    position = 2,
                    videoId = "vid_c",
                    title = "Third Song",
                    artist = "Artist C",
                    isAvailable = true,
                ),
                sourceId = "ytmusic",
            ),
        )
        val review = PlaylistImportReview(
            source = ImportSource.YOUTUBE_MUSIC_WEB,
            remotePlaylistId = "LM",
            title = "Liked Music",
            items = items,
        )

        val result = PlaylistImportWriter(repo).importNew("Liked Music", review)
        assertTrue(result is SourceResult.Success)
        val summary = (result as SourceResult.Success).value
        assertEquals(2, summary.added)
        assertEquals(1, summary.skipped)
        assertEquals(listOf("vid_a", "vid_c"), repo.storedTracks.map { it.id })
        assertNotNull(repo.remoteInfo)
        assertEquals(ImportSource.YOUTUBE_MUSIC_WEB.name, repo.remoteInfo?.source)
        assertEquals("LM", repo.remoteInfo?.remotePlaylistId)
    }

    private class FakePlaylistRepository : PlaylistRepository {
        val storedTracks = mutableListOf<Track>()
        var remoteInfo: PlaylistRemoteInfo? = null

        override fun playlists(): Flow<List<Playlist>> = flowOf(emptyList())
        override fun playlist(id: Long): Flow<Playlist?> = flowOf(null)
        override fun tracks(playlistId: Long): Flow<List<PlaylistTrack>> = flowOf(emptyList())
        override suspend fun create(name: String): Long = 1L
        override suspend fun rename(id: Long, name: String) = Unit
        override suspend fun delete(id: Long): DeletedPlaylist? = null
        override suspend fun restore(deleted: DeletedPlaylist): Long = 1L
        override suspend fun addTracks(playlistId: Long, tracks: List<Track>): PlaylistAddResult {
            storedTracks += tracks
            return PlaylistAddResult.ADDED
        }
        override suspend fun removeEntry(entryId: Long) = Unit
        override suspend fun moveEntry(playlistId: Long, from: Int, to: Int) = Unit
        override suspend fun createImported(
            name: String,
            remote: PlaylistRemoteInfo,
            tracks: List<Track>,
        ): ImportedPlaylist {
            remoteInfo = remote
            storedTracks.clear()
            storedTracks += tracks
            return ImportedPlaylist(localPlaylistId = 1L, added = tracks.size, skipped = 0)
        }
        override fun remoteInfo(playlistId: Long): Flow<PlaylistRemoteInfo?> = flowOf(remoteInfo)
        override suspend fun resync(
            playlistId: Long,
            remote: PlaylistRemoteInfo,
            tracks: List<Track>,
            mode: ResyncMode,
        ): ImportedPlaylist {
            remoteInfo = remote
            storedTracks.clear()
            storedTracks += tracks
            return ImportedPlaylist(localPlaylistId = playlistId, added = tracks.size, skipped = 0)
        }
    }
}
