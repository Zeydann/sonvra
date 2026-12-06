package app.sonvra.core.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayRecordRuleTest {

    @Test
    fun localAndRemoteUseTheSameThreshold() {
        assertFalse(PlayRecordRule.qualifies(9_999L, 200_000L, ended = false))
        assertTrue(PlayRecordRule.qualifies(10_000L, 200_000L, ended = false))
    }

    @Test
    fun shortTrackCountsOnlyNearItsEnd() {
        assertFalse(PlayRecordRule.qualifies(3_000L, 5_000L, ended = false))
        assertTrue(PlayRecordRule.qualifies(4_500L, 5_000L, ended = true))
    }

    @Test
    fun unknownDurationStillNeedsTenSeconds() {
        assertFalse(PlayRecordRule.qualifies(9_000L, 0L, ended = false))
        assertTrue(PlayRecordRule.qualifies(10_000L, 0L, ended = false))
    }

    @Test
    fun endedLongTrackCountsFromNearTheEnd() {
        assertTrue(PlayRecordRule.qualifies(199_000L, 200_000L, ended = true))
        assertTrue(PlayRecordRule.qualifies(199_000L, 200_000L, ended = false))
    }

    @Test
    fun nothingCountsBeforePlaybackStarts() {
        assertFalse(PlayRecordRule.qualifies(0L, 200_000L, ended = true))
    }
}
