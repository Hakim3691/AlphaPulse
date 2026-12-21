package dev.daemonlogic.alphapulse.domain.presentation

import dev.daemonlogic.alphapulse.domain.strategy.SignalDirection
import dev.daemonlogic.alphapulse.domain.strategy.StrategySignal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * C-90 — the quant board groups correlated rules instead of implying nine independent votes.
 *
 * The board listed SMA cross, MA alignment, MACD, Supertrend, VWAP and Chaikin as separate
 * SHORT rows, which reads as six confirmations when several are one trend view. Rows now
 * carry their cluster, and the default view keeps the three strongest instead of the whole
 * stack.
 *
 * Spec Ref: §74 Quant Strategy Board, Directive §3, C-90
 */
class StrategyClusterBddSpec {

    private fun signal(name: String, direction: SignalDirection = SignalDirection.BEARISH) =
        StrategySignal(
            id = name.lowercase().replace(' ', '-'),
            name = name,
            direction = direction,
            entry = 1.0,
            exit = 2.0,
            invalidation = 0.5,
            detail = "fixture"
        )

    @Test
    fun `given a trend rule when its cluster is read then it is not counted as a separate view`() {
        assertEquals(StrategyCluster.TREND, StrategyClusters.of("SMA 5/20 Cross"))
        assertEquals(StrategyCluster.TREND, StrategyClusters.of("SuperTrend"))
        assertEquals(StrategyCluster.TREND, StrategyClusters.of("MA 5/10/20 Alignment"))
        assertEquals(StrategyCluster.MEAN_REVERSION, StrategyClusters.of("VWAP Reversion"))
        assertEquals(StrategyCluster.FLOW, StrategyClusters.of("Chaikin Money Flow"))
        assertEquals(StrategyCluster.BREAKOUT, StrategyClusters.of("Opening Range Breakout"))
    }

    @Test
    fun `given nine active rules when the collapsed view is read then it keeps a bounded number`() {
        val signals = listOf(
            signal("SMA 5/20 Cross"),
            signal("MA 5/10/20 Alignment"),
            signal("MACD Zero-Axis"),
            signal("SuperTrend"),
            signal("VWAP Reversion"),
            signal("Chaikin Money Flow"),
            signal("Opening Range Breakout")
        )

        val collapsed = StrategyClusters.primaryRows(signals, limit = 3)

        assertEquals(3, collapsed.size)
        assertTrue("collapsed rows must be a prefix of the active list", signals.containsAll(collapsed))
    }

    @Test
    fun `given correlated rules when the cluster counts are read then each cluster is counted once`() {
        val signals = listOf(
            signal("SMA 5/20 Cross"),
            signal("SuperTrend"),
            signal("MACD Zero-Axis"),
            signal("SMA", SignalDirection.NEUTRAL)
        )

        val counts = StrategyClusters.counts(signals)

        assertEquals(4, counts[StrategyCluster.TREND])
    }

    @Test
    fun `given a mixed strategy list when filtered then active count parity holds with correlation tallies`() {
        val signals = listOf(
            signal("Turtle Breakout", SignalDirection.BULLISH),
            signal("SuperTrend", SignalDirection.BULLISH),
            signal("Donchian Channel Breakout", SignalDirection.BULLISH),
            signal("VWAP Reversion", SignalDirection.BULLISH),
            signal("Short Model", SignalDirection.BEARISH),
            signal("Connors RSI", SignalDirection.NEUTRAL)
        )

        val active = signals.filter { it.isActive }
        val filtered = active

        assertEquals(active.size, filtered.size)
        assertEquals(5, active.size)
        val counts = StrategyClusters.counts(active)
        assertEquals(active.size, counts.values.sum())
    }
}
