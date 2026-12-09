package app.sonvra.ui.player

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerTransitionsTest {

    @Test
    fun backTransformClampsOutOfRangeProgress() {
        val start = PlayerTransitions.backTransform(-0.4f)
        assertEquals(1f, start.scale, 0.0001f)
        assertEquals(0f, start.translationDp, 0.0001f)
        assertEquals(0f, start.cornerDp, 0.0001f)

        val end = PlayerTransitions.backTransform(1.5f)
        assertEquals(1f - PlayerTransitions.BACK_SCALE_DELTA, end.scale, 0.0001f)
        assertEquals(PlayerTransitions.BACK_TRANSLATION_DP, end.translationDp, 0.0001f)
        assertEquals(PlayerTransitions.PLAYER_COLLAPSED_CORNER_DP, end.cornerDp, 0.0001f)
    }

    @Test
    fun backTransformPreservesLargerTransitionCornerRadius() {
        val midTransition = PlayerTransitions.backTransform(backProgress = 0.25f, transitionCornerDp = 24f)
        assertEquals(24f, midTransition.cornerDp, 0.0001f)

        val deepBack = PlayerTransitions.backTransform(backProgress = 0.9f, transitionCornerDp = 4f)
        assertEquals(PlayerTransitions.PLAYER_COLLAPSED_CORNER_DP * 0.9f, deepBack.cornerDp, 0.0001f)
    }

    @Test
    fun cornerRadiusMatchesCollapsedAndExpandedStates() {
        assertEquals(0.dp, PlayerTransitions.cornerRadiusDp(isVisible = true))
        assertEquals(PlayerTransitions.PLAYER_COLLAPSED_CORNER_DP.dp, PlayerTransitions.cornerRadiusDp(isVisible = false))
    }
}
