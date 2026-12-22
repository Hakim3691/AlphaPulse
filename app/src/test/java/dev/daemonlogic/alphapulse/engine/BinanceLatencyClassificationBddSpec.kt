package dev.daemonlogic.alphapulse.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [33])
class BinanceLatencyClassificationBddSpec {

    @Test
    fun `given 100 ms when classified then OK`() {
        assertEquals(LatencyState.OK, HardwareDiagnosticsProvider.classifyBinanceLatency(100L))
    }

    @Test
    fun `given 300 ms when classified then ELEVATED`() {
        assertEquals(LatencyState.ELEVATED, HardwareDiagnosticsProvider.classifyBinanceLatency(300L))
    }

    @Test
    fun `given 600 ms when classified then SPIKE`() {
        assertEquals(LatencyState.SPIKE, HardwareDiagnosticsProvider.classifyBinanceLatency(600L))
    }

    @Test
    fun `given unreachable sentinel when classified then UNREACHABLE`() {
        assertEquals(
            LatencyState.UNREACHABLE,
            HardwareDiagnosticsProvider.classifyBinanceLatency(HardwareDiagnosticsProvider.UNREACHABLE_LATENCY_MS)
        )
    }

    @Test
    fun `given rate-limited sentinel when classified then UNREACHABLE`() {
        assertEquals(
            LatencyState.UNREACHABLE,
            HardwareDiagnosticsProvider.classifyBinanceLatency(HardwareDiagnosticsProvider.RATE_LIMITED_LATENCY_MS)
        )
    }

    @Test
    fun `given a success body when checked then isCoinGlassSuccess is true`() {
        assertTrue(HardwareDiagnosticsProvider.isCoinGlassSuccess("""{"code":"0","msg":"success"}"""))
        assertTrue(HardwareDiagnosticsProvider.isCoinGlassSuccess("""{"code":0,"msg":"success"}"""))
    }

    @Test
    fun `given a non-zero code body when checked then isCoinGlassSuccess is false`() {
        assertFalse(HardwareDiagnosticsProvider.isCoinGlassSuccess("""{"code":"401","msg":"no"}"""))
    }
}