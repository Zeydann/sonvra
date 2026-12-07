package app.sonvra.ui.downloads

import android.text.format.Formatter
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Downloading
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.sonvra.R
import app.sonvra.core.domain.DownloadFailure
import app.sonvra.core.domain.DownloadStatus
import app.sonvra.core.domain.DownloadStorage

@Composable
fun downloadActionLabel(action: DownloadAction): String = stringResource(
    when (action) {
        DownloadAction.DOWNLOAD -> R.string.download_action
        DownloadAction.PAUSE -> R.string.download_pause
        DownloadAction.RESUME -> R.string.download_resume
        DownloadAction.CANCEL -> R.string.download_cancel
        DownloadAction.DELETE -> R.string.download_remove
    },
)

fun downloadActionIcon(action: DownloadAction): ImageVector = when (action) {
    DownloadAction.DOWNLOAD -> Icons.Filled.Download
    DownloadAction.PAUSE -> Icons.Filled.Pause
    DownloadAction.RESUME -> Icons.Filled.PlayArrow
    DownloadAction.CANCEL -> Icons.Filled.Close
    DownloadAction.DELETE -> Icons.Filled.Delete
}

/** Icon + TalkBack label for a row's state indicator, or null when there is none. */
fun downloadStatusIcon(status: DownloadStatus?): ImageVector? = when (status) {
    null, DownloadStatus.CANCELED -> null
    DownloadStatus.QUEUED, DownloadStatus.RUNNING -> Icons.Filled.Downloading
    DownloadStatus.PAUSED -> Icons.Filled.Pause
    DownloadStatus.FAILED -> Icons.Filled.ErrorOutline
    DownloadStatus.COMPLETED -> Icons.Filled.DownloadDone
}

@Composable
fun downloadStatusLabel(status: DownloadStatus?): String? = when (status) {
    null, DownloadStatus.CANCELED -> null
    DownloadStatus.QUEUED, DownloadStatus.RUNNING -> stringResource(R.string.download_downloading)
    DownloadStatus.PAUSED -> stringResource(R.string.download_paused)
    DownloadStatus.FAILED -> stringResource(R.string.download_failed)
    DownloadStatus.COMPLETED -> stringResource(R.string.download_completed)
}

/** The user-facing reason, never a raw exception string. */
@Composable
fun downloadFailureLabel(failure: DownloadFailure): String = stringResource(
    when (failure) {
        DownloadFailure.NETWORK -> R.string.download_failure_network
        DownloadFailure.TIMEOUT -> R.string.download_failure_timeout
        DownloadFailure.NOT_FOUND -> R.string.download_failure_not_found
        DownloadFailure.UNAUTHORIZED -> R.string.download_failure_unauthorized
        DownloadFailure.FORBIDDEN -> R.string.download_failure_forbidden
        DownloadFailure.SERVER -> R.string.download_failure_server
        DownloadFailure.STORAGE_FULL -> R.string.download_failure_storage_full
        DownloadFailure.INTEGRITY -> R.string.download_failure_integrity
        DownloadFailure.UNSUPPORTED -> R.string.download_failure_unsupported
        DownloadFailure.BLOCKED -> R.string.download_failure_blocked
        DownloadFailure.UNKNOWN -> R.string.download_failure_unknown
    },
)

/** "3 downloads · 42 MB" for the tab header and the Settings row. */
@Composable
fun downloadStorageLabel(storage: DownloadStorage): String {
    val count = pluralStringResource(
        R.plurals.downloads_count,
        storage.count,
        storage.count,
    )
    val size = Formatter.formatShortFileSize(LocalContext.current, storage.bytes)
    return stringResource(R.string.downloads_summary, count, size)
}
