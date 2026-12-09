package app.sonvra.core.data.home

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.sonvra.core.data.library.SonvraDatabase
import app.sonvra.core.data.library.SonvraMigrations
import app.sonvra.core.domain.HomeSection
import app.sonvra.core.domain.HomeSectionType
import app.sonvra.core.domain.HomeTrack
import app.sonvra.core.domain.Track
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HomeCacheIsolationTest {

    @Test
    fun migrate8To9MarksExistingRowsPublicAndSupportsAuthenticatedIsolation() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "sonvra-migration-8-9.db"
        context.deleteDatabase(name)

        val v8 = context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null)
        createV8Schema(v8)
        v8.execSQL(
            "INSERT INTO home_cache (id, type, artistName, payloadJson, fetchedAtMs, position) " +
                "VALUES ('discovery:0', 'PUBLIC_DISCOVERY', NULL, '{}', 1000, 200)",
        )
        v8.execSQL("PRAGMA user_version = 8")
        v8.close()

        val db = Room.databaseBuilder(context, SonvraDatabase::class.java, name)
            .addMigrations(SonvraMigrations.MIGRATION_8_9, SonvraMigrations.MIGRATION_9_10)
            .allowMainThreadQueries()
            .build()

        val publicRows = db.homeCacheDao().allByAuthenticated(false)
        assertEquals(1, publicRows.size)
        assertEquals("discovery:0", publicRows.single().id)
        assertFalse(publicRows.single().authenticated)
        assertTrue(db.homeCacheDao().allByAuthenticated(true).isEmpty())

        db.close()
        context.deleteDatabase(name)
    }

    @Test
    fun authenticatedAndPublicCachesStayStrictlyIsolatedAndClearIndependently() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, SonvraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.homeCacheDao()
            val publicShelf = HomeSection(
                id = "discovery:0",
                type = HomeSectionType.PUBLIC_DISCOVERY,
                title = "Trending songs",
                tracks = listOf(HomeTrack(Track(id = "pub-1", title = "Public Song", artist = "Artist A"))),
                isRemote = true,
                isAuthenticated = false,
            )
            val authShelf = HomeSection(
                id = "auth:0",
                type = HomeSectionType.AUTHENTICATED_HOME,
                title = "Quick picks",
                tracks = listOf(HomeTrack(Track(id = "auth-1", title = "Personal Song", artist = "Artist B"))),
                isRemote = true,
                isAuthenticated = true,
            )

            dao.upsertAll(
                listOf(
                    HomeCacheCodec.row(publicShelf, fetchedAtMs = 1_000L, position = 200),
                    HomeCacheCodec.row(authShelf, fetchedAtMs = 2_000L, position = 0),
                ),
            )

            // Signed-out query sees ONLY public rows, never authenticated rows.
            val publicOnly = dao.observeByAuthenticated(false).first().map(HomeCacheCodec::decode)
            assertEquals(1, publicOnly.size)
            assertEquals("Trending songs", publicOnly.single().title)
            assertFalse(publicOnly.single().isAuthenticated)

            // Signed-in query sees authenticated rows with preserved title.
            val authOnly = dao.observeByAuthenticated(true).first().map(HomeCacheCodec::decode)
            assertEquals(1, authOnly.size)
            assertEquals("Quick picks", authOnly.single().title)
            assertTrue(authOnly.single().isAuthenticated)

            // TTL timestamps are tracked independently.
            assertEquals(1_000L, dao.newestAtMs(false))
            assertEquals(2_000L, dao.newestAtMs(true))

            // Sign-out wipes authenticated cache without touching public discovery cache.
            dao.deleteByAuthenticated(true)
            assertTrue(dao.allByAuthenticated(true).isEmpty())
            assertNull(dao.newestAtMs(true))
            assertEquals(1, dao.allByAuthenticated(false).size)
            assertEquals(1_000L, dao.newestAtMs(false))
        } finally {
            db.close()
        }
    }

    private fun createV8Schema(db: android.database.sqlite.SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `library_tracks` (`id` TEXT NOT NULL, " +
                "`mediaId` INTEGER NOT NULL, `title` TEXT NOT NULL, `artist` TEXT NOT NULL, " +
                "`album` TEXT NOT NULL, `albumId` INTEGER NOT NULL, " +
                "`trackNumber` INTEGER NOT NULL, `durationMs` INTEGER NOT NULL, " +
                "`mimeType` TEXT, `artworkUri` TEXT, `dateAddedSeconds` INTEGER NOT NULL, " +
                "`isFavorite` INTEGER NOT NULL, `lastSeenScan` INTEGER NOT NULL, " +
                "PRIMARY KEY(`id`))",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_library_tracks_albumId` ON `library_tracks` (`albumId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_library_tracks_artist` ON `library_tracks` (`artist`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_library_tracks_isFavorite` ON `library_tracks` (`isFavorite`)")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `playlists` (`id` INTEGER PRIMARY KEY " +
                "AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `nameKey` TEXT NOT NULL, " +
                "`createdAtMs` INTEGER NOT NULL, `updatedAtMs` INTEGER NOT NULL, " +
                "`remoteSource` TEXT, `remotePlaylistId` TEXT, " +
                "`lastSyncedAtMs` INTEGER NOT NULL DEFAULT 0)",
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_playlists_nameKey` ON `playlists` (`nameKey`)")
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_playlists_remoteSource_remotePlaylistId` " +
                "ON `playlists` (`remoteSource`, `remotePlaylistId`)",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `playlist_tracks` (`id` INTEGER PRIMARY KEY " +
                "AUTOINCREMENT NOT NULL, `playlistId` INTEGER NOT NULL, " +
                "`sourceId` TEXT NOT NULL, `sourceTrackId` TEXT NOT NULL, " +
                "`title` TEXT NOT NULL, `artist` TEXT NOT NULL, `album` TEXT, " +
                "`durationMs` INTEGER NOT NULL, `artworkUri` TEXT, `mimeType` TEXT, " +
                "`position` INTEGER NOT NULL, `addedAtMs` INTEGER NOT NULL, " +
                "FOREIGN KEY(`playlistId`) REFERENCES `playlists`(`id`) " +
                "ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_playlist_tracks_playlistId` ON `playlist_tracks` (`playlistId`)")
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS " +
                "`index_playlist_tracks_playlistId_sourceId_sourceTrackId` " +
                "ON `playlist_tracks` (`playlistId`, `sourceId`, `sourceTrackId`)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_playlist_tracks_sourceId_sourceTrackId` " +
                "ON `playlist_tracks` (`sourceId`, `sourceTrackId`)",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `track_play_stats` (`sourceId` TEXT NOT NULL, " +
                "`sourceTrackId` TEXT NOT NULL, `playCount` INTEGER NOT NULL, " +
                "`lastPlayedAtMs` INTEGER NOT NULL, `title` TEXT NOT NULL, " +
                "`artist` TEXT NOT NULL, `album` TEXT, `durationMs` INTEGER NOT NULL, " +
                "`artworkUri` TEXT, `mimeType` TEXT, " +
                "PRIMARY KEY(`sourceId`, `sourceTrackId`))",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `lyrics_cache` (`sourceId` TEXT NOT NULL, " +
                "`sourceTrackId` TEXT NOT NULL, `title` TEXT NOT NULL, " +
                "`artist` TEXT NOT NULL, `albumName` TEXT, `durationMs` INTEGER NOT NULL, " +
                "`providerId` TEXT NOT NULL, `instrumental` INTEGER NOT NULL, " +
                "`plainText` TEXT, `syncedLinesJson` TEXT, `fetchedAtMs` INTEGER NOT NULL, " +
                "`lastAccessedAtMs` INTEGER NOT NULL, " +
                "PRIMARY KEY(`sourceId`, `sourceTrackId`))",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `sources` (`id` TEXT NOT NULL, `type` TEXT NOT NULL, " +
                "`displayName` TEXT NOT NULL, `serverUrl` TEXT NOT NULL, " +
                "`username` TEXT NOT NULL, `enabled` INTEGER NOT NULL, " +
                "`priority` INTEGER NOT NULL, `allowSelfSigned` INTEGER NOT NULL, " +
                "`allowCleartext` INTEGER NOT NULL, `certificatePin` TEXT, " +
                "`healthStatus` TEXT NOT NULL, `healthDetail` TEXT, " +
                "`lastCheckedAtMs` INTEGER NOT NULL, `createdAtMs` INTEGER NOT NULL, " +
                "PRIMARY KEY(`id`))",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_sources_priority` ON `sources` (`priority`)")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `source_tracks` (`sourceId` TEXT NOT NULL, " +
                "`sourceTrackId` TEXT NOT NULL, `title` TEXT NOT NULL, " +
                "`artist` TEXT NOT NULL, `album` TEXT, `albumId` TEXT, " +
                "`durationMs` INTEGER NOT NULL, `artworkUri` TEXT, `mimeType` TEXT, " +
                "`isFavorite` INTEGER NOT NULL, `lastSyncedAtMs` INTEGER NOT NULL, " +
                "PRIMARY KEY(`sourceId`, `sourceTrackId`))",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_source_tracks_sourceId` ON `source_tracks` (`sourceId`)")
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_source_tracks_lastSyncedAtMs` " +
                "ON `source_tracks` (`lastSyncedAtMs`)",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `home_cache` (`id` TEXT NOT NULL, `type` TEXT NOT NULL, " +
                "`artistName` TEXT, `payloadJson` TEXT NOT NULL, " +
                "`fetchedAtMs` INTEGER NOT NULL, `position` INTEGER NOT NULL, " +
                "PRIMARY KEY(`id`))",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `downloads` (" +
                "`sourceId` TEXT NOT NULL, `sourceTrackId` TEXT NOT NULL, " +
                "`title` TEXT NOT NULL, `artist` TEXT NOT NULL, `album` TEXT, " +
                "`albumId` TEXT, `durationMs` INTEGER NOT NULL, `artworkUri` TEXT, " +
                "`artworkPath` TEXT, `filePath` TEXT, `partPath` TEXT, `mimeType` TEXT, " +
                "`codec` TEXT, `container` TEXT, `bitrateKbps` INTEGER, " +
                "`sampleRateHz` INTEGER, `bitDepth` INTEGER, `lossless` INTEGER NOT NULL, " +
                "`transcoded` INTEGER NOT NULL, `quality` TEXT NOT NULL, " +
                "`sizeBytes` INTEGER NOT NULL, `bytesDone` INTEGER NOT NULL, " +
                "`bytesTotal` INTEGER NOT NULL, `status` TEXT NOT NULL, `failure` TEXT, " +
                "`failureDetail` TEXT, `attempts` INTEGER NOT NULL, `sourceName` TEXT, " +
                "`createdAtMs` INTEGER NOT NULL, `updatedAtMs` INTEGER NOT NULL, " +
                "`completedAtMs` INTEGER NOT NULL, " +
                "PRIMARY KEY(`sourceId`, `sourceTrackId`))",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_downloads_status` ON `downloads` (`status`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_downloads_completedAtMs` ON `downloads` (`completedAtMs`)")
    }
}
