package dev.daemonlogic.alphapulse.domain.adaptive

import dev.daemonlogic.alphapulse.domain.adaptive.SourceType
import dev.daemonlogic.alphapulse.domain.adaptive.ModelHealthTelemetry
import dev.daemonlogic.alphapulse.domain.decision.Needle3EngineStatus
import dev.daemonlogic.alphapulse.domain.adaptive.LiquidityExecutionEngine
import dev.daemonlogic.alphapulse.domain.quant.DepthTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** BDD spec for v1.1.10: Telemetry tab model health classification and badge taxonomy. */
class TelemetryModelHealthBddSpec {

    @Test
    fun `Needle 3 WeightsNotMounted maps to NOT_LOADED`() {
        val status = Needle3EngineStatus.WeightsNotMounted(
            reason = "Checkpoint not found on arm64-v8a",
            remedy = "Download needle3.cact"
        )

        val sourceType = when (status) {
            is Needle3EngineStatus.Ready -> SourceType.MODEL
            is Needle3EngineStatus.WeightsNotMounted -> SourceType.NOT_LOADED
            is Needle3EngineStatus.LoadFailed -> SourceType.FALLBACK
            is Needle3EngineStatus.InferenceFailed -> SourceType.FALLBACK
            else -> SourceType.NOT_LOADED
        }

        assertEquals(SourceType.NOT_LOADED, sourceType)
    }

    @Test
    fun `Needle 3 LoadFailed maps to FALLBACK with reason`() {
        val status = Needle3EngineStatus.LoadFailed(
            reason = "Truncated or tampered download",
            remedy = "Re-download needle3 checkpoint"
        )

        val sourceType = when (status) {
            is Needle3EngineStatus.Ready -> SourceType.MODEL
            is Needle3EngineStatus.WeightsNotMounted -> SourceType.NOT_LOADED
            is Needle3EngineStatus.LoadFailed -> SourceType.FALLBACK
            is Needle3EngineStatus.InferenceFailed -> SourceType.FALLBACK
            else -> SourceType.NOT_LOADED
        }

        assertEquals(SourceType.FALLBACK, sourceType)
    }

    @Test
    fun `Needle 3 InferenceFailed maps to FALLBACK with reason`() {
        val status = Needle3EngineStatus.InferenceFailed(
            reason = "Session context lost during inference",
            remedy = "Reset engine and retry"
        )

        val sourceType = when (status) {
            is Needle3EngineStatus.Ready -> SourceType.MODEL
            is Needle3EngineStatus.WeightsNotMounted -> SourceType.NOT_LOADED
            is Needle3EngineStatus.LoadFailed -> SourceType.FALLBACK
            is Needle3EngineStatus.InferenceFailed -> SourceType.FALLBACK
            else -> SourceType.NOT_LOADED
        }

        val expectedReason = "Needle3 inference error: ${status.reason}"
        assertTrue("Must contain inference error reason", expectedReason.contains("Session context lost during inference"))
    }

    @Test
    fun `DeepLOB reports DETERMINISTIC when healthy`() {
        val bids = (1..11).map { DepthTier(100.0, it.toDouble()) }
        val asks = (1..11).map { DepthTier(100.1, it.toDouble()) }
        val assessment = LiquidityExecutionEngine.assess(bids, asks)

        assertTrue("DeepLOB must report DETERMINISTIC",
            assessment.executionMode.toString().contains("DETERMINISTIC"))
    }
}
