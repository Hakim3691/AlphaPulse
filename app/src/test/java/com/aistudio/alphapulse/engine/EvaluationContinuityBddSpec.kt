package dev.daemonlogic.alphapulse.engine

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/**
 * C-92 — the session clock no longer implies continuous analysis.
 *
 * The header read `SESSION: 47:59:04` while the prediction ledger had a nine-hour hole
 * (13:17 to 22:35). Uptime is a real measurement; it is now accompanied by the evaluation
 * heartbeat's last gap.
 *
 * Spec Ref: §24 Persistent Background Engine, C-71, C-77, C-92
 */
class EvaluationContinuityBddSpec {

    @Before
    fun setUp() = BackgroundEvaluationEngine.resetForTest()

    @After
    fun tearDown() = BackgroundEvaluationEngine.resetForTest()

    @Test
    fun `given a nine hour silence when the next cycle runs then the heartbeat records the gap`() = runBlocking {
        BackgroundEvaluationEngine.register { }
        val first = 1_000_000L
        val second = first + 9 * 60 * 60 * 1000L

        assertTrue(BackgroundEvaluationEngine.tick(nowMs = first))
        assertTrue(BackgroundEvaluationEngine.tick(nowMs = second))

        val heartbeat = BackgroundEvaluationEngine.heartbeat.value
        assertTrue(
            "the interruption must be recorded (gap=${heartbeat.lastGapMs})",
            heartbeat.lastGapMs >= 9 * 60 * 60 * 1000L
        )
        val label = EvaluationContinuity.label(heartbeat, nowMs = second)
        assertTrue(label!!.contains("GAP"))
        assertTrue(label.contains("9h"))
    }

    @Test
    fun `given back to back cycles when continuity is read then no gap is claimed`() = runBlocking {
        BackgroundEvaluationEngine.register { }
        assertTrue(BackgroundEvaluationEngine.tick(nowMs = 1_000_000L))
        assertTrue(BackgroundEvaluationEngine.tick(nowMs = 1_010_000L))

        assertNull(EvaluationContinuity.label(BackgroundEvaluationEngine.heartbeat.value, 1_010_000L))
    }

    @Test
    fun `given nothing has run when continuity is read then nothing is claimed`() {
        assertNull(EvaluationContinuity.label(BackgroundEvaluationEngine.heartbeat.value, 5_000L))
    }
}
