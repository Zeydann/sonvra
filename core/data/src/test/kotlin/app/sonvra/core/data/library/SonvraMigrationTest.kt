package app.sonvra.core.data.library

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.sonvra.core.data.source.SourceEntity
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
            .addMigrations(SonvraMigrations.MIGRATION_3_4, SonvraMigrations.MIGRATION_4_5, SonvraMigrations.MIGRATION_5_6)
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
}
