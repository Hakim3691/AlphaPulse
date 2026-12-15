package dev.daemonlogic.alphapulse.domain.pattern

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * §4 / C-72 — displayed confidence is a composite, not a heuristic with a nudge.
 *
 * The rule this spec pins: confidence is the realised structural fit of the candles that
 * have printed, weighted by how much of the formation they are, plus the models'
 * probability for the candles that have not printed, weighted by the rest — where the
 * model term carries the agreement, staleness and weight-health damping, and the geometry
 * term keeps C-25's bounded direction bonus/penalty.
 *
 * A completed formation therefore reproduces the classifier's own confidence plus the
 * bounded nudge exactly (C-25 is untouched). A forming one is allowed to be lower — and
 * is refused outright when the composite cannot clear the classifier's own floor.
 *
 * Spec Ref: Directive §4, C-25, C-72, C-73
 */
class PatternCompositeBddSpec {

    private fun evidence(
        probability: Double?,
        agreement: Double? = null,
        stalenessMs: Long? = null,
        health: Double? = null
    ) = PatternForecastEvidence(
        provider = if (probability == null) "" else "chronos+timesfm",
        driftPct = 0.10,
        mlProbability = probability,
        agreement = agreement,
        stalenessMs = stalenessMs,
        weightHealth = health
    )

    @Test
    fun `given a completed formation with no model when the composite is computed then it is exactly the classifier's confidence`() {
        val result = PatternComposite.evaluate(
            fit = 0.90,
            completedSlots = 1,
            totalSlots = 1,
            aligned = null,
            forecast = PatternForecastEvidence.NONE,
            barMs = 60_000L
        )

        assertEquals(0.90, result.confidence, 1e-9)
        assertEquals("the whole formation is realised", 1.0, result.realizedShare, 1e-9)
        assertEquals(0.0, result.mlShare, 1e-9)
        assertTrue(result.issued)
    }

    @Test
    fun `given a completed formation and an aligned ensemble when the composite is computed then the bounded bonus still applies`() {
        val result = PatternComposite.evaluate(
            fit = 0.90,
            completedSlots = 1,
            totalSlots = 1,
            aligned = true,
            forecast = evidence(probability = 0.99, agreement = 1.0),
            barMs = 60_000L
        )

        assertEquals(
            "C-25's bounded bonus must survive the composite",
            0.90 + PatternForecastEvidence.AGREEMENT_BONUS,
            result.confidence,
            1e-9
        )
    }

    @Test
    fun `given one of three candles has printed and the models favour the rest when the composite is computed then the two terms are weighted by their share`() {
        val result = PatternComposite.evaluate(
            fit = 1.0,
            completedSlots = 1,
            totalSlots = 3,
            aligned = null,
            forecast = evidence(probability = 0.70, agreement = 1.0, health = 1.0),
            barMs = 60_000L
        )

        assertEquals(1.0 / 3.0, result.realizedShare, 1e-9)
        assertEquals(2.0 / 3.0, result.mlShare, 1e-9)
        assertEquals("realised term", 1.0 / 3.0, result.realizedTerm, 1e-9)
        assertEquals("model term", 0.70 * 2.0 / 3.0, result.mlTerm, 1e-9)
        assertEquals(0.80, result.confidence, 0.005)
    }

    @Test
    fun `given the models disagree when the composite is computed then the model term is damped rather than trusted`() {
        val agreeing = PatternComposite.evaluate(
            fit = 1.0,
            completedSlots = 1,
            totalSlots = 3,
            aligned = null,
            forecast = evidence(probability = 0.80, agreement = 1.0, health = 1.0),
            barMs = 60_000L
        )
        val disagreeing = PatternComposite.evaluate(
            fit = 1.0,
            completedSlots = 1,
            totalSlots = 3,
            aligned = null,
            forecast = evidence(probability = 0.80, agreement = 0.0, health = 1.0),
            barMs = 60_000L
        )

        assertEquals(
            "full disagreement must halve the model term",
            agreeing.mlTerm * PatternComposite.AGREEMENT_FLOOR,
            disagreeing.mlTerm,
            1e-9
        )
        assertTrue(disagreeing.confidence < agreeing.confidence)
    }

