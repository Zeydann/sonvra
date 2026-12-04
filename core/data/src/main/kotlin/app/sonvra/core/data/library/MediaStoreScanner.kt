package app.sonvra.core.data.library

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A row read from MediaStore before it reaches Room. */
data class ScannedTrack(
    val id: String,
    val mediaId: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val trackNumber: Int,
    val durationMs: Long,
    val mimeType: String?,
    val artworkUri: String?,
    val dateAddedSeconds: Long,
)

/** Reads audio metadata from MediaStore. Holds no state. */
@Singleton
class MediaStoreScanner @Inject constructor(
    @ApplicationContext private val context: Context,
) : LibraryScanner {

    /** Returns null when the audio permission is not granted. */
    override suspend fun scan(): List<ScannedTrack>? = withContext(Dispatchers.IO) {
        if (!hasAudioPermission()) return@withContext null

        val collection = if (Build.VERSION.SDK_INT >= 29) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.DATE_ADDED,
        )

        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND " +
            "${MediaStore.Audio.Media.DURATION} > 1000"

        val albumArt = albumArtByAlbumId()
        val rows = mutableListOf<ScannedTrack>()
        context.contentResolver.query(
            collection,
            projection,
            selection,
            null,
            "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC",
        )?.use { cursor ->
            val idIndex = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleIndex = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val displayNameIndex = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val artistIndex = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumIndex = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val albumIdIndex = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val trackIndex = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)
            val durationIndex = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val mimeIndex = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
            val dateAddedIndex = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)

            while (cursor.moveToNext()) {
                val mediaId = cursor.getLong(idIndex)
                val displayName = cursor.getString(displayNameIndex).orEmpty()
                val rawTitle = cursor.getString(titleIndex)
                val title = rawTitle?.takeIf { it.isNotBlank() && it != UNKNOWN }
                    ?: displayName.substringBeforeLast('.').takeIf { it.isNotBlank() }
                    ?: displayName
                val albumId = cursor.getLong(albumIdIndex)
                val contentUri = ContentUris.withAppendedId(collection, mediaId).toString()

                rows += ScannedTrack(
                    id = contentUri,
                    mediaId = mediaId,
                    title = title,
                    artist = cursor.getString(artistIndex).cleanUnknown(),
                    album = cursor.getString(albumIndex).cleanUnknown(),
                    albumId = albumId,
                    trackNumber = cursor.getInt(trackIndex),
                    durationMs = cursor.getLong(durationIndex).coerceAtLeast(0L),
                    mimeType = cursor.getString(mimeIndex),
                    artworkUri = albumArt[albumId],
                    dateAddedSeconds = cursor.getLong(dateAddedIndex),
                )
            }
        }
        rows
    }

    private fun hasAudioPermission(): Boolean {
        val permission = if (Build.VERSION.SDK_INT >= 33) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return ContextCompat.checkSelfPermission(context, permission) ==
            PackageManager.PERMISSION_GRANTED
    }

    private fun String?.cleanUnknown(): String =
        this?.takeIf { it.isNotBlank() && !it.equals(UNKNOWN, ignoreCase = true) }.orEmpty()

    /**
     * Album art lives in a separate table and is null on most modern devices,
     * where MediaProvider no longer caches extracted thumbnails. Returning only
     * rows that really have art keeps the UI on its placeholder instead of
     * requesting a URI that will fail.
     */
    @Suppress("DEPRECATION")
    private fun albumArtByAlbumId(): Map<Long, String> {
        val collection = if (Build.VERSION.SDK_INT >= 29) {
            MediaStore.Audio.Albums.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Albums.EXTERNAL_CONTENT_URI
        }
        val result = mutableMapOf<Long, String>()
        runCatching {
            context.contentResolver.query(
                collection,
                arrayOf(MediaStore.Audio.Albums._ID, MediaStore.Audio.Albums.ALBUM_ART),
                null,
                null,
                null,
            )?.use { cursor ->
                val idIndex = cursor.getColumnIndex(MediaStore.Audio.Albums._ID)
                val artIndex = cursor.getColumnIndex(MediaStore.Audio.Albums.ALBUM_ART)
                if (idIndex < 0 || artIndex < 0) return@use
                while (cursor.moveToNext()) {
                    val art = cursor.getString(artIndex)?.takeIf { it.isNotBlank() } ?: continue
                    result[cursor.getLong(idIndex)] = art.toArtworkUri()
                }
            }
        }
        return result
    }

    private fun String.toArtworkUri(): String =
        if (contains("://")) this else Uri.fromFile(File(this)).toString()

    private companion object {
        const val UNKNOWN = "<unknown>"
    }
}
