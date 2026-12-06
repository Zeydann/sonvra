package app.sonvra.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadMachineTest {

    private val all = DownloadStatus.entries

    @Test
    fun everyLegalTransitionIsListedAndIllegalOnesRejected() {
        val legal = mapOf(
            DownloadStatus.QUEUED to setOf(
                DownloadStatus.RUNNING,
                DownloadStatus.PAUSED,
                DownloadStatus.FAILED,
                DownloadStatus.CANCELED,
            ),
            DownloadStatus.RUNNING to setOf(
                DownloadStatus.PAUSED,
                DownloadStatus.FAILED,
                DownloadStatus.COMPLETED,
                DownloadStatus.CANCELED,
            ),
            DownloadStatus.PAUSED to setOf(
                DownloadStatus.RUNNING,
                DownloadStatus.QUEUED,
                DownloadStatus.FAILED,
                DownloadStatus.CANCELED,
            ),
            DownloadStatus.FAILED to setOf(
                DownloadStatus.QUEUED,
                DownloadStatus.RUNNING,
                DownloadStatus.CANCELED,
            ),
            DownloadStatus.COMPLETED to setOf(
                DownloadStatus.QUEUED,
                DownloadStatus.CANCELED,
            ),
            DownloadStatus.CANCELED to emptySet(),
        )
        all.forEach { from ->
            all.forEach { to ->
                val expected = to in legal.getValue(from)
                assertEquals(
                    "transition $from -> $to",
                    expected,
                    DownloadMachine.canTransition(from, to),
                )
                assertEquals(
                    "transition result $from -> $to",
                    if (expected) to else null,
                    DownloadMachine.transition(from, to),
                )
            }
        }
    }

    @Test
    fun canceledIsTerminal() {
        all.forEach { to ->
            assertFalse(DownloadMachine.canTransition(DownloadStatus.CANCELED, to))
            assertNull(DownloadMachine.transition(DownloadStatus.CANCELED, to))
        }
        assertTrue(DownloadMachine.isTerminal(DownloadStatus.CANCELED))
    }

    @Test
    fun completedDoesNotRestartDirectly() {
        assertFalse(DownloadMachine.canTransition(DownloadStatus.COMPLETED, DownloadStatus.RUNNING))
        assertTrue(DownloadMachine.canTransition(DownloadStatus.COMPLETED, DownloadStatus.QUEUED))
        assertTrue(DownloadMachine.isTerminal(DownloadStatus.COMPLETED))
    }

    @Test
    fun pauseAndResumeOnlyWhereMeaningful() {
        assertTrue(DownloadMachine.canPause(DownloadStatus.QUEUED))
        assertTrue(DownloadMachine.canPause(DownloadStatus.RUNNING))
        assertFalse(DownloadMachine.canPause(DownloadStatus.PAUSED))
        assertFalse(DownloadMachine.canPause(DownloadStatus.FAILED))
        assertFalse(DownloadMachine.canPause(DownloadStatus.COMPLETED))
        assertFalse(DownloadMachine.canPause(DownloadStatus.CANCELED))

        assertTrue(DownloadMachine.canResume(DownloadStatus.PAUSED))
        assertTrue(DownloadMachine.canResume(DownloadStatus.FAILED))
        assertFalse(DownloadMachine.canResume(DownloadStatus.RUNNING))
        assertFalse(DownloadMachine.canResume(DownloadStatus.CANCELED))
    }
}
