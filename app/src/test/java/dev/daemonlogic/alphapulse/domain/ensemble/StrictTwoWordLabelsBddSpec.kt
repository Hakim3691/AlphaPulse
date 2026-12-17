package dev.daemonlogic.alphapulse.domain.ensemble

import dev.daemonlogic.alphapulse.domain.quant.ModelState
import org.junit.Assert.assertEquals
import org.junit.Test

/** BDD spec for v1.1.5: strict 2-word UI labels. */
class StrictTwoWordLabelsBddSpec {

    @Test
    fun `ensemble exact labels match`() {
        val members = EnsembleWeighting.activeMembers(
            listOf("chronos", "timesfm", "kronos")
        )
        val labels = members.map { it.modelLabel }
        assertEquals(listOf(
            "Momentum Engine",
            "Context Engine",
            "Anomaly Engine",
            "Price Engine",
            "Trajectory Engine",
            "Candlestick Engine"
        ), labels)
    }

    @Test
    fun `auxiliary exact labels match`() {
        assertEquals("AI Decision Engine", EnsembleWeighting.AI_DECISION_ENGINE)
        assertEquals("Deterministic Fallback", EnsembleWeighting.DETERMINISTIC_FALLBACK)
        assertEquals("Market Regime Engine", EnsembleWeighting.MARKET_REGIME_ENGINE)
        assertEquals("News Catalyst Engine", EnsembleWeighting.NEWS_CATALYST_ENGINE)
        assertEquals("Liquidity Execution Engine", EnsembleWeighting.LIQUIDITY_EXECUTION_ENGINE)
    }

    @Test
    fun `W6 unmounted stays zero and ΣW normalises`() {
        val state = ModelState()
        EnsembleWeighting.rebalanceForMountedModels(state, listOf("chronos", "timesfm"))

        assertEquals(0.0, state.weight6, 0.0)
        val total = state.weightK + state.weightP + state.weightAlpha + state.weight4 + state.weight5 + state.weight6
        assertEquals(1.0, total, 1e-9)
    }
}