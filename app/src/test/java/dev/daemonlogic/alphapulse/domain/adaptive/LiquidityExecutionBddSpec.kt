package dev.daemonlogic.alphapulse.domain.adaptive

import dev.daemonlogic.alphapulse.domain.quant.DepthTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v1.1.3 Liquidity Execution Engine (DeepLOB micro-pressure + execution mode). */
class LiquidityExecutionBddSpec {

    private fun levels(quantity: Double) =
        (1..12).map { DepthTier(100.0 + it * 0.1, quantity) }

    @Test
    fun `given a one-sided deep bid book when assessed then bid absorption recommends passive maker`() {
        val read = LiquidityExecutionEngine.assess(levels(10.0), levels(1.0))

        assertEquals(MicroPressure.BID_ABSORPTION, read.pressure)
        assertEquals(ExecutionMode.PASSIVE_MAKER, read.executionMode)
    }

    @Test
    fun `given an empty book when assessed then entry is delayed instead of invented`() {
        val read = LiquidityExecutionEngine.assess(emptyList(), emptyList())

        assertEquals(ExecutionMode.DELAY_ENTRY, read.executionMode)
        assertEquals(MicroPressure.NEUTRAL, read.pressure)
        assertTrue(read.sweepRisk >= AdaptiveConfig.L2_SWEEP_RISK_THRESHOLD)
    }
}
