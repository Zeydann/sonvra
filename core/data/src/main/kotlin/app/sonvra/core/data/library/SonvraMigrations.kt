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
}