    @Test
    fun `given the forecast is several bars old when the composite is computed then the model term decays and stops at the floor`() {
        val fresh = PatternComposite.evaluate(
            fit = 1.0,
            completedSlots = 1,
            totalSlots = 2,
            aligned = null,
            forecast = evidence(probability = 0.9, agreement = 1.0, stalenessMs = 0L, health = 1.0),
            barMs = 60_000L
        )
        val fourBarsOld = PatternComposite.evaluate(
            fit = 1.0,
            completedSlots = 1,
            totalSlots = 2,
            aligned = null,
            forecast = evidence(probability = 0.9, agreement = 1.0, stalenessMs = 240_000L, health = 1.0),
            barMs = 60_000L
        )
        val ancient = PatternComposite.evaluate(
            fit = 1.0,
            completedSlots = 1,
            totalSlots = 2,
            aligned = null,
            forecast = evidence(probability = 0.9, agreement = 1.0, stalenessMs = 60_000_000L, health = 1.0),
            barMs = 60_000L
        )

        assertTrue("a stale forecast scores lower", fourBarsOld.mlTerm < fresh.mlTerm)
        assertEquals(
            "the decay must stop at the documented floor",
            fresh.mlTerm * PatternComposite.STALE_FLOOR,
            ancient.mlTerm,
            1e-9
        )
    }

    @Test
    fun `given the contributing members hold a degenerate share when the composite is computed then the model term is damped`() {
        val healthy = PatternComposite.evaluate(
            fit = 1.0,
            completedSlots = 1,
            totalSlots = 2,
            aligned = null,
            forecast = evidence(probability = 0.9, agreement = 1.0, health = 1.0),
            barMs = 60_000L
        )
        val unhealthy = PatternComposite.evaluate(
            fit = 1.0,
            completedSlots = 1,
            totalSlots = 2,
            aligned = null,
            forecast = evidence(probability = 0.9, agreement = 1.0, health = 0.0),
            barMs = 60_000L
        )

        assertEquals(
            "a degenerate weight health applies the documented damp",
            healthy.mlTerm * PatternComposite.HEALTH_DAMP,
            unhealthy.mlTerm,
            1e-9
        )
    }

    @Test
    fun `given a forming formation with no model when the composite is computed then only the realised share is claimed`() {
        val result = PatternComposite.evaluate(
            fit = 1.0,
            completedSlots = 1,
            totalSlots = 3,
            aligned = null,
            forecast = PatternForecastEvidence.NONE,
            barMs = 60_000L
        )

        assertEquals("the measured part is the whole realised term", 1.0 / 3.0, result.realizedTerm, 1e-9)
        assertEquals(
            "without a model the measured part is all that may be claimed, rounded like every ledger row",
            0.33,
            result.confidence,
            1e-9
        )
        assertTrue("below the classifier's floor the row must be refused", !result.issued)
        assertEquals(PatternComposite.REFUSED_BELOW_FLOOR, result.refusal)
    }

    @Test
    fun `given a weak forming formation when the composite is computed then no row is issued`() {
        val result = PatternComposite.evaluate(
            fit = 0.60,
            completedSlots = 1,
            totalSlots = 3,
            aligned = null,
            forecast = evidence(probability = 0.20, agreement = 0.0, health = 0.0),
            barMs = 60_000L
        )

        assertTrue("a composite under 0.50 is not a formation", result.confidence < PatternClassifier.MIN_CONFIDENCE)
        assertTrue(!result.issued)
        assertEquals(PatternComposite.REFUSED_BELOW_FLOOR, result.refusal)
    }

    @Test
    fun `given a contradictory ensemble on a completed formation when the composite is computed then the penalty is bounded and the row survives`() {
        val result = PatternComposite.evaluate(
            fit = 0.90,
            completedSlots = 1,
            totalSlots = 1,
            aligned = false,
            forecast = PatternForecastEvidence("timesfm", -0.12),
            barMs = 60_000L
        )

        assertEquals(0.80, result.confidence, 1e-9)
        assertTrue(result.issued)
    }
}
