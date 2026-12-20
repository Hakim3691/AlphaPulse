package dev.daemonlogic.alphapulse.domain.decision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Behaviour of the deterministic decision router, specified as Given/When/Then.
 *
 * The deterministic rules now answer with a calibrated confidence derived from
 * the same inputs they score, so a rules verdict is never reported as
 * UNSCORED. These scenarios guard that contract.
 *
 * Spec Ref: §29 Quantitative Decision Router, §33 Forecast Confidence Score,
 * §44 Failure Handling
 */
class DeterministicDecisionRouterBddSpec {

    private val router = DeterministicDecisionRouter()

    private fun inputs(
        triFactorForecast: Double = 1.5,
        tsfmForecast: Double = 1.2,
        lobConfidence: Double = 0.80,
        liquidityConfidence: Double = 0.80,
        regimeConfidence: Double = 0.80,
        modelDisagreement: Double = 0.20,
        dataFreshness: Double = 1.0,
        coneBreaches: Int = 0,
        recentErrors: Double = 0.0
    ): DecisionInputs = DecisionInputs(
        triFactorForecast = triFactorForecast,
        tsfmForecast = tsfmForecast,
        lobConfidence = lobConfidence,
        liquidityConfidence = liquidityConfidence,
        regimeConfidence = regimeConfidence,
        modelDisagreement = modelDisagreement,
        dataFreshness = dataFreshness,
        coneBreaches = coneBreaches,
        recentErrors = recentErrors
    )

    @Test
    fun `given fresh converging inputs when the deterministic router routes then it returns a calibrated confidence`() {
        val state = router.router(inputs())

        assertEquals(DecisionState.STRONG_LONG, state)
        assertEquals(0.82, router.decisionConfidence, 1e-9)
        assertTrue(router.decisionConfidence > 0.0)
        assertTrue(router.decisionConfidence <= 1.0)
    }

    @Test
    fun `given stale data when the deterministic router routes then confidence is low and the state is no trade`() {
        val state = router.router(inputs(dataFreshness = 0.30))

        assertEquals(DecisionState.NO_TRADE, state)
        assertEquals(0.15, router.decisionConfidence, 1e-9)
    }

    @Test
    fun `given too many cone breaches when the deterministic router routes then confidence is low and the state is no trade`() {
        val state = router.router(inputs(coneBreaches = 5))

        assertEquals(DecisionState.NO_TRADE, state)
        assertEquals(0.20, router.decisionConfidence, 1e-9)
    }

    @Test
    fun `given high model disagreement when the deterministic router routes then confidence reflects it and the state is neutral`() {
        val state = router.router(inputs(modelDisagreement = 0.80))

        assertEquals(DecisionState.NEUTRAL, state)
        assertEquals(0.35, router.decisionConfidence, 1e-9)
    }

    @Test
    fun `given mixed signals when the deterministic router routes then it stands aside with a calibrated confidence`() {
        val state = router.router(inputs(triFactorForecast = 1.5, tsfmForecast = -1.2, modelDisagreement = 0.20))

        assertEquals(DecisionState.NEUTRAL, state)
        assertEquals(0.40, router.decisionConfidence, 1e-9)
    }
}
