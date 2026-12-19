package dev.daemonlogic.alphapulse.testing

import dev.daemonlogic.alphapulse.domain.ensemble.EnsembleWeighting
import dev.daemonlogic.alphapulse.domain.quant.ModelState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Verifies W4–W6 weights drift away from 0.100 floor while ΣW = 100.0%. */
class EnsembleWeightDriftTest {

    @Test
    fun `weightsMoveAwayFromFloorWithSigmaOne`() {
        // Baseline: all three external engines start at 0.100
        val state = ModelState()

        EnsembleWeighting.rebalanceForMountedModels(
            state,
            listOf("chronos", "timesfm", "kronos")
        )

        // All three must start at 0.100
        assertEquals(0.10, state.weight4, 1e-9)
        assertEquals(0.10, state.weight5, 1e-9)
        assertEquals(0.10, state.weight6, 1e-9)

        // Divergent forecast errors: W4 rewarded, W5 penalised, W6 strongly rewarded
        EnsembleWeighting.applyMultiplicativeWeightsUpdate(
            state = state,
            squaredErrors = mapOf(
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
        assertEquals(
            1.0,
            state.weightK + state.weightP + state.weightAlpha + state.weight4 + state.weight5 + state.weight6,
            1e-9
        )
    }
}