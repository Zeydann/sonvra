package app.sonvra.core.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackRetryTest {

    @Test
    fun forbiddenAndGoneTriggerOneFreshResolve() {
        assertTrue(PlaybackRetry.shouldRefresh(PlaybackIssue(PlaybackIssueKind.FORBIDDEN, 403), false))
        assertTrue(PlaybackRetry.shouldRefresh(PlaybackIssue(PlaybackIssueKind.NOT_FOUND, 410), false))
    }

    @Test
    fun aSecondFailureIsNotRetriedAgain() {
        assertFalse(PlaybackRetry.shouldRefresh(PlaybackIssue(PlaybackIssueKind.FORBIDDEN, 403), true))
        assertFalse(PlaybackRetry.shouldRefresh(PlaybackIssue(PlaybackIssueKind.NOT_FOUND, 410), true))
    }

    @Test
    fun otherErrorsDoNotRefreshTheUrl() {
        assertFalse(PlaybackRetry.shouldRefresh(PlaybackIssue(PlaybackIssueKind.NETWORK), false))
        assertFalse(PlaybackRetry.shouldRefresh(PlaybackIssue(PlaybackIssueKind.TIMEOUT), false))
        assertFalse(PlaybackRetry.shouldRefresh(PlaybackIssue(PlaybackIssueKind.NOT_FOUND, 404), false))
        assertFalse(PlaybackRetry.shouldRefresh(PlaybackIssue(PlaybackIssueKind.UNAUTHORIZED, 401), false))
    }
}
