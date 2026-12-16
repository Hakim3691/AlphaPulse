package dev.daemonlogic.alphapulse.domain.presentation

import dev.daemonlogic.alphapulse.domain.decision.DecisionReport
import dev.daemonlogic.alphapulse.domain.decision.DecisionState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * C-89 / C-96 — a flat verdict says what happened, and it quotes the router.
 *
 * The released card printed `Attribution: Quorum Failure: Minimum 2 Model Votes
 * Required` and `0 of 2 required independent model votes` beside a report whose own
 * reason was `Needle 3 withheld its route (decide_strong_long)` — with five models
 * mounted. Nothing in the engine counts votes, so the card now quotes the router's
 * sentence instead of inventing a quorum it never measured.
 *
 * Spec Ref: §29 Decision Router, Phase 1 D2, C-89, C-96
 */
class NeutralExplanationBddSpec {

    private val withheld = DecisionReport(
        DecisionState.NEUTRAL,
        0.0,
        "Needle 3 withheld its route (decide_strong_long), so the decision stays deterministic."
    )

    @Test
    fun `given a flat verdict carrying a router reason when attributed then the card quotes that reason`() {
        val attribution = NeutralAttribution.of(withheld, longCount = 0, shortCount = 0)

        assertNotNull(attribution)
        assertTrue(
            "The attribution must quote the router: $attribution",
            attribution!!.contains("withheld its route (decide_strong_long)")
        )
        assertFalse(
            "No vote count may be claimed: $attribution",
            attribution.contains("Quorum", ignoreCase = true)
        )
        assertFalse(
            "The router's fallback clause is not the cause: $attribution",
            attribution.contains("so the decision stays deterministic")
        )
    }

    @Test
    fun `given a flat verdict carrying a router reason when explained then the reason and a next step are printed`() {
        val explanation = NeutralAttribution.explain(withheld, longCount = 0, shortCount = 0)

        assertNotNull(explanation)
        assertTrue(explanation!!.headline.contains("NO DIRECTION"))
        assertTrue(
            "The explanation must name the withheld route: ${explanation.why}",
            explanation.why.contains("withheld its route")
        )
        assertTrue("an explanation must say what changes it", explanation.nextStep.isNotBlank())
        assertTrue(
            "The next step must name the gate it has to clear: ${explanation.nextStep}",
            explanation.nextStep.contains("0.70")
        )
        assertTrue(
            "The next step must name the AI Decision Engine: ${explanation.nextStep}",
            explanation.nextStep.contains("AI Decision Engine")
        )
        assertFalse(
            "The stale model name must not return: ${explanation.nextStep}",
            explanation.nextStep.contains("Needle 3")
        )
    }

    @Test
    fun `given a flat verdict with no reason when explained then it says no route was offered instead of inventing votes`() {
        val explanation = NeutralAttribution.explain(
            DecisionReport(DecisionState.NEUTRAL, 0.0, "  "),
            longCount = 0,
            shortCount = 0
        )

        assertNotNull(explanation)
        assertTrue(
            "The explanation must state no route was offered: ${explanation!!.why}",
            explanation.why.contains("model route was offered")
        )
        assertFalse(explanation.why.contains("vote", ignoreCase = true))
        assertTrue(
            "The attribution must stay honest: ${NeutralAttribution.of(
                DecisionReport(DecisionState.NEUTRAL, 0.0, "  "), 0, 0
            )}",
            NeutralAttribution.of(DecisionReport(DecisionState.NEUTRAL, 0.0, "  "), 0, 0)!!
                .contains("Deterministic Fallback")
        )
    }

    @Test
    fun `given a directional verdict when explained then there is nothing to explain`() {
        val long = DecisionReport(DecisionState.LONG, 0.82, "needle")

        assertNull(NeutralAttribution.explain(long, longCount = 4, shortCount = 1))
    }

    @Test
    fun `given opposing strategy camps when explained then the conflict is the reason`() {
        val explanation = NeutralAttribution.explain(withheld, longCount = 3, shortCount = 2)

        assertNotNull(explanation)
        assertTrue(explanation!!.why.contains("3"))
        assertTrue(explanation.why.contains("2"))
    }
}
