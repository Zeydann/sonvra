package app.sonvra.core.data.library

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [LibraryTrackEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class SonvraDatabase : RoomDatabase() {
    abstract fun libraryDao(): LibraryDao
}
