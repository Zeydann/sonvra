package app.sonvra.core.data.library

import androidx.room.Database
import androidx.room.RoomDatabase
import app.sonvra.core.data.download.DownloadDao
import app.sonvra.core.data.download.DownloadEntity
import app.sonvra.core.data.home.HomeCacheEntity
import app.sonvra.core.data.home.HomeCacheDao
import app.sonvra.core.data.source.SourceDao
import app.sonvra.core.data.source.SourceEntity
import app.sonvra.core.data.source.SourceTrackDao
import app.sonvra.core.data.source.SourceTrackEntity

@Database(
    entities = [
        LibraryTrackEntity::class,
        PlaylistEntity::class,
        PlaylistTrackEntity::class,
        TrackPlayEntity::class,
        LyricsCacheEntity::class,
        SourceEntity::class,
        SourceTrackEntity::class,
        HomeCacheEntity::class,
        DownloadEntity::class,
        FavoriteTrackEntity::class,
    ],
    version = 10,
    exportSchema = true,
)
abstract class SonvraDatabase : RoomDatabase() {
    abstract fun libraryDao(): LibraryDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun trackPlayDao(): TrackPlayDao
    abstract fun lyricsCacheDao(): LyricsCacheDao
    abstract fun sourceDao(): SourceDao
    abstract fun sourceTrackDao(): SourceTrackDao
    abstract fun homeCacheDao(): HomeCacheDao
    abstract fun downloadDao(): DownloadDao
    abstract fun favoriteTrackDao(): FavoriteTrackDao
}
