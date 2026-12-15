package dev.daemonlogic.alphapulse.engine

import dev.daemonlogic.alphapulse.data.model.MarketRegime

data class SimulationScenario(
    val id: String,
    val name: String,
    val regime: MarketRegime,
    val description: String,
    val expectedBehavior: String
)

class SimulationHarness {

    /**
     * C-97: eight scenarios, two per [MarketRegime]. The matrix is covered by regime, so
     * each regime has a continuation and an exhaustion reading instead of one sample the
     * operator had to generalise from.
     */
    val availableScenarios = listOf(
        SimulationScenario(
            id = "SCENARIO_SHORT_SQUEEZE",
            name = "Negative Funding Liquidation Squeeze",
            regime = MarketRegime.BULLISH_CONTINUATION,
            description = "Shorts crowded with negative funding (-0.025%). Price probes resistance and accelerates through stop pools.",
            expectedBehavior = "Proactive Support & Breakout Longs capture pre-move pain path; Short boards aggressively suppressed."
        ),
        SimulationScenario(
            id = "SCENARIO_BREAKOUT_TRAP",
            name = "False Breakout Wick & Immediate Trap",
            regime = MarketRegime.BALANCE,
            description = "Price pushes above range high on thin volume, then violently prints rejection wick and loses reclaim level.",
            expectedBehavior = "Fast soft-invalidation (under 4.5s) cuts Breakout Long; Reclaim Fade Short automatically activated."
        ),
        SimulationScenario(
            id = "SCENARIO_SPLIT_BIAS_PUMP",
            name = "Tactical Pump into Strategic Supply",
            regime = MarketRegime.TRANSITION,
            description = "15m tactical momentum pushes price into 4h heavy supply band. High tactical bias vs deeply negative strategic bias.",
            expectedBehavior = "Tactical long monetizes quickly at pivot; Strategic Resistance Short armed with heavy size at supply band."
        ),
        SimulationScenario(
            id = "SCENARIO_CASCADE_BREAKDOWN",
            name = "Support Failure Liquidation Cascade",
            regime = MarketRegime.BEARISH_CONTINUATION,
            description = "Price accepts below HTF support shelf with OI surging, triggering automated liquidations down to next floor.",
            expectedBehavior = "Support Long cancels immediately on acceptance below shelf; Breakdown Short slices fill and achieve target."
        ),
        SimulationScenario(
            id = "SCENARIO_VACUUM_GRIND",
            name = "Thin-Volume Grind Into Overhead Supply",
            regime = MarketRegime.BULLISH_CONTINUATION,
            description = "Trend continues on falling volume; price grinds to the resistance shelf without a stop run or a volume expansion.",
            expectedBehavior = "Support Long keeps its ladder; Breakout Long is refused for missing confirmation while supply holds."
        ),
        SimulationScenario(
            id = "SCENARIO_RANGE_SQUEEZE",
            name = "Volatility Squeeze at Range Midpoint",
            regime = MarketRegime.BALANCE,
            description = "Range compresses to a third of its average width with price parked away from both edges and OI building.",
            expectedBehavior = "Both edge boards stay planned and unfilled; the squeeze is reported instead of a forced entry."
        ),
        SimulationScenario(
            id = "SCENARIO_DISTRIBUTION_FADE",
            name = "Strategic Distribution Into Strength",
            regime = MarketRegime.TRANSITION,
            description = "Higher-timeframe bias turns negative while short-term momentum still prints higher highs into the supply band.",
            expectedBehavior = "Reclaim Fade Short activates at the band; the tactical long is cut at its pivot rather than chased."
        ),
        SimulationScenario(
            id = "SCENARIO_OI_FLUSH",
            name = "Open-Interest Long Flush",
            regime = MarketRegime.BEARISH_CONTINUATION,
            description = "Open interest built on longs unwinds in one candle; price slices through the demand shelf without a reclaim attempt.",
            expectedBehavior = "Breakdown Short fills its stop ladder; Support Long is suppressed before its resting slices can be touched."
        )
    )

    /**
     * C-84/C-97: coverage is counted by regime, not by card. Eight scenarios cover four
     * regimes twice each; the tab states that instead of leaving the list to be read as
     * either truncated or padded.
     */
    val regimeCoverage: Map<MarketRegime, List<SimulationScenario>>
        get() = availableScenarios.groupBy { it.regime }

    /**
     * v1.0.57 audit fix (item 5): a one-line legend mapping every regime to its
     * scenarios, printed under the coverage line so the eight cards read as a
     * 4-regime x 2 matrix instead of eight unrelated replays.
     */
    fun regimeLegend(): String =
        regimeCoverage.entries.joinToString(" · ") { (regime, list) ->
            "${regime.label}: ${list.joinToString(", ") { it.name }}"
        }

    fun coverageLabel(): String {
        val covered = regimeCoverage.count { it.value.isNotEmpty() }
        val total = MarketRegime.entries.size
        return "${availableScenarios.size} scenarios · $covered/$total regimes covered"
    }

    /**
     * C-80: the card names the coin the replay will use, so a scenario cannot be read as
     * a generic demo detached from the selected market.
     */
    fun cardTitle(scenario: SimulationScenario, symbol: String?): String {
        val coin = symbol?.trim()?.takeIf { it.isNotEmpty() } ?: "no coin selected"
        return "${scenario.name} · $coin"
    }

    /**
     * C-80: each scenario replays its own deterministic history, so two cards cannot
     * produce the same result from the same candles.
     */
    fun seedFor(scenarioId: String): Long {
        var seed = dev.daemonlogic.alphapulse.engine.ReplayEngine.DEFAULT_SEED
        scenarioId.forEach { char -> seed = seed * 31 + char.code }
        return seed
    }

    /**
     * §37: the harness defines scenarios structurally only. Metrics are never emitted
     * from literals — [dev.daemonlogic.alphapulse.ui.MainViewModel.runSimulationScenario] replays the
     * scenario over persisted candle history via ReplayEngine, and degrades honestly
     * (neutral metrics + audit note) when history is insufficient.
     */
}
