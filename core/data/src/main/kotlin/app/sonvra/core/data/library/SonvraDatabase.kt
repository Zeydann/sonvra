package app.sonvra.core.data.library

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        LibraryTrackEntity::class,
        PlaylistEntity::class,
        PlaylistTrackEntity::class,
        TrackPlayEntity::class,
        LyricsCacheEntity::class,
    ],
    version = 3,
    exportSchema = true,
)
abstract class SonvraDatabase : RoomDatabase() {
    abstract fun libraryDao(): LibraryDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun trackPlayDao(): TrackPlayDao
    abstract fun lyricsCacheDao(): LyricsCacheDao
}
