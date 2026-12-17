package dev.daemonlogic.alphapulse.domain.adaptive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v1.1.3 Market Regime Engine (3-state Gaussian HMM equivalent). */
class MarketRegimeBddSpec {

    private fun calm(size: Int) = (0 until size).map { i ->
        if (i == size - 1) 0.0 else 0.0002 * kotlin.math.sin(i * 1.7)
    }

    private fun wild(size: Int) = (0 until size).map { i ->
        if (i == size - 1) -0.25 else 0.25 * kotlin.math.sin(i * 1.7)
    }

    @Test
    fun `given a quiet return series when fitted then the regime is mean reverting and reports Ready`() {
        val engine = MarketRegimeEngine()

        val state = engine.fit(calm(60))

        assertEquals(MarketRegimeState.MEAN_REVERTING, state)
        assertTrue(engine.isReady)
        assertEquals("Ready", engine.statusLabel)
        assertEquals(listOf(0.0, 0.0), engine.logReturnsFrom(listOf(100.0, 100.0, 100.0)))
    }

    @Test
    fun `given a wild series when fitted then the top state is high vol chop and variance order never swaps`() {
        val engine = MarketRegimeEngine()

        val state = engine.fit(wild(60))

        assertEquals(MarketRegimeState.HIGH_VOL_CHOP, state)
        assertEquals(
            listOf(
                MarketRegimeState.MEAN_REVERTING,
                MarketRegimeState.TRENDING,
                MarketRegimeState.HIGH_VOL_CHOP
            ),
            engine.labelByRank
        )
        assertEquals(engine.stateVariances.sorted(), engine.stateVariances)
    }
}
