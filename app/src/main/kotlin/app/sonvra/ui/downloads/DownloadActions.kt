package app.sonvra.ui.downloads

import app.sonvra.core.domain.DownloadStatus
import app.sonvra.core.domain.Track

/**
 * What one song row needs to know about its download: the stored status and
 * whether its source may be downloaded from at all. Both are plain values so
 * a preview and a unit test can build them without a ViewModel.
 */
data class TrackDownloadState(
    val status: DownloadStatus? = null,
    val canDownload: Boolean = false,
) {
    /** The overflow-menu action, `null` when the row offers none. */
    val menuAction: DownloadAction? get() = downloadMenuAction(status, canDownload)

    /** The primary button action, `null` for a completed file. */
    val primaryAction: DownloadAction? get() = primaryDownloadAction(status, canDownload)
}

/**
 * The download surface a screen gets from the app shell. Passing one object
 * keeps every song list's signature stable as more download facts appear.
 */
data class DownloadActions(
    val stateOf: (Track) -> TrackDownloadState = { TrackDownloadState() },
    val onAction: (Track, DownloadAction) -> Unit = { _, _ -> },
    val onDownloadAll: (List<Track>) -> Unit = {},
)
