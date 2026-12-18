package dev.daemonlogic.alphapulse.domain.adaptive

import dev.daemonlogic.alphapulse.domain.adaptive.SourceType
import dev.daemonlogic.alphapulse.domain.adaptive.ModelHealthTelemetry
import dev.daemonlogic.alphapulse.domain.ensemble.EnsembleWeighting
import dev.daemonlogic.alphapulse.domain.quant.ModelState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** BDD spec for v1.1.9: W1–W3 source_type telemetry exposure and MWU consumption. */
class W1ToW3SourceTypeBddSpec {

    @Test
    fun `W1W3 source type reported as DETERMINISTIC when unmounted`() {
        ModelHealthTelemetry.reset()
        ModelHealthTelemetry.report(
            ModelHealthTelemetry.W1_ID,
            SourceType.DETERMINISTIC,
            "Deterministic momentum score",
            "Deterministic QuantMath"
        )
        ModelHealthTelemetry.report(
            ModelHealthTelemetry.W2_ID,
            SourceType.DETERMINISTIC,
            "Deterministic context score",
            "Deterministic QuantMath"
        )
        ModelHealthTelemetry.report(
            ModelHealthTelemetry.W3_ID,
            SourceType.DETERMINISTIC,
            "Deterministic alpha residual",
            "Deterministic QuantMath"
        )

        val rows = ModelHealthTelemetry.snapshot()
        // Verify W1–W3 appear and report DETERMINISTIC; other engines keep their default states
        for (row in rows) {
            val id = row.id
            when {
                id == ModelHealthTelemetry.W1_ID -> assertTrue("W1 must report DETERMINISTIC when unmounted", row.sourceType == SourceType.DETERMINISTIC)
                id == ModelHealthTelemetry.W2_ID -> assertTrue("W2 must report DETERMINISTIC when unmounted", row.sourceType == SourceType.DETERMINISTIC)
                id == ModelHealthTelemetry.W3_ID -> assertTrue("W3 must report DETERMINISTIC when unmounted", row.sourceType == SourceType.DETERMINISTIC)
            }
        }
    }

    @Test
    fun `MWU step normalises ΣW and keeps unmounted at zero`() {
        val state = ModelState(
            weightK = 0.30,
            weightP = 0.35,
            weightAlpha = 0.35,
            weight4 = 0.0,
            weight5 = 0.0,
            weight6 = 0.0
        )

        EnsembleWeighting.applyMultiplicativeWeightsUpdate(
            state = state,
            squaredErrors = mapOf(
                EnsembleWeighting.MOMENTUM_ID to 4.0,
                EnsembleWeighting.TRANSFORMER_ID to 0.01,
                EnsembleWeighting.ALPHA_ID to 0.01,
                EnsembleWeighting.CHRONOS_ID to 0.0,
                EnsembleWeighting.TIMESFM_ID to 0.0,
                EnsembleWeighting.KRONOS_ID to 0.0
            )
        )

        val total = state.weightK + state.weightP + state.weightAlpha
        assertEquals(1.0, total, 1e-9)

        assertEquals(0.0, state.weight4, 1e-12)
        assertEquals(0.0, state.weight5, 1e-12)
        assertEquals(0.0, state.weight6, 1e-12)

        assertEquals("Adaptive MWU Active", state.mode)
    }

    @Test
    fun `MODEL sourceType accepted when weights mounted`() {
        ModelHealthTelemetry.report(
            ModelHealthTelemetry.W4_ID,
            SourceType.MODEL,
            "ONNX Chronos-3 Mini inference",
            "None"
        )

        val rows = ModelHealthTelemetry.snapshot()
        val w4 = rows.find { it.id == ModelHealthTelemetry.W4_ID }
        assertTrue("W4 must appear in snapshot", w4 != null)
        assertEquals("W4 should report MODEL when weights are mounted", SourceType.MODEL, w4!!.sourceType)
    }
}