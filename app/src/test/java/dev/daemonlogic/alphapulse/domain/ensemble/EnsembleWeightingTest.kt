package dev.daemonlogic.alphapulse.domain.ensemble

import dev.daemonlogic.alphapulse.domain.quant.ModelState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EnsembleWeightingTest {

    private fun ModelState.sum(): Double =
        weightK + weightP + weightAlpha + weight4 + weight5 + weight6

    @Test
    fun `baseline ensemble is tri-factor with unit total`() {
        val state = ModelState()

        assertEquals(3, EnsembleWeighting.activeModelCount(emptyList()))
        assertEquals(3, EnsembleWeighting.weightVector(state, emptyList()).size)
        assertEquals(1.0, state.sum(), 1e-9)
        assertEquals("TRI-FACTOR ENSEMBLE TARGET FORECASTS", EnsembleWeighting.forecastTitle(3))
    }

    @Test
    fun `mounting chronos expands to quad-factor and keeps weights normalised`() {
        val state = ModelState()
        EnsembleWeighting.rebalanceForMountedModels(state, listOf("chronos"))

        assertEquals(4, EnsembleWeighting.activeModelCount(listOf("chronos")))
        assertEquals(4, EnsembleWeighting.weightVector(state, listOf("chronos")).size)
        assertEquals(1.0, state.sum(), 1e-9)
        assertEquals(0.10, state.weight4, 1e-9)
        assertEquals(0.90, state.weightK + state.weightP + state.weightAlpha, 1e-9)
        // Core split is preserved while the budget shrinks.
        assertEquals(0.30 / 0.35, state.weightK / state.weightP, 1e-9)
        assertEquals("QUAD-FACTOR ENSEMBLE TARGET FORECASTS", EnsembleWeighting.forecastTitle(4))
    }

    @Test
    fun `mounting both models expands to penta-factor`() {
        val state = ModelState()
        EnsembleWeighting.rebalanceForMountedModels(state, listOf("chronos", "timesfm"))

        assertEquals(5, EnsembleWeighting.activeModelCount(listOf("chronos", "timesfm")))
        assertEquals(1.0, state.sum(), 1e-9)
        assertEquals(0.10, state.weight4, 1e-9)
        assertEquals(0.10, state.weight5, 1e-9)
        assertEquals(0.80, state.weightK + state.weightP + state.weightAlpha, 1e-9)
        assertEquals("PENTA-FACTOR ENSEMBLE TARGET FORECASTS", EnsembleWeighting.forecastTitle(5))
    }

    @Test
    fun `rebalance is idempotent`() {
        val state = ModelState()
        EnsembleWeighting.rebalanceForMountedModels(state, listOf("timesfm"))
        val firstK = state.weightK
        val firstP = state.weightP
        val firstA = state.weightAlpha

        EnsembleWeighting.rebalanceForMountedModels(state, listOf("timesfm"))

        assertEquals(firstK, state.weightK, 1e-9)
        assertEquals(firstP, state.weightP, 1e-9)
        assertEquals(firstA, state.weightAlpha, 1e-9)
        assertEquals(0.0, state.weight4, 1e-9)
        assertEquals(0.10, state.weight5, 1e-9)
    }

    @Test
    fun `mounted ids are canonical regardless of input order or case`() {
        assertEquals(
            listOf("chronos", "timesfm"),
            EnsembleWeighting.mountedExtraIds(listOf("TIMESFM", "Chronos"))
        )
        assertEquals(listOf("timesfm"), EnsembleWeighting.mountedExtraIds(listOf("timesfm", "unknown")))
    }

    @Test
    fun `formula lists every active term`() {
        assertTrue(
            EnsembleWeighting.formula(3)
                .contains("W1·M1(t) + W2·M2(t) + W3·M3(t)")
        )
        assertTrue(
            EnsembleWeighting.formula(5)
                .contains("W1·M1(t) + W2·M2(t) + W3·M3(t) + W4·M4(t) + W5·M5(t)")
        )
        assertTrue(EnsembleWeighting.formula(4).contains("[ΣW = 1.000]"))
        assertTrue(!EnsembleWeighting.formula(4).contains("W5"))
    }

    @Test
    fun `weight vector exposes values keyed to each member`() {
        val state = ModelState(weightK = 0.4, weightP = 0.15, weightAlpha = 0.45)
        EnsembleWeighting.rebalanceForMountedModels(state, listOf("chronos"))
        val vector = EnsembleWeighting.weightVector(state, listOf("chronos"))

        assertEquals(listOf("W1", "W2", "W3", "W4"), vector.map { it.member.weightSymbol })
        assertEquals(0.10, vector.last().weight, 1e-9)
        assertEquals(1.0, vector.sumOf { it.weight }, 1e-9)
        assertEquals("Price Engine", vector.last().member.modelLabel)
    }

    @Test
    fun `W1 to W5 weights normalize to sum 1 when engines mount`() {
        // W1 (Momentum), W2 (Context), W3 (Anomaly), W4 (Price), W5 (Trajectory)
        // Defaults: weightK=0.30, weightP=0.35, weightAlpha=0.35, weight4=0.0, weight5=0.0
        val state = ModelState()
        // Mount all 5 engines
        EnsembleWeighting.rebalanceForMountedModels(state, listOf("chronos", "timesfm", "anomaly", "pattern", "trajectory"))
        val vector = EnsembleWeighting.weightVector(state, listOf("chronos", "timesfm", "anomaly", "pattern", "trajectory"))

        // All 5 weights should be present and sum to 1.0
        assertEquals(5, vector.size)
        assertEquals(1.0, vector.sumOf { it.weight }, 1e-9)

        // Each weight should be positive and the core engines retain their relative split
        assertTrue(vector.any { it.weight > 0.0 })
        // W1 (Momentum Engine) should have a non-zero weight
        assertTrue(vector.filter { it.member.weightSymbol == "W1" }.any { it.weight > 0.0 })
        // W2 (Context Engine) should have a non-zero weight
        assertTrue(vector.filter { it.member.weightSymbol == "W2" }.any { it.weight > 0.0 })
        // W3 (Anomaly Engine) should have a non-zero weight
        assertTrue(vector.filter { it.member.weightSymbol == "W3" }.any { it.weight > 0.0 })
        // W4 (Pattern Engine) should have a non-zero weight after mounting
        assertTrue(vector.filter { it.member.weightSymbol == "W4" }.any { it.weight > 0.0 })
        // W5 (Trajectory Engine) should have a non-zero weight after mounting
        assertTrue(vector.filter { it.member.weightSymbol == "W5" }.any { it.weight > 0.0 })
    }

    @Test
    fun `weightsMoveAwayFromFloor`() {
        val state = ModelState()
        EnsembleWeighting.rebalanceForMountedModels(state, listOf("chronos", "timesfm", "kronos"))

        // Baseline: all three external engines start at 0.100
        assertEquals(0.10, state.weight4, 1e-9)
        assertEquals(0.10, state.weight5, 1e-9)
        assertEquals(0.10, state.weight6, 1e-9)

        // Divergent forecast errors: W4 rewarded, W5 penalised, W6 strongly rewarded
        EnsembleWeighting.applyMultiplicativeWeightsUpdate(
            state = state,
            squaredErrors = mapOf(
                EnsembleWeighting.MOMENTUM_ID to 0.01,
                EnsembleWeighting.TRANSFORMER_ID to 0.01,
                EnsembleWeighting.ALPHA_ID to 0.01,
                EnsembleWeighting.CHRONOS_ID to 0.0,    // low error -> reward
                EnsembleWeighting.TIMESFM_ID to 100.0,   // high error -> penalise
                EnsembleWeighting.KRONOS_ID to 0.0       // low error -> reward
            )
        )

        // All three must move away from 0.100
        assertTrue("W4 must move away from 0.100", Math.abs(state.weight4 - 0.10) > 1e-6)
        assertTrue("W5 must move away from 0.100", Math.abs(state.weight5 - 0.10) > 1e-6)
        assertTrue("W6 must move away from 0.100", Math.abs(state.weight6 - 0.10) > 1e-6)
        // Sigma must still be 1.0
        assertEquals(1.0, state.weightK + state.weightP + state.weightAlpha + state.weight4 + state.weight5 + state.weight6, 1e-9)
    }
}
