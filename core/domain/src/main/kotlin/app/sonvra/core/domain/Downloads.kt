package app.sonvra.core.domain

import kotlinx.coroutines.flow.Flow

/**
 * Download lifecycle. The six states are the whole vocabulary the UI, the
 * worker and the database share; nothing reports a seventh "in between" state.
 *
 * PAUSED keeps the `.part` file, so resuming does not re-download bytes that
 * are already on disk. FAILED is the same but carries a reason the UI can
 * explain, and RETRY moves it back to QUEUED.
 */
enum class DownloadStatus {
    QUEUED,
    RUNNING,
    PAUSED,
    FAILED,
    COMPLETED,
    CANCELED,
}

/** Why a download stopped. Never a raw exception string. */
enum class DownloadFailure {
    NETWORK,
    TIMEOUT,
    NOT_FOUND,
    UNAUTHORIZED,
    FORBIDDEN,
    SERVER,
    STORAGE_FULL,
    INTEGRITY,
    UNSUPPORTED,
    BLOCKED,
    UNKNOWN,
}

/** The state a [DownloadRecord] is in, with the facts each state needs. */
sealed interface DownloadState {
    val status: DownloadStatus

    data object Queued : DownloadState {
        override val status: DownloadStatus = DownloadStatus.QUEUED
    }

    data class Running(
        val bytesDone: Long,
        val bytesTotal: Long,
        val resumedFrom: Long = 0L,
    ) : DownloadState {
        override val status: DownloadStatus = DownloadStatus.RUNNING
        val fraction: Float
            get() = if (bytesTotal > 0L) {
                (bytesDone.toDouble() / bytesTotal.toDouble()).toFloat().coerceIn(0f, 1f)
            } else {
                0f
            }
    }

    data class Paused(
        val bytesDone: Long,
        val bytesTotal: Long,
    ) : DownloadState {
        override val status: DownloadStatus = DownloadStatus.PAUSED
    }

    data class Failed(
        val failure: DownloadFailure,
        val detail: String?,
        val bytesDone: Long,
        val bytesTotal: Long,
    ) : DownloadState {
        override val status: DownloadStatus = DownloadStatus.FAILED
    }

    data class Completed(val sizeBytes: Long) : DownloadState {
        override val status: DownloadStatus = DownloadStatus.COMPLETED
    }

    data class Canceled(val bytesDone: Long) : DownloadState {
        override val status: DownloadStatus = DownloadStatus.CANCELED
    }
}

/**
 * A stored download. Keyed by `(sourceId, trackId)`, because a track id is
 * only unique inside its source and two servers can hold the same recording.
 *
 * Quality facts are the ones actually received, not the ones requested; the
 * stats sheet and the Downloads tab show this record, so a transcoded stream
 * must never claim to be lossless here.
 */
data class DownloadRecord(
    val sourceId: String,
    val trackId: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val albumId: String? = null,
    val durationMs: Long = 0L,
    /** `sonvra-source://` reference or public URL, as the track carried it. */
    val artworkUri: String? = null,
    /** Local artwork file copied next to the audio, when one was fetched. */
    val artworkPath: String? = null,
    /** Finalized audio file; null until COMPLETED. */
    val filePath: String? = null,
    /** In-progress `.part` file, when one exists. */
    val partPath: String? = null,
    val mimeType: String? = null,
    val codec: String? = null,
    val container: String? = null,
    val bitrateKbps: Int? = null,
    val sampleRateHz: Int? = null,
    val bitDepth: Int? = null,
    val lossless: Boolean = false,
    val transcoded: Boolean = false,
    val quality: QualityLevel = QualityLevel.HIGH,
    val sizeBytes: Long = 0L,
    val bytesDone: Long = 0L,
    val bytesTotal: Long = 0L,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val failure: DownloadFailure? = null,
    val failureDetail: String? = null,
    val attempts: Int = 0,
    val sourceName: String? = null,
    val createdAtMs: Long = 0L,
    val updatedAtMs: Long = 0L,
    val completedAtMs: Long = 0L,
) {
    val key: String get() = "$sourceId:$trackId"

    /** True only when the file is finalized and the row says COMPLETED. */
    val isDownloaded: Boolean get() = status == DownloadStatus.COMPLETED && !filePath.isNullOrBlank()

    fun toTrack(): Track = Track(
        id = trackId,
        title = title,
        artist = artist,
        album = album,
        albumId = albumId,
        durationMs = durationMs,
        artworkUri = artworkPath ?: artworkUri,
        mimeType = mimeType,
        sourceId = sourceId,
    )

    fun toState(): DownloadState = when (status) {
        DownloadStatus.QUEUED -> DownloadState.Queued
        DownloadStatus.RUNNING -> DownloadState.Running(bytesDone, bytesTotal)
        DownloadStatus.PAUSED -> DownloadState.Paused(bytesDone, bytesTotal)
        DownloadStatus.FAILED -> DownloadState.Failed(
            failure = failure ?: DownloadFailure.UNKNOWN,
            detail = failureDetail,
            bytesDone = bytesDone,
            bytesTotal = bytesTotal,
        )
        DownloadStatus.COMPLETED -> DownloadState.Completed(sizeBytes)
        DownloadStatus.CANCELED -> DownloadState.Canceled(bytesDone)
    }
}

