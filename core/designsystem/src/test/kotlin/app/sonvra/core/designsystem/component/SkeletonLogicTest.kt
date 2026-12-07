package app.sonvra.core.designsystem.component

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SkeletonLogicTest {

    @Test
    fun `shimmer needs both loading and enabled animators`() {
        assertTrue(SkeletonLogic.shimmerEnabled(loading = true, animatorsEnabled = true))
        assertFalse(SkeletonLogic.shimmerEnabled(loading = true, animatorsEnabled = false))
        assertFalse(SkeletonLogic.shimmerEnabled(loading = false, animatorsEnabled = true))
        assertFalse(SkeletonLogic.shimmerEnabled(loading = false, animatorsEnabled = false))
    }
}
