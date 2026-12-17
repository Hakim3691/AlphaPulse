package dev.daemonlogic.alphapulse.domain.ml

import dev.daemonlogic.alphapulse.domain.quant.KlineData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v1.1.3 W6 Candlestick Engine structure reads. */
class CandlestickPatternEngineBddSpec {

    private fun bar(open: Double, high: Double, low: Double, close: Double) =
        KlineData(0L, open, high, low, close, 100.0, 100.0, 50.0)

    @Test
    fun `given fewer than two bars when read then no pattern is invented`() {
        assertNull(CandlestickPatternEngine.read(emptyList()))
        assertNull(CandlestickPatternEngine.read(listOf(bar(10.0, 11.0, 9.0, 10.5))))
    }

    @Test
    fun `given a bearish bar followed by a larger bullish bar when read then it is a bullish engulfing`() {
        val read = CandlestickPatternEngine.read(
            listOf(bar(10.5, 10.7, 9.8, 10.0), bar(9.9, 10.9, 9.8, 10.8))
        )

        assertEquals("bullish_engulfing", read?.pattern)
        assertEquals(1.0, read?.direction ?: 0.0, 1e-9)
    }

    @Test
    fun `given a strong down bar when drift is computed then it is negative and finite`() {
        val drift = CandlestickPatternEngine.driftPerMinute(
            listOf(bar(11.0, 11.1, 10.0, 10.05)),
            realizedVolatility = 0.02
        )

        assertTrue(drift.isFinite())
        assertTrue(drift <= 0.0)
    }
}