/** Aggregate for the Downloads tab header and Settings storage line. */
data class DownloadStorage(
    val count: Int = 0,
    val bytes: Long = 0L,
) {
    val isEmpty: Boolean get() = count == 0
}

/**
 * What a finished file actually turned out to be. Written when the file is
 * finalized, from the stream the source handed back, so the stats sheet never
 * has to guess and a transcoded download never claims to be lossless.
 */
data class DownloadQualityFacts(
    val mimeType: String? = null,
    val codec: String? = null,
    val bitrateKbps: Int? = null,
    val sampleRateHz: Int? = null,
    val bitDepth: Int? = null,
    val lossless: Boolean = false,
    val transcoded: Boolean = false,
    val sourceName: String? = null,
)

/**
 * The legal transitions, in one place. Callers never invent a path such as
 * CANCELED → RUNNING; a worker that wakes up late is told to drop the row
 * instead of resurrecting a download the user canceled.
 */
object DownloadMachine {

    fun canTransition(from: DownloadStatus, to: DownloadStatus): Boolean = when (from) {
        DownloadStatus.QUEUED -> to == DownloadStatus.RUNNING ||
            to == DownloadStatus.PAUSED ||
            to == DownloadStatus.FAILED ||
            to == DownloadStatus.CANCELED

        DownloadStatus.RUNNING -> to == DownloadStatus.PAUSED ||
            to == DownloadStatus.FAILED ||
            to == DownloadStatus.COMPLETED ||
            to == DownloadStatus.CANCELED

        DownloadStatus.PAUSED -> to == DownloadStatus.RUNNING ||
            to == DownloadStatus.QUEUED ||
            to == DownloadStatus.FAILED ||
            to == DownloadStatus.CANCELED

        DownloadStatus.FAILED -> to == DownloadStatus.QUEUED ||
            to == DownloadStatus.RUNNING ||
            to == DownloadStatus.CANCELED

        // Completed files may be deleted (CANCELED) or replaced (QUEUED).
        DownloadStatus.COMPLETED -> to == DownloadStatus.QUEUED ||
            to == DownloadStatus.CANCELED

        // Terminal. A new request is a new row, not a resurrected one.
        DownloadStatus.CANCELED -> false
    }

    /** Returns the target status when the move is legal, `null` otherwise. */
    fun transition(from: DownloadStatus, to: DownloadStatus): DownloadStatus? =
        if (canTransition(from, to)) to else null

    /** True when the user may pause this row right now. */
    fun canPause(status: DownloadStatus): Boolean =
        status == DownloadStatus.QUEUED || status == DownloadStatus.RUNNING

    /** True when the user may resume/retry this row right now. */
    fun canResume(status: DownloadStatus): Boolean =
        status == DownloadStatus.PAUSED || status == DownloadStatus.FAILED

    fun isTerminal(status: DownloadStatus): Boolean =
        status == DownloadStatus.COMPLETED || status == DownloadStatus.CANCELED
}

/** Maps a source boundary error onto the user-facing download failure set. */
fun SourceError.toDownloadFailure(): DownloadFailure = when (this) {
    is SourceError.Timeout -> DownloadFailure.TIMEOUT
    is SourceError.Network -> DownloadFailure.NETWORK
    is SourceError.Unauthorized -> DownloadFailure.UNAUTHORIZED
    is SourceError.Forbidden -> DownloadFailure.FORBIDDEN
    is SourceError.Server -> if (code == 404) DownloadFailure.NOT_FOUND else DownloadFailure.SERVER
    is SourceError.Certificate -> DownloadFailure.BLOCKED
    is SourceError.Unsupported -> DownloadFailure.UNSUPPORTED
    is SourceError.Cancelled -> DownloadFailure.UNKNOWN
    is SourceError.Unavailable -> DownloadFailure.NOT_FOUND
    is SourceError.MalformedResponse, is SourceError.InvalidUrl, is SourceError.InvalidInput ->
        DownloadFailure.UNKNOWN
}

