package dev.daemonlogic.alphapulse.domain.presentation

import dev.daemonlogic.alphapulse.domain.strategy.StrategySignal

/**
 * C-90 — correlated rules are one view, not several confirmations.
 *
 * The quant board listed SMA cross, MA alignment, MACD, Supertrend, VWAP and Chaikin as
 * separate rows. Six SHORT rows read as six independent votes when several of them are the
 * same trend observation. Each row now names its cluster, and the collapsed view keeps a
 * bounded set instead of the whole stack.
 *
 * Spec Ref: §74 Quant Strategy Board, Directive §3, C-90
 */
enum class StrategyCluster(val label: String) {
    TREND("TREND"),
    MEAN_REVERSION("MEAN REVERSION"),
    BREAKOUT("BREAKOUT"),
    FLOW("FLOW")
}

object StrategyClusters {

    /** Maps a rule name to the observation it actually contributes. */
    fun of(strategyName: String): StrategyCluster {
        val name = strategyName.lowercase()
        return when {
            name.contains("vwap") || name.contains("mean") || name.contains("rsi") ||
                name.contains("bollinger") -> StrategyCluster.MEAN_REVERSION
            name.contains("flow") || name.contains("chaikin") || name.contains("obv") ||
                name.contains("volume") -> StrategyCluster.FLOW
            name.contains("breakout") || name.contains("range") || name.contains("donchian") ||
                name.contains("turtle") -> StrategyCluster.BREAKOUT
            else -> StrategyCluster.TREND
        }
    }

    /** The rows the collapsed board shows: active rules first, then the rest. */
    fun primaryRows(signals: List<StrategySignal>, limit: Int = 3): List<StrategySignal> {
        if (limit <= 0) return emptyList()
        val active = signals.filter { it.isActive }
        val rest = signals.filterNot { it.isActive }
        return (active + rest).take(limit)
    }

    /** How many rows each cluster contributes. */
    fun counts(signals: List<StrategySignal>): Map<StrategyCluster, Int> =
        signals.groupingBy { of(it.name) }.eachCount()
}
