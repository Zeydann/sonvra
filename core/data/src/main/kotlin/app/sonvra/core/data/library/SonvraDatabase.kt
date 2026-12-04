package app.sonvra.core.data.library

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        LibraryTrackEntity::class,
        PlaylistEntity::class,
        PlaylistTrackEntity::class,
        TrackPlayEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class SonvraDatabase : RoomDatabase() {
    abstract fun libraryDao(): LibraryDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun trackPlayDao(): TrackPlayDao
}
