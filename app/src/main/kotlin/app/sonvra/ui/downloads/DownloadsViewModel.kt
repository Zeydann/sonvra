package app.sonvra.ui.downloads

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.sonvra.core.data.download.DownloadQueue
import app.sonvra.core.data.settings.SettingsRepository
import app.sonvra.core.domain.DownloadMachine
import app.sonvra.core.domain.DownloadRecord
import app.sonvra.core.domain.DownloadRepository
import app.sonvra.core.domain.DownloadStatus
import app.sonvra.core.domain.DownloadStorage
import app.sonvra.core.domain.QualityLevel
import app.sonvra.core.domain.Track
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The one action a download row offers as a button, plus its menu extras. */
enum class DownloadAction {
    DOWNLOAD,
    PAUSE,
    RESUME,
    CANCEL,
    DELETE,
}

/**
 * The primary button for a row. A completed download has none: removing it is
 * destructive and belongs in the overflow menu, not under the thumb.
 */
fun primaryDownloadAction(
    status: DownloadStatus?,
    canDownload: Boolean,
): DownloadAction? = when (status) {
    null, DownloadStatus.CANCELED ->
        if (canDownload) DownloadAction.DOWNLOAD else null
    DownloadStatus.QUEUED, DownloadStatus.RUNNING -> DownloadAction.PAUSE
    DownloadStatus.PAUSED, DownloadStatus.FAILED -> DownloadAction.RESUME
    DownloadStatus.COMPLETED -> null
}

/**
 * The same choice as [primaryDownloadAction], but for a song row's overflow:
 * a completed file offers its removal there, where a stray tap cannot lose it.
 */
fun downloadMenuAction(
    status: DownloadStatus?,
    canDownload: Boolean,
): DownloadAction? = when (status) {
    DownloadStatus.COMPLETED -> DownloadAction.DELETE
    else -> primaryDownloadAction(status, canDownload)
}

/** True when a row should still show an in-progress or failed indicator. */
fun showsDownloadIndicator(status: DownloadStatus?): Boolean =
    status != null && status != DownloadStatus.CANCELED

/**
 * Everything the download surfaces read. The map is built once per state so a
 * library row asks [statusOf] without scanning the whole list.
 *
 * A source is downloadable only while the download policy says so: a Subsonic
 * server must declare the capability, and YouTube Music needs both its kill
 * switch and the explicit downloads toggle.
 */
data class DownloadsUiState(
    val records: List<DownloadRecord> = emptyList(),
    val storage: DownloadStorage = DownloadStorage(),
    val downloadableSources: Set<String> = emptySet(),
) {
    private val byKey: Map<String, DownloadRecord> = records.associateBy { it.key }

    fun recordOf(track: Track): DownloadRecord? = byKey[keyOf(track)]

    fun statusOf(track: Track): DownloadStatus? = recordOf(track)?.status

    fun canDownload(track: Track): Boolean = canDownload(track.sourceId)

    fun canDownload(sourceId: String): Boolean = sourceId in downloadableSources

    /** Completed rows as tracks, ready for the shared song list. */
    val completedTracks: List<Track>
        get() = records.filter { it.isDownloaded }.map { it.toTrack() }

    /** Rows a notification or a "pause all" would touch. */
    val unfinished: List<DownloadRecord>
        get() = records.filter { !DownloadMachine.isTerminal(it.status) }

    companion object {
        fun keyOf(track: Track): String = "${track.sourceId}:${track.id}"
    }
}

@HiltViewModel
class DownloadsViewModel @Inject constructor(
    private val repository: DownloadRepository,
    private val queue: DownloadQueue,
    private val settings: SettingsRepository,
) : ViewModel() {

    val state: StateFlow<DownloadsUiState> = combine(
        repository.observe(),
        repository.observeStorage(),
        queue.downloadableSources(),
    ) { records, storage, sources ->
        DownloadsUiState(
            records = records,
            storage = storage,
            downloadableSources = sources,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DownloadsUiState(),
    )

    /** A single tap on a row's download action. */
    fun onAction(track: Track, action: DownloadAction) {
        viewModelScope.launch {
            when (action) {
                DownloadAction.DOWNLOAD -> download(track)
                DownloadAction.PAUSE -> queue.pause(track.sourceId, track.id)
                DownloadAction.RESUME -> queue.resume(track.sourceId, track.id)
                DownloadAction.CANCEL -> queue.cancel(track.sourceId, track.id)
                DownloadAction.DELETE -> queue.delete(track.sourceId, track.id)
            }
        }
    }

    /** Adds every track the source allows, skipping rows already in flight. */
    fun downloadAll(tracks: List<Track>) {
        viewModelScope.launch {
            val snapshot = state.value
            val quality = settings.current().downloadQuality
            val now = System.currentTimeMillis()
            val records = tracks
                .filter { snapshot.canDownload(it) }
                .filter { track ->
                    when (snapshot.statusOf(track)) {
                        null, DownloadStatus.CANCELED, DownloadStatus.FAILED,
                        DownloadStatus.PAUSED -> true
                        DownloadStatus.QUEUED, DownloadStatus.RUNNING,
                        DownloadStatus.COMPLETED -> false
                    }
                }
                .distinctBy { DownloadsUiState.keyOf(it) }
                .map { track -> track.toDownloadRecord(quality, now) }
            queue.startAll(records)
        }
    }

    /** Settings: remove every stored file and its row. */
    fun clearAll() {
        viewModelScope.launch {
            queue.cancelWork()
            repository.deleteAll()
        }
    }

    private suspend fun download(track: Track) {
        if (!queue.canDownload(track.sourceId)) return
        val existing = repository.find(track.sourceId, track.id)
        if (existing != null && existing.status != DownloadStatus.CANCELED &&
            existing.status != DownloadStatus.FAILED
        ) {
            return
        }
        queue.start(
            track.toDownloadRecord(settings.current().downloadQuality, System.currentTimeMillis()),
        )
    }
}

private fun Track.toDownloadRecord(
    quality: QualityLevel,
    now: Long,
): DownloadRecord = DownloadRecord(
    sourceId = sourceId,
    trackId = id,
    title = title,
    artist = artist,
    album = album,
    albumId = albumId,
    durationMs = durationMs,
    artworkUri = artworkUri,
    mimeType = mimeType,
    quality = quality,
    createdAtMs = now,
)
