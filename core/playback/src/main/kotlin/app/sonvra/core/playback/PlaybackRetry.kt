package app.sonvra.core.playback

/**
 * Auto-retry policy for expired stream URLs. A signed URL that returns 403 or
 * 410 is worth one fresh resolve; every other failure (network, 404, auth) is
 * not, and a second failure must reach the user instead of looping.
 */
object PlaybackRetry {

    fun shouldRefresh(issue: PlaybackIssue, alreadyRetried: Boolean): Boolean =
        !alreadyRetried && (issue.code == 403 || issue.code == 410)
}
