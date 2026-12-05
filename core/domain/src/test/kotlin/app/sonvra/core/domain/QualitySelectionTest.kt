package app.sonvra.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QualitySelectionTest {

    private val lossy = SourceCapabilities(lossless = false)
    private val lossless = SourceCapabilities(lossless = true)

    @Test
    fun losslessIsNeverRequestedFromLossySource() {
        assertEquals(
            QualityLevel.HIGH,
            QualitySelection.effective(QualityLevel.LOSSLESS, lossy),
        )
        assertFalse(QualitySelection.available(QualityLevel.LOSSLESS, lossy))
    }

    @Test
    fun losslessIsKeptWhenSourceSupportsIt() {
        assertEquals(
            QualityLevel.LOSSLESS,
            QualitySelection.effective(QualityLevel.LOSSLESS, lossless),
        )
        assertTrue(QualitySelection.available(QualityLevel.LOSSLESS, lossless))
    }

    @Test
    fun lossyLevelsPassThroughUnchanged() {
        QualityLevel.entries
            .filter { it != QualityLevel.LOSSLESS }
            .forEach { level ->
                assertEquals(level, QualitySelection.effective(level, lossless))
                assertEquals(level, QualitySelection.effective(level, lossy))
                assertTrue(QualitySelection.available(level, lossy))
            }
    }
}
