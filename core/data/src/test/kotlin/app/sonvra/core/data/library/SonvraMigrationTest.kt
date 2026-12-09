package app.sonvra.core.data.library

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.sonvra.core.data.download.DownloadEntity
import app.sonvra.core.data.source.SourceEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Opens a real v1 database file, then opens it with Room v2 so the shipped
 * migration runs and Room validates the resulting schema itself. Building the
 * v1 file by hand avoids depending on the test helper's driver internals.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SonvraMigrationTest {

    @Test
    fun migrate1To2KeepsLibraryRowsAndAddsPlaylistTables() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "sonvra-migration-1-2.db"
        context.deleteDatabase(name)

        val v1 = context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null)
        v1.execSQL(
            "CREATE TABLE IF NOT EXISTS `library_tracks` (" +
                "`id` TEXT NOT NULL, `mediaId` INTEGER NOT NULL, `title` TEXT NOT NULL, " +
                "`artist` TEXT NOT NULL, `album` TEXT NOT NULL, `albumId` INTEGER NOT NULL, " +
                "`trackNumber` INTEGER NOT NULL, `durationMs` INTEGER NOT NULL, " +
                "`mimeType` TEXT, `artworkUri` TEXT, `dateAddedSeconds` INTEGER NOT NULL, " +
                "`isFavorite` INTEGER NOT NULL, `lastSeenScan` INTEGER NOT NULL, " +
                "PRIMARY KEY(`id`))",
        )
        v1.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_library_tracks_albumId` " +
                "ON `library_tracks` (`albumId`)",
        )
        v1.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_library_tracks_artist` " +
                "ON `library_tracks` (`artist`)",
        )
        v1.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_library_tracks_isFavorite` " +
                "ON `library_tracks` (`isFavorite`)",
        )
        v1.execSQL(
            "CREATE TABLE IF NOT EXISTS room_master_table " +
                "(id INTEGER PRIMARY KEY, identity_hash TEXT)",
        )
        v1.execSQL(
            "INSERT OR REPLACE INTO room_master_table (id, identity_hash) " +
                "VALUES (42, '514e1cac80065b7adf2a34f748ff4093')",
        )
        v1.execSQL(
            "INSERT INTO library_tracks (" +
                "id, mediaId, title, artist, album, albumId, trackNumber, durationMs, " +
                "mimeType, artworkUri, dateAddedSeconds, isFavorite, lastSeenScan" +
                ") VALUES ('content://media/1', 1, 'Kept', 'Artist', 'Album', 7, 1, " +
                "3000, 'audio/mpeg', NULL, 99, 1, 5)",
        )
        v1.execSQL("PRAGMA user_version = 1")
        v1.close()

        val db = Room.databaseBuilder(context, SonvraDatabase::class.java, name)
            .addMigrations(
                SonvraMigrations.MIGRATION_1_2,
                SonvraMigrations.MIGRATION_2_3,
                SonvraMigrations.MIGRATION_3_4,
                SonvraMigrations.MIGRATION_4_5,
                SonvraMigrations.MIGRATION_5_6,
                SonvraMigrations.MIGRATION_6_7,
                SonvraMigrations.MIGRATION_7_8,
                SonvraMigrations.MIGRATION_8_9,
                SonvraMigrations.MIGRATION_9_10,
            )
            .allowMainThreadQueries()
            .build()

        val kept = db.libraryDao().trackById("content://media/1")
        assertNotNull(kept)
        assertEquals("Kept", kept?.title)
        assertTrue(kept?.isFavorite == true)

        val playlistId = db.playlistDao().insertPlaylist(
            PlaylistEntity(
                name = "Mix",
                nameKey = "mix",
                createdAtMs = 10L,
                updatedAtMs = 10L,
            ),
        )
        db.playlistDao().insertEntries(
            listOf(
                PlaylistTrackEntity(
                    playlistId = playlistId,
                    sourceId = "local",
                    sourceTrackId = "content://media/1",
                    title = "Kept",
                    artist = "Artist",
                    album = "Album",
                    durationMs = 3_000L,
                    artworkUri = null,
                    mimeType = "audio/mpeg",
                    position = 0,
                    addedAtMs = 10L,
                ),
            ),
        )
        db.trackPlayDao().upsert(
            TrackPlayEntity(
                sourceId = "local",
                sourceTrackId = "content://media/1",
                playCount = 3,
                lastPlayedAtMs = 20L,
            ),
        )

        assertEquals(1, db.playlistDao().entriesOnce(playlistId).size)
        assertEquals(3, db.trackPlayDao().stats("local", "content://media/1")?.playCount)

        db.lyricsCacheDao().put(
            LyricsCacheEntity(
                sourceId = "local",
                sourceTrackId = "content://media/1",
                title = "Kept",
                artist = "Artist",
                albumName = "Album",
                durationMs = 3_000L,
                providerId = "lrclib",
                instrumental = false,
                plainText = "words",
                syncedLinesJson = null,
                fetchedAtMs = 30L,
                lastAccessedAtMs = 30L,
            ),
        )
        assertEquals("words", db.lyricsCacheDao().find("local", "content://media/1")?.plainText)

        db.close()
        context.deleteDatabase(name)
    }

    @Test
    fun migrate3To4KeepsEverythingAndAddsSources() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "sonvra-migration-3-4.db"
        context.deleteDatabase(name)

        val v3 = context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null)
        v3.execSQL(
            "CREATE TABLE IF NOT EXISTS `library_tracks` (`id` TEXT NOT NULL, " +
                "`mediaId` INTEGER NOT NULL, `title` TEXT NOT NULL, `artist` TEXT NOT NULL, " +
                "`album` TEXT NOT NULL, `albumId` INTEGER NOT NULL, " +
                "`trackNumber` INTEGER NOT NULL, `durationMs` INTEGER NOT NULL, " +
                "`mimeType` TEXT, `artworkUri` TEXT, `dateAddedSeconds` INTEGER NOT NULL, " +
                "`isFavorite` INTEGER NOT NULL, `lastSeenScan` INTEGER NOT NULL, " +
                "PRIMARY KEY(`id`))",
        )
        v3.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_library_tracks_albumId` " +
                "ON `library_tracks` (`albumId`)",
        )
        v3.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_library_tracks_artist` " +
                "ON `library_tracks` (`artist`)",
        )
        v3.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_library_tracks_isFavorite` " +
                "ON `library_tracks` (`isFavorite`)",
        )
        v3.execSQL(
            "CREATE TABLE IF NOT EXISTS `playlists` (`id` INTEGER PRIMARY KEY " +
                "AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `nameKey` TEXT NOT NULL, " +
                "`createdAtMs` INTEGER NOT NULL, `updatedAtMs` INTEGER NOT NULL)",
        )
        v3.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_playlists_nameKey` " +
                "ON `playlists` (`nameKey`)",
        )
        v3.execSQL(
            "CREATE TABLE IF NOT EXISTS `playlist_tracks` (`id` INTEGER PRIMARY KEY " +
                "AUTOINCREMENT NOT NULL, `playlistId` INTEGER NOT NULL, " +
                "`sourceId` TEXT NOT NULL, `sourceTrackId` TEXT NOT NULL, " +
                "`title` TEXT NOT NULL, `artist` TEXT NOT NULL, `album` TEXT, " +
                "`durationMs` INTEGER NOT NULL, `artworkUri` TEXT, `mimeType` TEXT, " +
                "`position` INTEGER NOT NULL, `addedAtMs` INTEGER NOT NULL, " +
                "FOREIGN KEY(`playlistId`) REFERENCES `playlists`(`id`) " +
                "ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
        v3.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_playlist_tracks_playlistId` " +
                "ON `playlist_tracks` (`playlistId`)",
        )
        v3.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS " +
                "`index_playlist_tracks_playlistId_sourceId_sourceTrackId` " +
                "ON `playlist_tracks` (`playlistId`, `sourceId`, `sourceTrackId`)",
        )
        v3.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_playlist_tracks_sourceId_sourceTrackId` " +
                "ON `playlist_tracks` (`sourceId`, `sourceTrackId`)",
        )
        v3.execSQL(
            "CREATE TABLE IF NOT EXISTS `track_play_stats` (`sourceId` TEXT NOT NULL, " +
                "`sourceTrackId` TEXT NOT NULL, `playCount` INTEGER NOT NULL, " +
                "`lastPlayedAtMs` INTEGER NOT NULL, PRIMARY KEY(`sourceId`, `sourceTrackId`))",
        )
        v3.execSQL(
            "CREATE TABLE IF NOT EXISTS `lyrics_cache` (`sourceId` TEXT NOT NULL, " +
                "`sourceTrackId` TEXT NOT NULL, `title` TEXT NOT NULL, " +
                "`artist` TEXT NOT NULL, `albumName` TEXT, `durationMs` INTEGER NOT NULL, " +
                "`providerId` TEXT NOT NULL, `instrumental` INTEGER NOT NULL, " +
                "`plainText` TEXT, `syncedLinesJson` TEXT, `fetchedAtMs` INTEGER NOT NULL, " +
                "`lastAccessedAtMs` INTEGER NOT NULL, " +
                "PRIMARY KEY(`sourceId`, `sourceTrackId`))",
        )
        v3.execSQL(
            "INSERT INTO library_tracks (" +
                "id, mediaId, title, artist, album, albumId, trackNumber, durationMs, " +
                "mimeType, artworkUri, dateAddedSeconds, isFavorite, lastSeenScan" +
                ") VALUES ('content://media/9', 9, 'Old Favorite', 'Artist', 'Album', 9, 1, " +
                "1000, 'audio/flac', NULL, 5, 1, 3)",
        )
        v3.execSQL(
            "INSERT INTO playlists (id, name, nameKey, createdAtMs, updatedAtMs) " +
                "VALUES (4, 'Road', 'road', 1, 1)",
        )
        v3.execSQL(
            "INSERT INTO playlist_tracks (" +
                "id, playlistId, sourceId, sourceTrackId, title, artist, album, durationMs, " +
                "artworkUri, mimeType, position, addedAtMs" +
                ") VALUES (1, 4, 'local', 'content://media/9', 'Old Favorite', 'Artist', " +
                "'Album', 1000, NULL, 'audio/flac', 0, 1)",
        )
        v3.execSQL(
            "INSERT INTO track_play_stats (sourceId, sourceTrackId, playCount, lastPlayedAtMs) " +
                "VALUES ('local', 'content://media/9', 7, 99)",
        )
        v3.execSQL(
            "INSERT INTO lyrics_cache (" +
                "sourceId, sourceTrackId, title, artist, albumName, durationMs, providerId, " +
                "instrumental, plainText, syncedLinesJson, fetchedAtMs, lastAccessedAtMs" +
                ") VALUES ('local', 'content://media/9', 'Old Favorite', 'Artist', 'Album', " +
                "1000, 'lrclib', 0, 'kept words', NULL, 1, 1)",
        )
        v3.execSQL("PRAGMA user_version = 3")
        v3.close()

        val db = Room.databaseBuilder(context, SonvraDatabase::class.java, name)
            .addMigrations(
                SonvraMigrations.MIGRATION_3_4,
                SonvraMigrations.MIGRATION_4_5,
                SonvraMigrations.MIGRATION_5_6,
                SonvraMigrations.MIGRATION_6_7,
                SonvraMigrations.MIGRATION_7_8,
                SonvraMigrations.MIGRATION_8_9,
                SonvraMigrations.MIGRATION_9_10,
            )
            .allowMainThreadQueries()
            .build()

        val kept = db.libraryDao().trackById("content://media/9")
        assertNotNull(kept)
        assertTrue(kept?.isFavorite == true)
        assertEquals(1, db.playlistDao().entriesOnce(4).size)
        assertEquals(7, db.trackPlayDao().stats("local", "content://media/9")?.playCount)
        assertEquals(
            "kept words",
            db.lyricsCacheDao().find("local", "content://media/9")?.plainText,
        )

        db.sourceDao().upsert(
            SourceEntity(
                id = "source-a",
                type = "SUBSONIC",
                displayName = "Home",
                serverUrl = "https://music.example.com",
                username = "me",
                enabled = true,
                priority = 0,
                allowSelfSigned = false,
                allowCleartext = false,
                certificatePin = null,
                healthStatus = "ok",
                healthDetail = null,
                lastCheckedAtMs = 0L,
                createdAtMs = 0L,
            ),
        )
        assertEquals("Home", db.sourceDao().byId("source-a")?.displayName)

        db.close()
        context.deleteDatabase(name)
    }

    /**
     * v7 adds the downloads table. Everything a user already has — favourites,
     * history, playlists, lyrics, configured sources and the cached home feed —
     * must come through the migration untouched.
     */
    @Test
    fun migrate6To7KeepsUserDataAndAddsDownloads() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "sonvra-migration-6-7.db"
        context.deleteDatabase(name)

        val v6 = context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null)
        v6.execSQL(
            "CREATE TABLE IF NOT EXISTS `library_tracks` (`id` TEXT NOT NULL, " +
                "`mediaId` INTEGER NOT NULL, `title` TEXT NOT NULL, `artist` TEXT NOT NULL, " +
                "`album` TEXT NOT NULL, `albumId` INTEGER NOT NULL, " +
                "`trackNumber` INTEGER NOT NULL, `durationMs` INTEGER NOT NULL, " +
                "`mimeType` TEXT, `artworkUri` TEXT, `dateAddedSeconds` INTEGER NOT NULL, " +
                "`isFavorite` INTEGER NOT NULL, `lastSeenScan` INTEGER NOT NULL, " +
                "PRIMARY KEY(`id`))",
        )
        v6.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_library_tracks_albumId` " +
                "ON `library_tracks` (`albumId`)",
        )
        v6.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_library_tracks_artist` " +
                "ON `library_tracks` (`artist`)",
        )
        v6.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_library_tracks_isFavorite` " +
                "ON `library_tracks` (`isFavorite`)",
        )
        v6.execSQL(
            "CREATE TABLE IF NOT EXISTS `playlists` (`id` INTEGER PRIMARY KEY " +
                "AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `nameKey` TEXT NOT NULL, " +
                "`createdAtMs` INTEGER NOT NULL, `updatedAtMs` INTEGER NOT NULL)",
        )
        v6.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_playlists_nameKey` " +
                "ON `playlists` (`nameKey`)",
        )
        v6.execSQL(
            "CREATE TABLE IF NOT EXISTS `playlist_tracks` (`id` INTEGER PRIMARY KEY " +
                "AUTOINCREMENT NOT NULL, `playlistId` INTEGER NOT NULL, " +
                "`sourceId` TEXT NOT NULL, `sourceTrackId` TEXT NOT NULL, " +
                "`title` TEXT NOT NULL, `artist` TEXT NOT NULL, `album` TEXT, " +
                "`durationMs` INTEGER NOT NULL, `artworkUri` TEXT, `mimeType` TEXT, " +
                "`position` INTEGER NOT NULL, `addedAtMs` INTEGER NOT NULL, " +
                "FOREIGN KEY(`playlistId`) REFERENCES `playlists`(`id`) " +
                "ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
        v6.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_playlist_tracks_playlistId` " +
                "ON `playlist_tracks` (`playlistId`)",
        )
        v6.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS " +
                "`index_playlist_tracks_playlistId_sourceId_sourceTrackId` " +
                "ON `playlist_tracks` (`playlistId`, `sourceId`, `sourceTrackId`)",
        )
        v6.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_playlist_tracks_sourceId_sourceTrackId` " +
                "ON `playlist_tracks` (`sourceId`, `sourceTrackId`)",
        )
        v6.execSQL(
            "CREATE TABLE IF NOT EXISTS `track_play_stats` (`sourceId` TEXT NOT NULL, " +
                "`sourceTrackId` TEXT NOT NULL, `playCount` INTEGER NOT NULL, " +
                "`lastPlayedAtMs` INTEGER NOT NULL, `title` TEXT NOT NULL, " +
                "`artist` TEXT NOT NULL, `album` TEXT, `durationMs` INTEGER NOT NULL, " +
                "`artworkUri` TEXT, `mimeType` TEXT, " +
                "PRIMARY KEY(`sourceId`, `sourceTrackId`))",
        )
        v6.execSQL(
            "CREATE TABLE IF NOT EXISTS `lyrics_cache` (`sourceId` TEXT NOT NULL, " +
                "`sourceTrackId` TEXT NOT NULL, `title` TEXT NOT NULL, " +
                "`artist` TEXT NOT NULL, `albumName` TEXT, `durationMs` INTEGER NOT NULL, " +
                "`providerId` TEXT NOT NULL, `instrumental` INTEGER NOT NULL, " +
                "`plainText` TEXT, `syncedLinesJson` TEXT, `fetchedAtMs` INTEGER NOT NULL, " +
                "`lastAccessedAtMs` INTEGER NOT NULL, " +
                "PRIMARY KEY(`sourceId`, `sourceTrackId`))",
        )
        v6.execSQL(
            "CREATE TABLE IF NOT EXISTS `sources` (`id` TEXT NOT NULL, `type` TEXT NOT NULL, " +
                "`displayName` TEXT NOT NULL, `serverUrl` TEXT NOT NULL, " +
                "`username` TEXT NOT NULL, `enabled` INTEGER NOT NULL, " +
                "`priority` INTEGER NOT NULL, `allowSelfSigned` INTEGER NOT NULL, " +
                "`allowCleartext` INTEGER NOT NULL, `certificatePin` TEXT, " +
                "`healthStatus` TEXT NOT NULL, `healthDetail` TEXT, " +
                "`lastCheckedAtMs` INTEGER NOT NULL, `createdAtMs` INTEGER NOT NULL, " +
                "PRIMARY KEY(`id`))",
        )
        v6.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_sources_priority` ON `sources` (`priority`)",
        )
        v6.execSQL(
            "CREATE TABLE IF NOT EXISTS `source_tracks` (`sourceId` TEXT NOT NULL, " +
                "`sourceTrackId` TEXT NOT NULL, `title` TEXT NOT NULL, " +
                "`artist` TEXT NOT NULL, `album` TEXT, `albumId` TEXT, " +
                "`durationMs` INTEGER NOT NULL, `artworkUri` TEXT, `mimeType` TEXT, " +
                "`isFavorite` INTEGER NOT NULL, `lastSyncedAtMs` INTEGER NOT NULL, " +
                "PRIMARY KEY(`sourceId`, `sourceTrackId`))",
        )
        v6.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_source_tracks_sourceId` " +
                "ON `source_tracks` (`sourceId`)",
        )
        v6.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_source_tracks_lastSyncedAtMs` " +
                "ON `source_tracks` (`lastSyncedAtMs`)",
        )
        v6.execSQL(
            "CREATE TABLE IF NOT EXISTS `home_cache` (`id` TEXT NOT NULL, `type` TEXT NOT NULL, " +
                "`artistName` TEXT, `payloadJson` TEXT NOT NULL, " +
                "`fetchedAtMs` INTEGER NOT NULL, `position` INTEGER NOT NULL, " +
                "PRIMARY KEY(`id`))",
        )

        v6.execSQL(
            "INSERT INTO library_tracks (id, mediaId, title, artist, album, albumId, " +
                "trackNumber, durationMs, mimeType, artworkUri, dateAddedSeconds, " +
                "isFavorite, lastSeenScan) VALUES ('content://media/7', 7, 'Local Song', " +
                "'Artist', 'Album', 7, 1, 2000, 'audio/flac', NULL, 4, 1, 2)",
        )
        v6.execSQL(
            "INSERT INTO playlists (id, name, nameKey, createdAtMs, updatedAtMs) " +
                "VALUES (2, 'Winter', 'winter', 5, 5)",
        )
        v6.execSQL(
            "INSERT INTO playlist_tracks (id, playlistId, sourceId, sourceTrackId, title, " +
                "artist, album, durationMs, artworkUri, mimeType, position, addedAtMs) " +
                "VALUES (1, 2, 'source-a', 'track-1', 'Remote Song', 'Artist', 'Album', " +
                "2000, NULL, 'audio/flac', 0, 5)",
        )
        v6.execSQL(
            "INSERT INTO track_play_stats (sourceId, sourceTrackId, playCount, lastPlayedAtMs, " +
                "title, artist, album, durationMs, artworkUri, mimeType) " +
                "VALUES ('source-a', 'track-1', 11, 77, 'Remote Song', 'Artist', 'Album', " +
                "2000, NULL, 'audio/flac')",
        )
        v6.execSQL(
            "INSERT INTO lyrics_cache (sourceId, sourceTrackId, title, artist, albumName, " +
                "durationMs, providerId, instrumental, plainText, syncedLinesJson, " +
                "fetchedAtMs, lastAccessedAtMs) VALUES ('source-a', 'track-1', 'Remote Song', " +
                "'Artist', 'Album', 2000, 'lrclib', 0, 'la la', NULL, 8, 8)",
        )
        v6.execSQL(
            "INSERT INTO sources (id, type, displayName, serverUrl, username, enabled, " +
                "priority, allowSelfSigned, allowCleartext, certificatePin, healthStatus, " +
                "healthDetail, lastCheckedAtMs, createdAtMs) VALUES ('source-a', 'SUBSONIC', " +
                "'Home', 'https://music.example.com', 'me', 1, 0, 0, 0, NULL, 'ok', NULL, 9, 9)",
        )
        v6.execSQL(
            "INSERT INTO source_tracks (sourceId, sourceTrackId, title, artist, album, " +
                "albumId, durationMs, artworkUri, mimeType, isFavorite, lastSyncedAtMs) " +
                "VALUES ('source-a', 'track-1', 'Remote Song', 'Artist', 'Album', 'album-1', " +
                "2000, NULL, 'audio/flac', 1, 9)",
        )
        v6.execSQL(
            "INSERT INTO home_cache (id, type, artistName, payloadJson, fetchedAtMs, position) " +
                "VALUES ('row-1', 'ALBUM', 'Artist', '{}', 9, 0)",
        )
        v6.execSQL("PRAGMA user_version = 6")
        v6.close()

        val db = Room.databaseBuilder(context, SonvraDatabase::class.java, name)
            .addMigrations(
                SonvraMigrations.MIGRATION_1_2,
                SonvraMigrations.MIGRATION_2_3,
                SonvraMigrations.MIGRATION_3_4,
                SonvraMigrations.MIGRATION_4_5,
                SonvraMigrations.MIGRATION_5_6,
                SonvraMigrations.MIGRATION_6_7,
                SonvraMigrations.MIGRATION_7_8,
                SonvraMigrations.MIGRATION_8_9,
                SonvraMigrations.MIGRATION_9_10,
            )
            .allowMainThreadQueries()
            .build()

        // Room validates the migrated schema on open; these reads prove the rows.
        assertEquals("Local Song", db.libraryDao().trackById("content://media/7")?.title)
        assertTrue(db.libraryDao().trackById("content://media/7")?.isFavorite == true)
        assertEquals(1, db.playlistDao().entriesOnce(2).size)
        assertEquals(11, db.trackPlayDao().stats("source-a", "track-1")?.playCount)
        assertEquals("la la", db.lyricsCacheDao().find("source-a", "track-1")?.plainText)
        assertEquals("https://music.example.com", db.sourceDao().byId("source-a")?.serverUrl)
        assertEquals(1, db.sourceTrackDao().countForSource("source-a"))
        assertEquals(1, db.homeCacheDao().all().size)

        // The new table is present and usable.
        assertNull(db.downloadDao().find("source-a", "track-1"))
        db.downloadDao().upsert(
            DownloadEntity(
                sourceId = "source-a",
                sourceTrackId = "track-1",
                title = "Remote Song",
                artist = "Artist",
                album = "Album",
                albumId = "album-1",
                durationMs = 2_000L,
                artworkUri = null,
                artworkPath = null,
                filePath = null,
                partPath = "/tmp/x.part",
                mimeType = "audio/flac",
                codec = null,
                container = null,
                bitrateKbps = 900,
                sampleRateHz = 44_100,
                bitDepth = 16,
                lossless = true,
                transcoded = false,
                quality = "LOSSLESS",
                sizeBytes = 0L,
                bytesDone = 0L,
                bytesTotal = 0L,
                status = "QUEUED",
                failure = null,
                failureDetail = null,
                attempts = 0,
                sourceName = "Home",
                createdAtMs = 10L,
                updatedAtMs = 10L,
                completedAtMs = 0L,
            ),
        )
        assertEquals("QUEUED", db.downloadDao().find("source-a", "track-1")?.status)
        assertEquals(1, db.downloadDao().resumable().size)

        // The tables that existed before the migration still hold their data.
        assertEquals(1, db.libraryDao().trackById("content://media/7")?.let { 1 } ?: 0)

        db.close()
        context.deleteDatabase(name)
    }

    /**
     * v8 adds remote-origin columns to `playlists`. Downloads, favourites,
     * history, lyrics and configured sources from v7 must survive, and existing
     * playlists must stay local (no remote id, zero sync time).
     */
    @Test
    fun migrate7To8KeepsDownloadsAndLeavesExistingPlaylistsLocal() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "sonvra-migration-7-8.db"
        context.deleteDatabase(name)

        val v7 = context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null)
        v7.execSQL(
            "CREATE TABLE IF NOT EXISTS `library_tracks` (`id` TEXT NOT NULL, " +
                "`mediaId` INTEGER NOT NULL, `title` TEXT NOT NULL, `artist` TEXT NOT NULL, " +
                "`album` TEXT NOT NULL, `albumId` INTEGER NOT NULL, " +
                "`trackNumber` INTEGER NOT NULL, `durationMs` INTEGER NOT NULL, " +
                "`mimeType` TEXT, `artworkUri` TEXT, `dateAddedSeconds` INTEGER NOT NULL, " +
                "`isFavorite` INTEGER NOT NULL, `lastSeenScan` INTEGER NOT NULL, " +
                "PRIMARY KEY(`id`))",
        )
        v7.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_library_tracks_albumId` " +
                "ON `library_tracks` (`albumId`)",
        )
        v7.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_library_tracks_artist` " +
                "ON `library_tracks` (`artist`)",
        )
        v7.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_library_tracks_isFavorite` " +
                "ON `library_tracks` (`isFavorite`)",
        )
        v7.execSQL(
            "CREATE TABLE IF NOT EXISTS `playlists` (`id` INTEGER PRIMARY KEY " +
                "AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `nameKey` TEXT NOT NULL, " +
                "`createdAtMs` INTEGER NOT NULL, `updatedAtMs` INTEGER NOT NULL)",
        )
        v7.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_playlists_nameKey` " +
                "ON `playlists` (`nameKey`)",
        )
        v7.execSQL(
            "CREATE TABLE IF NOT EXISTS `playlist_tracks` (`id` INTEGER PRIMARY KEY " +
                "AUTOINCREMENT NOT NULL, `playlistId` INTEGER NOT NULL, " +
                "`sourceId` TEXT NOT NULL, `sourceTrackId` TEXT NOT NULL, " +
                "`title` TEXT NOT NULL, `artist` TEXT NOT NULL, `album` TEXT, " +
                "`durationMs` INTEGER NOT NULL, `artworkUri` TEXT, `mimeType` TEXT, " +
                "`position` INTEGER NOT NULL, `addedAtMs` INTEGER NOT NULL, " +
                "FOREIGN KEY(`playlistId`) REFERENCES `playlists`(`id`) " +
                "ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
        v7.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_playlist_tracks_playlistId` " +
                "ON `playlist_tracks` (`playlistId`)",
        )
        v7.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS " +
                "`index_playlist_tracks_playlistId_sourceId_sourceTrackId` " +
                "ON `playlist_tracks` (`playlistId`, `sourceId`, `sourceTrackId`)",
        )
        v7.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_playlist_tracks_sourceId_sourceTrackId` " +
                "ON `playlist_tracks` (`sourceId`, `sourceTrackId`)",
        )
        v7.execSQL(
            "CREATE TABLE IF NOT EXISTS `track_play_stats` (`sourceId` TEXT NOT NULL, " +
                "`sourceTrackId` TEXT NOT NULL, `playCount` INTEGER NOT NULL, " +
                "`lastPlayedAtMs` INTEGER NOT NULL, `title` TEXT NOT NULL, " +
                "`artist` TEXT NOT NULL, `album` TEXT, `durationMs` INTEGER NOT NULL, " +
                "`artworkUri` TEXT, `mimeType` TEXT, " +
                "PRIMARY KEY(`sourceId`, `sourceTrackId`))",
        )
        v7.execSQL(
            "CREATE TABLE IF NOT EXISTS `lyrics_cache` (`sourceId` TEXT NOT NULL, " +
                "`sourceTrackId` TEXT NOT NULL, `title` TEXT NOT NULL, " +
                "`artist` TEXT NOT NULL, `albumName` TEXT, `durationMs` INTEGER NOT NULL, " +
                "`providerId` TEXT NOT NULL, `instrumental` INTEGER NOT NULL, " +
                "`plainText` TEXT, `syncedLinesJson` TEXT, `fetchedAtMs` INTEGER NOT NULL, " +
                "`lastAccessedAtMs` INTEGER NOT NULL, " +
                "PRIMARY KEY(`sourceId`, `sourceTrackId`))",
        )
        v7.execSQL(
            "CREATE TABLE IF NOT EXISTS `sources` (`id` TEXT NOT NULL, `type` TEXT NOT NULL, " +
                "`displayName` TEXT NOT NULL, `serverUrl` TEXT NOT NULL, " +
                "`username` TEXT NOT NULL, `enabled` INTEGER NOT NULL, " +
                "`priority` INTEGER NOT NULL, `allowSelfSigned` INTEGER NOT NULL, " +
                "`allowCleartext` INTEGER NOT NULL, `certificatePin` TEXT, " +
                "`healthStatus` TEXT NOT NULL, `healthDetail` TEXT, " +
                "`lastCheckedAtMs` INTEGER NOT NULL, `createdAtMs` INTEGER NOT NULL, " +
                "PRIMARY KEY(`id`))",
        )
        v7.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_sources_priority` ON `sources` (`priority`)",
        )
        v7.execSQL(
            "CREATE TABLE IF NOT EXISTS `source_tracks` (`sourceId` TEXT NOT NULL, " +
                "`sourceTrackId` TEXT NOT NULL, `title` TEXT NOT NULL, " +
                "`artist` TEXT NOT NULL, `album` TEXT, `albumId` TEXT, " +
                "`durationMs` INTEGER NOT NULL, `artworkUri` TEXT, `mimeType` TEXT, " +
                "`isFavorite` INTEGER NOT NULL, `lastSyncedAtMs` INTEGER NOT NULL, " +
                "PRIMARY KEY(`sourceId`, `sourceTrackId`))",
        )
        v7.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_source_tracks_sourceId` " +
                "ON `source_tracks` (`sourceId`)",
        )
        v7.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_source_tracks_lastSyncedAtMs` " +
                "ON `source_tracks` (`lastSyncedAtMs`)",
        )
        v7.execSQL(
            "CREATE TABLE IF NOT EXISTS `home_cache` (`id` TEXT NOT NULL, `type` TEXT NOT NULL, " +
                "`artistName` TEXT, `payloadJson` TEXT NOT NULL, " +
                "`fetchedAtMs` INTEGER NOT NULL, `position` INTEGER NOT NULL, " +
                "PRIMARY KEY(`id`))",
        )
        v7.execSQL(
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
        v7.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_downloads_status` ON `downloads` (`status`)",
        )
        v7.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_downloads_completedAtMs` " +
                "ON `downloads` (`completedAtMs`)",
        )

        v7.execSQL(
            "INSERT INTO library_tracks (id, mediaId, title, artist, album, albumId, " +
                "trackNumber, durationMs, mimeType, artworkUri, dateAddedSeconds, " +
                "isFavorite, lastSeenScan) VALUES ('content://media/8', 8, 'Local Song', " +
                "'Artist', 'Album', 8, 1, 2000, 'audio/flac', NULL, 4, 1, 2)",
        )
        v7.execSQL(
            "INSERT INTO playlists (id, name, nameKey, createdAtMs, updatedAtMs) " +
                "VALUES (3, 'Winter', 'winter', 5, 5)",
        )
        v7.execSQL(
            "INSERT INTO playlist_tracks (id, playlistId, sourceId, sourceTrackId, title, " +
                "artist, album, durationMs, artworkUri, mimeType, position, addedAtMs) " +
                "VALUES (1, 3, 'source-a', 'track-1', 'Remote Song', 'Artist', 'Album', " +
                "2000, NULL, 'audio/flac', 0, 5)",
        )
        v7.execSQL(
            "INSERT INTO downloads (sourceId, sourceTrackId, title, artist, album, albumId, " +
                "durationMs, artworkUri, artworkPath, filePath, partPath, mimeType, codec, " +
                "container, bitrateKbps, sampleRateHz, bitDepth, lossless, transcoded, " +
                "quality, sizeBytes, bytesDone, bytesTotal, status, failure, failureDetail, " +
                "attempts, sourceName, createdAtMs, updatedAtMs, completedAtMs) " +
                "VALUES ('source-a', 'track-1', 'Remote Song', 'Artist', 'Album', 'album-1', " +
                "2000, NULL, NULL, '/music/track-1.flac', NULL, 'audio/flac', 'flac', 'flac', " +
                "900, 44100, 16, 1, 0, 'LOSSLESS', 1234, 1234, 1234, 'COMPLETED', NULL, " +
                "NULL, 0, 'Home', 10, 10, 10)",
        )
        v7.execSQL("PRAGMA user_version = 7")
        v7.close()

        val db = Room.databaseBuilder(context, SonvraDatabase::class.java, name)
            .addMigrations(
                SonvraMigrations.MIGRATION_1_2,
                SonvraMigrations.MIGRATION_2_3,
                SonvraMigrations.MIGRATION_3_4,
                SonvraMigrations.MIGRATION_4_5,
                SonvraMigrations.MIGRATION_5_6,
                SonvraMigrations.MIGRATION_6_7,
                SonvraMigrations.MIGRATION_7_8,
                SonvraMigrations.MIGRATION_8_9,
                SonvraMigrations.MIGRATION_9_10,
            )
            .allowMainThreadQueries()
            .build()

        // Room validates the v8 schema on open; these reads prove the rows.
        assertEquals("Local Song", db.libraryDao().trackById("content://media/8")?.title)
        assertEquals(1, db.playlistDao().entriesOnce(3).size)
        assertEquals(
            "/music/track-1.flac",
            db.downloadDao().find("source-a", "track-1")?.filePath,
        )
        assertEquals("COMPLETED", db.downloadDao().find("source-a", "track-1")?.status)

        val existing = db.playlistDao().playlistById(3)
        assertNotNull(existing)
        assertNull(existing?.remoteSource)
        assertNull(existing?.remotePlaylistId)
        assertEquals(0L, existing?.lastSyncedAtMs)

        // The new columns are writable and group the same remote playlist.
        val imported = db.playlistDao().insertPlaylist(
            PlaylistEntity(
                name = "From YouTube",
                nameKey = "from youtube",
                createdAtMs = 20L,
                updatedAtMs = 20L,
                remoteSource = "YOUTUBE_ACCOUNT",
                remotePlaylistId = "PL1",
                lastSyncedAtMs = 20L,
            ),
        )
        val info = db.playlistDao().playlistById(imported)
        assertEquals("YOUTUBE_ACCOUNT", info?.remoteSource)
        assertEquals("PL1", info?.remotePlaylistId)

        // v10 adds the remote favorites table; it is writable after migrating.
        db.favoriteTrackDao().upsert(
            FavoriteTrackEntity(
                sourceId = "ytmusic",
                trackId = "vid-1",
                title = "Remote Song",
                artist = "Artist",
                album = "Album",
                durationMs = 2_000L,
                artworkUri = null,
                mimeType = null,
                addedAtMs = 30L,
            ),
        )
        assertEquals(1, db.favoriteTrackDao().observeAll().first().size)

        db.close()
        context.deleteDatabase(name)
    }
}
