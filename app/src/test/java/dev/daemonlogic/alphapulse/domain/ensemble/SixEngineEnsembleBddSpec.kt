package dev.daemonlogic.alphapulse.domain.ensemble

import dev.daemonlogic.alphapulse.domain.quant.ModelState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.1.3 six-engine ensemble (W1–W6).
 *
 * Given W4 Price Engine (Chronos-3), W5 Trajectory Engine (TimesFM-3.0) and
 * W6 Candlestick Engine (Kronos-small), when the mounted set changes, then the
 * active members are renormalised to ΣW = 1.000 and an unmounted W6 keeps 0.000.
 */
class SixEngineEnsembleBddSpec {

    private fun ModelState.total(): Double =
        weightK + weightP + weightAlpha + weight4 + weight5 + weight6

    @Test
    fun `given all three external engines are mounted when rebalanced then six members sum to one and W6 gets ten percent`() {
        val state = ModelState()

        EnsembleWeighting.rebalanceForMountedModels(state, listOf("chronos", "timesfm", "kronos"))

        assertEquals(6, EnsembleWeighting.activeModelCount(listOf("chronos", "timesfm", "kronos")))
        assertEquals(1.0, state.total(), 1e-9)
        assertEquals(0.10, state.weight4, 1e-9)
        assertEquals(0.10, state.weight5, 1e-9)
        assertEquals(0.10, state.weight6, 1e-9)
        assertEquals(0.70, state.weightK + state.weightP + state.weightAlpha, 1e-9)
        assertEquals("HEXA-FACTOR ENSEMBLE TARGET FORECASTS", EnsembleWeighting.forecastTitle(6))
        assertEquals("Hexa-Factor", EnsembleWeighting.modelTypeLabel(6))
        assertTrue(EnsembleWeighting.formula(6).contains("W6·M6(t)"))
    }

    @Test
    fun `given Kronos weights are not downloaded when rebalanced then W6 stays zero and the formula still prints six terms`() {
        val state = ModelState()

        EnsembleWeighting.rebalanceForMountedModels(state, listOf("chronos", "timesfm"))

        assertEquals(0.0, state.weight6, 0.0)
        assertEquals(5, EnsembleWeighting.activeModelCount(listOf("chronos", "timesfm")))
        val labels = EnsembleWeighting.activeMembers(listOf("chronos", "timesfm")).map { it.modelLabel }
        assertEquals(
            listOf("Momentum Engine", "Context Engine", "Anomaly Engine", "Price Engine", "Trajectory Engine"),
            labels
        )
    }

    @Test
    fun `given the labels when the ensemble is read then W4 is Price Engine and W6 is Candlestick Engine`() {
        val members = EnsembleWeighting.activeMembers(listOf("chronos", "timesfm", "kronos"))

        assertEquals("W4", members[3].weightSymbol)
        assertEquals("Price Engine", members[3].modelLabel)
        assertEquals("W5", members[4].weightSymbol)
        assertEquals("Trajectory Engine", members[4].modelLabel)
        assertEquals("W6", members[5].weightSymbol)
        assertEquals("Candlestick Engine", members[5].modelLabel)
    }

    @Test
    fun `given a mounted W6 when AdamW rewards it then weight6 rises and the six shares stay normalised`() {
        val state = ModelState()
        EnsembleWeighting.rebalanceForMountedModels(state, listOf("chronos", "timesfm", "kronos"))
        val before = state.weight6

        EnsembleWeighting.applyAdamWStep(
            state = state,
            errorMu = 1e-3,
            muK = 1e-4,
            muP = 1e-4,
            muAlpha = 1e-4,
            muW4 = 1e-4,
            muW5 = 1e-4,
            step = 1,
            muW6 = 5e-4
        )

        assertTrue("W6 share must grow: $before -> ${state.weight6}", state.weight6 > before)
        assertEquals(1.0, state.total(), 1e-9)
    }

    @Test
    fun `given a mounted W6 when MWU runs then its share is updated with the other active members`() {
        val state = ModelState()
        EnsembleWeighting.rebalanceForMountedModels(state, listOf("chronos", "timesfm", "kronos"))

        EnsembleWeighting.applyMultiplicativeWeightsUpdate(
            state = state,
            squaredErrors = mapOf(
                EnsembleWeighting.MOMENTUM_ID to 4.0,
                EnsembleWeighting.TRANSFORMER_ID to 0.01,
                EnsembleWeighting.ALPHA_ID to 0.01,
                EnsembleWeighting.CHRONOS_ID to 0.01,
                EnsembleWeighting.TIMESFM_ID to 0.01,
                EnsembleWeighting.KRONOS_ID to 0.0
            )
        )

        assertEquals(1.0, state.total(), 1e-9)
        assertTrue("W6 must gain relative share", state.weight6 > 0.10)
        assertEquals("Adaptive MWU Active", state.mode)
    }

    @Test
    fun `given all six members mounted when MWU floors the worst member then no engine is stuck at zero and sigma is one`() {
        val state = ModelState()
        EnsembleWeighting.rebalanceForMountedModels(state, listOf("chronos", "timesfm", "kronos"))

        EnsembleWeighting.applyMultiplicativeWeightsUpdate(
            state = state,
            squaredErrors = mapOf(
                EnsembleWeighting.MOMENTUM_ID to 100.0,
                EnsembleWeighting.TRANSFORMER_ID to 0.01,
                EnsembleWeighting.ALPHA_ID to 0.01,
                EnsembleWeighting.CHRONOS_ID to 0.01,
                EnsembleWeighting.TIMESFM_ID to 0.01,
                EnsembleWeighting.KRONOS_ID to 0.01
            )
        )

        val shares = listOf(state.weightK, state.weightP, state.weightAlpha, state.weight4, state.weight5, state.weight6)
        assertEquals(1.0, shares.sum(), 1e-9)
        assertTrue("Every active member must stay above the floor: $shares", shares.all { it > 0.0 })
    }
}
