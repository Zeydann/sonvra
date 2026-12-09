package app.sonvra.core.data.library

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
/**
 * v2 adds playlists, playlist entries and play history. The v1 library table is
 * untouched, so favorites and cached metadata survive without a rebuild.
 */
object SonvraMigrations {

    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `playlists` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`name` TEXT NOT NULL, " +
                    "`nameKey` TEXT NOT NULL, " +
                    "`createdAtMs` INTEGER NOT NULL, " +
                    "`updatedAtMs` INTEGER NOT NULL)",
            )
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_playlists_nameKey` " +
                    "ON `playlists` (`nameKey`)",
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `playlist_tracks` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`playlistId` INTEGER NOT NULL, " +
                    "`sourceId` TEXT NOT NULL, " +
                    "`sourceTrackId` TEXT NOT NULL, " +
                    "`title` TEXT NOT NULL, " +
                    "`artist` TEXT NOT NULL, " +
                    "`album` TEXT, " +
                    "`durationMs` INTEGER NOT NULL, " +
                    "`artworkUri` TEXT, " +
                    "`mimeType` TEXT, " +
                    "`position` INTEGER NOT NULL, " +
                    "`addedAtMs` INTEGER NOT NULL, " +
                    "FOREIGN KEY(`playlistId`) REFERENCES `playlists`(`id`) " +
                    "ON UPDATE NO ACTION ON DELETE CASCADE )",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_playlist_tracks_playlistId` " +
                    "ON `playlist_tracks` (`playlistId`)",
            )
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
                "CREATE TABLE IF NOT EXISTS `track_play_stats` (" +
                    "`sourceId` TEXT NOT NULL, " +
                    "`sourceTrackId` TEXT NOT NULL, " +
                    "`playCount` INTEGER NOT NULL, " +
                    "`lastPlayedAtMs` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`sourceId`, `sourceTrackId`))",
            )
        }
    }

    /** v3 adds the lyrics cache. No existing table is rewritten. */
    val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `lyrics_cache` (" +
                    "`sourceId` TEXT NOT NULL, " +
                    "`sourceTrackId` TEXT NOT NULL, " +
                    "`title` TEXT NOT NULL, " +
                    "`artist` TEXT NOT NULL, " +
                    "`albumName` TEXT, " +
                    "`durationMs` INTEGER NOT NULL, " +
                    "`providerId` TEXT NOT NULL, " +
                    "`instrumental` INTEGER NOT NULL, " +
                    "`plainText` TEXT, " +
                    "`syncedLinesJson` TEXT, " +
                    "`fetchedAtMs` INTEGER NOT NULL, " +
                    "`lastAccessedAtMs` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`sourceId`, `sourceTrackId`))",
            )
        }
    }

    /**
     * v4 adds configured sources and the remote catalogue cache. Existing
     * favourites, history, playlists and cached lyrics are not touched.
     */
    val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `sources` (" +
                    "`id` TEXT NOT NULL, " +
                    "`type` TEXT NOT NULL, " +
                    "`displayName` TEXT NOT NULL, " +
                    "`serverUrl` TEXT NOT NULL, " +
                    "`username` TEXT NOT NULL, " +
                    "`enabled` INTEGER NOT NULL, " +
                    "`priority` INTEGER NOT NULL, " +
                    "`allowSelfSigned` INTEGER NOT NULL, " +
                    "`allowCleartext` INTEGER NOT NULL, " +
                    "`certificatePin` TEXT, " +
                    "`healthStatus` TEXT NOT NULL, " +
                    "`healthDetail` TEXT, " +
                    "`lastCheckedAtMs` INTEGER NOT NULL, " +
                    "`createdAtMs` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`id`))",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_sources_priority` " +
                    "ON `sources` (`priority`)",
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `source_tracks` (" +
                    "`sourceId` TEXT NOT NULL, " +
                    "`sourceTrackId` TEXT NOT NULL, " +
                    "`title` TEXT NOT NULL, " +
                    "`artist` TEXT NOT NULL, " +
                    "`album` TEXT, " +
                    "`albumId` TEXT, " +
                    "`durationMs` INTEGER NOT NULL, " +
                    "`artworkUri` TEXT, " +
                    "`mimeType` TEXT, " +
                    "`isFavorite` INTEGER NOT NULL, " +
                    "`lastSyncedAtMs` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`sourceId`, `sourceTrackId`))",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_source_tracks_sourceId` " +
                    "ON `source_tracks` (`sourceId`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_source_tracks_lastSyncedAtMs` " +
                    "ON `source_tracks` (`lastSyncedAtMs`)",
            )
        }
    }

    /** v5 adds the remote Home shelf cache. Local tables are untouched. */
    val MIGRATION_4_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `home_cache` (" +
                    "`id` TEXT NOT NULL, " +
                    "`type` TEXT NOT NULL, " +
                    "`artistName` TEXT, " +
                    "`payloadJson` TEXT NOT NULL, " +
                    "`fetchedAtMs` INTEGER NOT NULL, " +
                    "`position` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`id`))",
            )
        }
    }

    /**
     * v6 snapshots play metadata. Existing rows keep counting; the new columns
     * default empty, and the Recents query joins the library for local rows so
     * old plays still resolve their title and cover.
     */
    val MIGRATION_5_6 = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "ALTER TABLE `track_play_stats` ADD COLUMN `title` TEXT NOT NULL DEFAULT ''",
            )
            db.execSQL(
                "ALTER TABLE `track_play_stats` ADD COLUMN `artist` TEXT NOT NULL DEFAULT ''",
            )
            db.execSQL("ALTER TABLE `track_play_stats` ADD COLUMN `album` TEXT")
            db.execSQL(
                "ALTER TABLE `track_play_stats` ADD COLUMN `durationMs` INTEGER NOT NULL DEFAULT 0",
            )
            db.execSQL("ALTER TABLE `track_play_stats` ADD COLUMN `artworkUri` TEXT")
            db.execSQL("ALTER TABLE `track_play_stats` ADD COLUMN `mimeType` TEXT")
        }
    }

    /**
     * v7 adds offline downloads. Nothing existing is rewritten, so favourites,
     * history, playlists, lyrics and configured sources survive untouched.
     */
    val MIGRATION_6_7 = object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `downloads` (" +
                    "`sourceId` TEXT NOT NULL, " +
                    "`sourceTrackId` TEXT NOT NULL, " +
                    "`title` TEXT NOT NULL, " +
                    "`artist` TEXT NOT NULL, " +
                    "`album` TEXT, " +
                    "`albumId` TEXT, " +
                    "`durationMs` INTEGER NOT NULL, " +
                    "`artworkUri` TEXT, " +
                    "`artworkPath` TEXT, " +
                    "`filePath` TEXT, " +
                    "`partPath` TEXT, " +
                    "`mimeType` TEXT, " +
                    "`codec` TEXT, " +
                    "`container` TEXT, " +
                    "`bitrateKbps` INTEGER, " +
                    "`sampleRateHz` INTEGER, " +
                    "`bitDepth` INTEGER, " +
                    "`lossless` INTEGER NOT NULL, " +
                    "`transcoded` INTEGER NOT NULL, " +
                    "`quality` TEXT NOT NULL, " +
                    "`sizeBytes` INTEGER NOT NULL, " +
                    "`bytesDone` INTEGER NOT NULL, " +
                    "`bytesTotal` INTEGER NOT NULL, " +
                    "`status` TEXT NOT NULL, " +
                    "`failure` TEXT, " +
                    "`failureDetail` TEXT, " +
                    "`attempts` INTEGER NOT NULL, " +
                    "`sourceName` TEXT, " +
                    "`createdAtMs` INTEGER NOT NULL, " +
                    "`updatedAtMs` INTEGER NOT NULL, " +
                    "`completedAtMs` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`sourceId`, `sourceTrackId`))",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_downloads_status` ON `downloads` (`status`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_downloads_completedAtMs` " +
                    "ON `downloads` (`completedAtMs`)",
            )
        }
    }

    /**
     * v8 records where an imported playlist came from and when it last synced.
     * Existing playlists stay purely local: the new columns are null or zero.
     */
    val MIGRATION_7_8 = object : Migration(7, 8) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `playlists` ADD COLUMN `remoteSource` TEXT")
            db.execSQL("ALTER TABLE `playlists` ADD COLUMN `remotePlaylistId` TEXT")
            db.execSQL(
                "ALTER TABLE `playlists` ADD COLUMN `lastSyncedAtMs` INTEGER NOT NULL DEFAULT 0",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS " +
                    "`index_playlists_remoteSource_remotePlaylistId` " +
                    "ON `playlists` (`remoteSource`, `remotePlaylistId`)",
            )
        }
    }

    /**
     * v9 tags cached Home shelves with whether they belong to an authenticated
     * session so signed-in shelves are strictly isolated from signed-out state
     * and wiped cleanly on sign-out.
     */
    val MIGRATION_8_9 = object : Migration(8, 9) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "ALTER TABLE `home_cache` ADD COLUMN `authenticated` INTEGER NOT NULL DEFAULT 0",
            )
        }
    }

    /** v10 stores liked songs from remote sources, which have no library row. */
    val MIGRATION_9_10 = object : Migration(9, 10) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `favorite_tracks` (" +
                    "`sourceId` TEXT NOT NULL, " +
                    "`trackId` TEXT NOT NULL, " +
                    "`title` TEXT NOT NULL, " +
                    "`artist` TEXT NOT NULL, " +
                    "`album` TEXT, " +
                    "`durationMs` INTEGER NOT NULL, " +
                    "`artworkUri` TEXT, " +
                    "`mimeType` TEXT, " +
                    "`addedAtMs` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`sourceId`, `trackId`))",
            )
        }
    }
}
