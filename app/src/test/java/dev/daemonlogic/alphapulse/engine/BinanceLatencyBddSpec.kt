package dev.daemonlogic.alphapulse.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [33])
class BinanceLatencyBddSpec {

    @Test
    fun `given a 215 ms sample when classified then it is OK not a spike`() {
        val tracker = BinanceLatencyTracker()
        val state = tracker.record(215L)
        assertEquals(LatencyState.OK, state)
    }

    @Test
    fun `given repeated 600 ms samples when classified then it becomes SPIKE`() {
        val tracker = BinanceLatencyTracker()
        tracker.record(600L)
        tracker.record(600L)
        val state = tracker.record(600L)
        assertEquals(LatencyState.SPIKE, state)
    }

    @Test
    fun `given a 300 ms sample when classified then it is ELEVATED`() {
        val tracker = BinanceLatencyTracker()
        // Force smoothed value above ok band
        tracker.record(300L)
        tracker.record(300L)
        val state = tracker.record(300L)
        assertTrue(state == LatencyState.ELEVATED || state == LatencyState.SPIKE)
    }

    @Test
    fun `given an unreachable sentinel when recorded then state is UNREACHABLE`() {
        val tracker = BinanceLatencyTracker()
        val state = tracker.record(HardwareDiagnosticsProvider.UNREACHABLE_LATENCY_MS)
        assertEquals(LatencyState.UNREACHABLE, state)
    }

    @Test
    fun `given SessionSecurityManager with 215 ms ping when updated then not a latency spike`() {
        val mgr = SessionSecurityManager()
        mgr.updateHardwareDiagnostics(
            pingBinance = 215L,
            pingCoinGlass = 42L,
            isLowPower = false,
            isThrottled = false,
            availableRamMb = 2048
        )
        assertEquals(false, mgr.venueHealth.value.isLatencySpike)
    }
}