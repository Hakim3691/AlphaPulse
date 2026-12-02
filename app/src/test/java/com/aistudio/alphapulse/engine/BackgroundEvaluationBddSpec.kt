package com.aistudio.alphapulse.engine

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * C-77 — the evaluation cycle survives the screen.
 *
 * The released build held only 23 price predictions after 8h45m because the ten-second
 * cycle lived in `viewModelScope` and stopped when the view model was cleared. The cycle
 * now belongs to a process-wide engine that the foreground service ticks; these
 * scenarios pin single-flight, the heartbeat and honest idle reporting.
 *
 * Spec Ref: §24 Persistent Background Engine, C-77
 */
class BackgroundEvaluationBddSpec {

    @Before
    fun setUp() = BackgroundEvaluationEngine.resetForTest()

    @After
    fun tearDown() = BackgroundEvaluationEngine.resetForTest()

    @Test
    fun `given two clocks ticking while one cycle is in flight then exactly one evaluation runs`() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var runs = 0
        BackgroundEvaluationEngine.register {
            runs++
            entered.complete(Unit)
            release.await()
        }

        val first = async(Dispatchers.Default) {
            BackgroundEvaluationEngine.tick(nowMs = 1_000L)
        }
        entered.await()
        val overlapping = BackgroundEvaluationEngine.tick(nowMs = 2_000L)
        release.complete(Unit)

        assertTrue(first.await())
        assertFalse(overlapping)
        assertEquals(1, runs)
    }

    @Test
    fun `given a completed cycle when the heartbeat is read then it counts the cycle`() = runBlocking {
        BackgroundEvaluationEngine.register { }

        assertTrue(BackgroundEvaluationEngine.tick(nowMs = 5_000L))

        val heartbeat = BackgroundEvaluationEngine.heartbeat.value
        assertEquals(1L, heartbeat.cycleCount)
        assertEquals(5_000L, heartbeat.lastCycleAtMs)
        assertTrue(heartbeat.hasRun)
        assertNull(heartbeat.lastError)
    }

    @Test
    fun `given no registered worker when the service ticks then it reports that nothing is running`() = runBlocking {
        val ran = BackgroundEvaluationEngine.tick(nowMs = 1_000L)

        assertFalse(ran)
        assertFalse(BackgroundEvaluationEngine.heartbeat.value.hasWorker)
        assertEquals(0L, BackgroundEvaluationEngine.heartbeat.value.cycleCount)
    }

    @Test
    fun `given a failing cycle when it is ticked then the error is recorded and the engine stays available`() = runBlocking {
        var attempts = 0
        BackgroundEvaluationEngine.register {
            attempts++
            if (attempts == 1) error("exchange unavailable")
        }

        assertFalse(BackgroundEvaluationEngine.tick(nowMs = 1_000L))
        assertEquals("exchange unavailable", BackgroundEvaluationEngine.heartbeat.value.lastError)

        assertTrue(BackgroundEvaluationEngine.tick(nowMs = 2_000L))
        assertEquals(1L, BackgroundEvaluationEngine.heartbeat.value.cycleCount)
        assertNull(BackgroundEvaluationEngine.heartbeat.value.lastError)
    }

    @Test
    fun `given the screen goes away when the worker is unregistered then the service cannot claim a cycle`() = runBlocking {
        BackgroundEvaluationEngine.register { }
        assertTrue(BackgroundEvaluationEngine.tick(nowMs = 1_000L))

        BackgroundEvaluationEngine.unregister()

        assertFalse(BackgroundEvaluationEngine.tick(nowMs = 2_000L))
        assertEquals(1L, BackgroundEvaluationEngine.heartbeat.value.cycleCount)
    }
}
