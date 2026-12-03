package com.aistudio.alphapulse.domain.presentation

import com.aistudio.alphapulse.domain.decision.DecisionReport
import com.aistudio.alphapulse.domain.decision.DecisionState
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * C-89 — "Quorum Failure" says what it means and what would change it.
 *
 * The released decision card printed `Attribution: Quorum Failure: Minimum 2 Model Votes
 * Required` and nothing else, which reads as an internal error rather than "no direction
 * was taken, and here is why".
 *
 * Spec Ref: §29 Decision Router, Phase 1 D2, C-89
 */
class NeutralExplanationBddSpec {

    private val flat = DecisionReport(DecisionState.NEUTRAL, 0.0, "fallback")

    @Test
    fun `given a flat verdict without a calibrated score when explained then the quorum is named in plain words`() {
        val explanation = NeutralAttribution.explain(flat, longCount = 0, shortCount = 0)

        assertNotNull(explanation)
        assertTrue(explanation!!.headline.contains("NO DIRECTION"))
        assertTrue(explanation.why.contains("2"))
        assertTrue(explanation.why.contains("vote", ignoreCase = true))
        assertTrue("an explanation must say what changes it", explanation.nextStep.isNotBlank())
    }

    @Test
    fun `given a directional verdict when explained then there is nothing to explain`() {
        val long = DecisionReport(DecisionState.LONG, 0.82, "needle")

        assertNull(NeutralAttribution.explain(long, longCount = 4, shortCount = 1))
    }

    @Test
    fun `given opposing strategy camps when explained then the conflict is the reason`() {
        val explanation = NeutralAttribution.explain(flat, longCount = 3, shortCount = 2)

        assertNotNull(explanation)
        assertTrue(explanation!!.why.contains("3"))
        assertTrue(explanation.why.contains("2"))
    }
}