/**
 * Which sources may be downloaded from, as a pure decision. Subsonic only when
 * it declares `download`; YouTube Music only when the source kill switch is on
 * *and* the user allowed unofficial downloads; local and debug never.
 */
object DownloadPolicy {

    fun canDownload(
        type: SourceType,
        capabilities: SourceCapabilities,
        youTubeDownloadsAllowed: Boolean,
        youTubeSourceEnabled: Boolean,
    ): Boolean = when (type) {
        SourceType.SUBSONIC -> capabilities.download
        SourceType.ADDON -> capabilities.download
        SourceType.JIOSAAVN -> capabilities.download
        SourceType.YOUTUBE_MUSIC -> youTubeSourceEnabled && youTubeDownloadsAllowed
        SourceType.LOCAL -> false
        SourceType.DEBUG -> capabilities.download
    }

    /** The level actually requested, never lossless from a lossy source. */
    fun level(requested: QualityLevel, capabilities: SourceCapabilities): QualityLevel =
        QualitySelection.effective(requested, capabilities)
}

/**
 * File names on disk. App-private storage still deserves a safe name: a track
 * titled `../../databases/sonvra.db` must not escape the download folder.
 */
object DownloadNaming {

    private const val MAX_COMPONENT = 64

    /** Characters that are illegal on common filesystems plus path separators. */
    private const val ILLEGAL = "\\/:*?\"<>|"

    fun sanitize(raw: String, fallback: String = "track"): String {
        val cleaned = buildString(raw.length) {
            raw.forEach { char ->
                when {
                    char.code < 0x20 || char.code == 0x7F -> append(' ')
                    char in ILLEGAL -> append(' ')
                    else -> append(char)
                }
            }
        }
        var value = cleaned.trim().replace(Regex("\\s+"), " ")
            .trim('.', ' ')
        if (value == "." || value == "..") value = ""
        if (value.isEmpty()) value = fallback
        if (value.length > MAX_COMPONENT) {
            value = value.take(MAX_COMPONENT).trimEnd('.', ' ')
            if (value.isEmpty()) value = fallback
        }
        return value
    }

    /** `Artist — Title.ext`, both components sanitized. */
    fun fileName(artist: String, title: String, extension: String): String {
        val cleanArtist = sanitize(artist, fallback = "Unknown artist")
        val cleanTitle = sanitize(title, fallback = "Untitled")
        val ext = normalizeExtension(extension)
        return "$cleanArtist - $cleanTitle.$ext"
    }

    /** Per-source directory tree: source / artist / album. */
    fun relativeDir(sourceId: String, artist: String, album: String?): String {
        val parts = listOf(
            sanitize(sourceId, fallback = "source"),
            sanitize(artist, fallback = "Unknown artist"),
            sanitize(album ?: "Unknown album", fallback = "Unknown album"),
        )
        return parts.joinToString("/")
    }

    /**
     * Best-effort extension from the received type. Only a short allow-list;
     * anything unknown becomes `bin`, which Media3 can still sniff.
     */
    fun extensionFor(mimeType: String?, codec: String?): String {
        val mime = mimeType?.substringBefore(';')?.trim()?.lowercase()
        return when (mime) {
            "audio/mpeg", "audio/mp3" -> "mp3"
            "audio/flac", "audio/x-flac" -> "flac"
            "audio/mp4", "audio/m4a", "audio/x-m4a", "audio/aac" -> "m4a"
            "audio/ogg", "application/ogg" -> "ogg"
            "audio/opus" -> "opus"
            "audio/wav", "audio/x-wav" -> "wav"
            "audio/webm" -> "webm"
            else -> when (codec?.lowercase()) {
                "flac" -> "flac"
                "mp3", "mpeg" -> "mp3"
                "aac", "alac" -> "m4a"
                "vorbis" -> "ogg"
                "opus" -> "opus"
                else -> "bin"
            }
        }
    }

    /** The container label shown in stats, derived from the stored file name. */
    fun containerFor(fileName: String?): String? {
        val ext = fileName?.substringAfterLast('.', "")?.lowercase() ?: return null
        return when (ext) {
            "mp3" -> "MP3"
            "flac" -> "FLAC"
            "m4a" -> "M4A"
            "ogg" -> "OGG"
            "opus" -> "OPUS"
            "wav" -> "WAV"
            "webm" -> "WEBM"
            else -> null
        }
    }

