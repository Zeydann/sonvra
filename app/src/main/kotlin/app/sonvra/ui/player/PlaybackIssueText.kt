package app.sonvra.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.sonvra.R
import app.sonvra.core.playback.PlaybackIssue
import app.sonvra.core.playback.PlaybackIssueKind

/** Friendly playback copy; ExoPlayer's exception text never reaches the UI. */
@Composable
fun playbackIssueText(issue: PlaybackIssue): String = when (issue.kind) {
    PlaybackIssueKind.NETWORK -> stringResource(R.string.playback_error_network)
    PlaybackIssueKind.TIMEOUT -> stringResource(R.string.playback_error_timeout)
    PlaybackIssueKind.UNAUTHORIZED -> stringResource(R.string.playback_error_unauthorized)
    PlaybackIssueKind.FORBIDDEN -> stringResource(R.string.playback_error_forbidden)
    PlaybackIssueKind.NOT_FOUND -> stringResource(R.string.playback_error_not_found)
    PlaybackIssueKind.SERVER -> stringResource(R.string.playback_error_server)
    PlaybackIssueKind.SOURCE_UNAVAILABLE -> stringResource(R.string.playback_error_source)
    PlaybackIssueKind.UNKNOWN -> stringResource(R.string.playback_error_unknown)
}
