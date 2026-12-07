package app.sonvra.core.data.download

import android.annotation.SuppressLint
import android.content.Context
import app.sonvra.core.domain.DownloadNaming
import app.sonvra.core.domain.DownloadRecord
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import dagger.hilt.android.qualifiers.ApplicationContext

/**
 * Where downloads live on disk: app-private `files/downloads/<source>/<artist>/<album>/`.
 *
 * The directory contains only this app's downloads, so no permission and no
 * MediaStore insert is involved, and Android's backup rules keep it out of
 * cloud backups. Every component (`.part`, audio, artwork) is derived from the
 * record, so a resumed download always finds the file it started.
 */
@Singleton
class DownloadFileStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    fun root(): File = File(context.filesDir, DOWNLOAD_DIR)

    /** The `.part` file for an in-progress download. */
    fun partFile(record: DownloadRecord, extension: String): File =
        File(directoryFor(record), audioName(record, extension) + PART_SUFFIX)

    /** The finalized audio file for a completed download. */
    fun finalFile(record: DownloadRecord, extension: String): File =
        File(directoryFor(record), audioName(record, extension))

    /** Artwork copied next to the audio, so the Downloads tab stays offline. */
    fun artworkFile(record: DownloadRecord, extension: String): File =
        File(directoryFor(record), audioName(record, extension) + ".artwork")

    fun directoryFor(record: DownloadRecord): File = File(
        root(),
        DownloadNaming.relativeDir(record.sourceId, record.artist, record.album),
    )

    /**
     * Free bytes on the partition holding the download folder. Deliberately
     * `usableSpace` and not `StorageManager.allocateBytes`: that call clears
     * other apps' caches, which is not ours to do on the user's behalf. A
     * download that does not fit is reported to the user instead.
     */
    @SuppressLint("UsableSpace")
    fun freeBytes(): Long = root().let { dir ->
        if (dir.exists()) dir.usableSpace else context.filesDir.usableSpace
    }

    /**
     * Deletes the finalized audio, the `.part`, its chunk files and the copied
     * artwork. A path outside the download root is ignored, so a corrupted row
     * cannot point the cleaner at an unrelated file.
     */
    fun deleteFiles(record: DownloadRecord) {
        listOfNotNull(record.filePath, record.partPath, record.artworkPath).forEach { path ->
            if (path.isBlank()) return@forEach
            val file = File(path)
            if (!isInsideRoot(file)) return@forEach
            file.delete()
            if (path == record.partPath) deleteChunks(file)
        }
    }

    /** A parallel download keeps one temp file per range next to the part. */
    private fun deleteChunks(part: File) {
        val prefix = part.name + "."
        part.parentFile?.listFiles()?.forEach { sibling ->
            if (sibling.name.startsWith(prefix) && sibling.name.endsWith(".chunk") &&
                isInsideRoot(sibling)
            ) {
                sibling.delete()
            }
        }
    }

    fun deleteQuietly(file: File?) {
        if (file == null) return
        if (isInsideRoot(file)) file.delete()
    }

    private fun isInsideRoot(file: File): Boolean = runCatching {
        val rootPath = root().canonicalPath
        file.canonicalPath.startsWith(rootPath + File.separator)
    }.getOrDefault(false)

    /**
     * `Artist - Title [ab12cd34].flac`. The short hash of the source-qualified
     * id keeps two different tracks that share a name from overwriting each
     * other, and keeps the name stable across retries.
     */
    private fun audioName(record: DownloadRecord, extension: String): String {
        val base = DownloadNaming.fileName(record.artist, record.title, extension)
        val dot = base.lastIndexOf('.')
        val hash = shortHash(record.sourceId + ":" + record.trackId)
        return if (dot > 0) {
            base.substring(0, dot) + " [" + hash + "]" + base.substring(dot)
        } else {
            base + " [" + hash + "]"
        }
    }

    private fun shortHash(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
        return digest.take(4).joinToString("") { byte -> "%02x".format(byte) }
    }

    private companion object {
        const val DOWNLOAD_DIR = "downloads"
        const val PART_SUFFIX = ".part"
    }
}
