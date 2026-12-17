package dev.daemonlogic.alphapulse.domain.decision

import dev.daemonlogic.alphapulse.domain.adaptive.AdaptiveConfig
import dev.daemonlogic.alphapulse.domain.adaptive.AdaptiveDecisionEngine
import dev.daemonlogic.alphapulse.domain.adaptive.DecisionMetaLabeler
import dev.daemonlogic.alphapulse.domain.adaptive.DecisionProposal
import dev.daemonlogic.alphapulse.domain.adaptive.ExecutionMode
import dev.daemonlogic.alphapulse.domain.adaptive.MarketRegimeState
import dev.daemonlogic.alphapulse.domain.adaptive.MetaFeatures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.1.3 Decision Gate: Stage 1 AI Decision Engine (Cactus Needle 3) + Stage 2
 * River-equivalent meta-labeler. Every verdict is attributed to
 * [DecisionSource.AI_DECISION_ENGINE] or [DecisionSource.DETERMINISTIC] and the
 * act threshold is the calibrated 0.70 gate.
 */
class DecisionGateBddSpec {

    private val fallback = DecisionProposal(
        state = DecisionState.NEUTRAL,
        confidence = 0.0,
        reason = "Deterministic router: rule-based evaluation",
        source = DecisionSource.DETERMINISTIC
    )

    private fun features(winning: Boolean = true) = MetaFeatures(
        needleActionSign = if (winning) 1.0 else -1.0,
        needleRawConf = 0.85,
        ensembleAlignment = if (winning) 0.9 else 0.2,
        coneWidthPct = 0.3,
        lobPain = 0.2,
        dispersion = 0.1,
        microPressureScore = 0.4,
        newsSentiment = 0.2,
        isTrending = 1.0,
        isChop = 0.0
    )

    private fun decision(
        state: DecisionState = DecisionState.LONG,
        confidence: Double = 0.82,
        labeler: DecisionMetaLabeler = DecisionMetaLabeler(),
        regime: MarketRegimeState = MarketRegimeState.TRENDING,
        newsVeto: Boolean = false,
        features: MetaFeatures = features()
    ) = AdaptiveDecisionEngine.evaluate(
        proposal = DecisionProposal(state, confidence, "AI Decision Engine: decide_long", DecisionSource.AI_DECISION_ENGINE),
        features = features,
        metaLabeler = labeler,
        regime = regime,
        newsVeto = newsVeto,
        executionMode = ExecutionMode.PASSIVE_MAKER,
        fallback = fallback
    )

    @Test
    fun `given the AI Decision Engine proposes a confident long when the gate is cold then the verdict is attributed to the AI engine`() {
        val result = decision()

        assertEquals(DecisionState.LONG, result.state)
        assertEquals(DecisionSource.AI_DECISION_ENGINE, result.source)
        assertEquals(AdaptiveConfig.ACT_THRESHOLD, result.threshold, 1e-12)
        assertFalse(result.newsVeto)
    }

    @Test
    fun `given a calibrated probability below 0_70 when the gate evaluates then the deterministic fallback answers`() {
        val labeler = DecisionMetaLabeler()
        repeat(60) { labeler.learn(features(winning = false), success = false) }
        val result = decision(confidence = 0.95, labeler = labeler, features = features(winning = false))

        assertTrue(result.calibratedProbability < AdaptiveConfig.ACT_THRESHOLD)
        assertEquals(DecisionState.NEUTRAL, result.state)
        assertEquals(DecisionSource.DETERMINISTIC, result.source)
        assertTrue(result.reason.startsWith("Deterministic Fallback:"))
    }

    @Test
    fun `given high vol chop when the proposal clears 0_70 but not 0_75 then the regime penalty blocks it`() {
        val trending = decision(confidence = 0.73, regime = MarketRegimeState.TRENDING)
        val chop = decision(confidence = 0.73, regime = MarketRegimeState.HIGH_VOL_CHOP)

        assertEquals(DecisionSource.AI_DECISION_ENGINE, trending.source)
        assertEquals(DecisionSource.DETERMINISTIC, chop.source)
        assertEquals(0.75, chop.threshold, 1e-12)
    }

    @Test
    fun `given an active macro news veto when a directional call arrives then it is vetoed to flat`() {
        val result = decision(newsVeto = true)

        assertEquals(DecisionState.NEUTRAL, result.state)
        assertTrue(result.newsVeto)
        assertEquals(DecisionSource.DETERMINISTIC, result.source)
    }
}