    private fun normalizeExtension(raw: String): String {
        val value = raw.lowercase().removePrefix(".")
        return value.filter { it.isLetterOrDigit() }.take(8).ifEmpty { "bin" }
    }
}

/**
 * Storage guard, pure so it is testable without a device. The margin keeps a
 * download from filling the partition the database itself lives on.
 */
object DownloadSpace {

    const val MIN_MARGIN_BYTES = 64L * 1024L * 1024L

    fun hasRoom(freeBytes: Long, expectedBytes: Long): Boolean {
        if (expectedBytes <= 0L) return freeBytes > MIN_MARGIN_BYTES
        return freeBytes - expectedBytes >= MIN_MARGIN_BYTES
    }

    /** Conservative unknown total: never claim room for an unbounded file. */
    fun hasRoomForUnknown(freeBytes: Long): Boolean = freeBytes >= MIN_MARGIN_BYTES * 4
}

/**
 * Reads a completed download for playback. Implemented by the data layer; the
 * playback module only needs this narrow view, not the whole repository.
 */
interface OfflineFiles {
    /**
     * Absolute path of a completed download, or null when the track was never
     * downloaded or its file vanished. Never a remote URL.
     */
    suspend fun localFile(sourceId: String, trackId: String): String?

    /**
     * A playable local stream for a completed download, with the facts the file
     * actually has. The data layer overrides this with the stored record; the
     * default keeps implementers that only track paths usable.
     */
    suspend fun playbackHandle(sourceId: String, trackId: String): StreamHandle? =
        localFile(sourceId, trackId)?.let { path -> StreamHandle(url = "file://$path") }
}

/** Persistence and state for downloads. Implemented in `:core:data`. */
interface DownloadRepository : OfflineFiles {

    fun observe(): Flow<List<DownloadRecord>>

    fun observeOne(sourceId: String, trackId: String): Flow<DownloadRecord?>

    fun observeStorage(): Flow<DownloadStorage>

    suspend fun find(sourceId: String, trackId: String): DownloadRecord?

    /** Inserts a queued row, replacing an existing FAILED/PAUSED/CANCELED one. */
    suspend fun enqueue(record: DownloadRecord)

    suspend fun markRunning(sourceId: String, trackId: String, bytesTotal: Long)

    suspend fun updateProgress(
        sourceId: String,
        trackId: String,
        bytesDone: Long,
        bytesTotal: Long,
    )

    suspend fun markPaused(sourceId: String, trackId: String, bytesDone: Long, bytesTotal: Long)

    suspend fun markFailed(
        sourceId: String,
        trackId: String,
        failure: DownloadFailure,
        detail: String?,
        bytesDone: Long,
        bytesTotal: Long,
    )

    suspend fun markCompleted(
        sourceId: String,
        trackId: String,
        filePath: String,
        sizeBytes: Long,
        artworkPath: String?,
        facts: DownloadQualityFacts = DownloadQualityFacts(),
    )

    suspend fun markCanceled(sourceId: String, trackId: String)

    suspend fun delete(sourceId: String, trackId: String)

    suspend fun deleteAll()

    /** Rows left QUEUED/PAUSED by a previous process or reboot. */
    suspend fun resumable(): List<DownloadRecord>

    /**
     * Rows the worker may pick up right now. Only QUEUED: a PAUSED row is a
     * choice the user made, and a FAILED row waits for an explicit retry.
     */
    suspend fun queued(): List<DownloadRecord>

    /** QUEUED plus RUNNING, for "pause everything" and the batch notification. */
    suspend fun active(): List<DownloadRecord>

    /**
     * A transient failure that is worth another attempt. Back in QUEUED with
     * its bytes and `.part` kept, so the retry resumes instead of restarting.
     */
    suspend fun markRetryQueued(
        sourceId: String,
        trackId: String,
        bytesDone: Long,
        bytesTotal: Long,
    )

    /** An explicit retry from the user: fresh attempt budget, bytes kept. */
    suspend fun markQueued(sourceId: String, trackId: String)

    /**
     * Puts a row that is still RUNNING back in the queue, for a worker the
     * system stopped (a foreground time limit, a lost constraint) without the
     * user asking. The `.part` file and its byte count are kept, so the next
     * worker resumes instead of restarting. A row the user paused or canceled
     * no longer says RUNNING, so this cannot undo their choice.
     */
    suspend fun requeueStalled(sourceId: String, trackId: String)

    /** [requeueStalled] for every RUNNING row; returns how many moved. */
    suspend fun requeueAllStalled(): Int
}
