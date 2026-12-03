package com.aistudio.alphapulse.engine

import com.aistudio.alphapulse.data.model.MarketRegime

data class SimulationScenario(
    val id: String,
    val name: String,
    val regime: MarketRegime,
    val description: String,
    val expectedBehavior: String
)

class SimulationHarness {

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
        )
    )

    /**
     * C-84: the list is the complete regime matrix, one scenario per [MarketRegime]. The
     * Replay tab states that coverage so four cards cannot read as a truncated harness.
     */
    val regimeCoverage: Map<MarketRegime, SimulationScenario>
        get() = availableScenarios.associateBy { it.regime }

    fun coverageLabel(): String {
        val covered = regimeCoverage.size
        val total = MarketRegime.entries.size
        return "$covered scenarios · one per regime ($covered/$total)"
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
        var seed = com.aistudio.alphapulse.engine.ReplayEngine.DEFAULT_SEED
        scenarioId.forEach { char -> seed = seed * 31 + char.code }
        return seed
    }

    /**
     * §37: the harness defines scenarios structurally only. Metrics are never emitted
     * from literals — [com.aistudio.alphapulse.ui.MainViewModel.runSimulationScenario] replays the
     * scenario over persisted candle history via ReplayEngine, and degrades honestly
     * (neutral metrics + audit note) when history is insufficient.
     */
}
