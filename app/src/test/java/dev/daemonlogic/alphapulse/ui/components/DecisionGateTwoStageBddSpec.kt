package dev.daemonlogic.alphapulse.ui.components

import dev.daemonlogic.alphapulse.domain.adaptive.AdaptiveDecisionEngine
import dev.daemonlogic.alphapulse.domain.adaptive.DecisionMetaLabeler
import dev.daemonlogic.alphapulse.domain.adaptive.ExecutionMode
import dev.daemonlogic.alphapulse.domain.adaptive.MetaFeatures
import dev.daemonlogic.alphapulse.domain.adaptive.MarketRegimeState
import dev.daemonlogic.alphapulse.domain.adaptive.DecisionProposal
import dev.daemonlogic.alphapulse.domain.decision.DecisionSource
import dev.daemonlogic.alphapulse.domain.decision.DecisionState
import dev.daemonlogic.alphapulse.domain.ensemble.EnsembleWeighting
import dev.daemonlogic.alphapulse.domain.quant.ModelState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DecisionGateTwoStageBddSpec {

    private val bullishFeatures = MetaFeatures(
        needleActionSign = 1.0,
        needleRawConf = 0.80,
        ensembleAlignment = 0.9,
        coneWidthPct = 0.2,
        lobPain = 0.1,
        dispersion = 0.1,
        microPressureScore = 0.5,
        newsSentiment = 0.3,
        isTrending = 1.0,
        isChop = 0.0
    )

    private val bearishFeatures = MetaFeatures(
        needleActionSign = -1.0,
        needleRawConf = 0.85,
        ensembleAlignment = 0.2,
        coneWidthPct = 0.7,
        lobPain = 0.8,
        dispersion = 0.8,
        microPressureScore = -0.5,
        newsSentiment = -0.4,
        isTrending = 0.0,
        isChop = 1.0
    )

    @Test
    fun `cold meta-labeler above threshold passes`() {
        val labeler = DecisionMetaLabeler()
        assertTrue(labeler.isColdStart)
        val decision = AdaptiveDecisionEngine.evaluate(
            proposal = DecisionProposal(DecisionState.LONG, 0.83L, "AI Decision Engine: decide_long", DecisionSource.AI_DECISION_ENGINE),
            features = bullishFeatures,
            metaLabeler = labeler,
            regime = MarketRegimeState.TRENDING,
            newsVeto = false,
            executionMode = ExecutionMode.PASSIVE_MAKER,
            fallback = DecisionProposal(DecisionState.NEUTRAL, 0.0L, "Deterministic router", DecisionSource.DETERMINISTIC)
        )
        assertEquals(DecisionState.LONG, decision.state)
        assertEquals(DecisionSource.AI_DECISION_ENGINE, decision.source)
        assertTrue(decision.calibratedProbability > 0.70)
    }

    @Test
    fun `cold meta-labeler below threshold fallback`() {
        val labeler = DecisionMetaLabeler()
        assertTrue(labeler.isColdStart)
        val decision = AdaptiveDecisionEngine.evaluate(
            proposal = DecisionProposal(DecisionState.LONG, 0.68L, "AI Decision Engine: decide_long", DecisionSource.AI_DECISION_ENGINE),
            features = bullishFeatures,
            metaLabeler = labeler,
            regime = MarketRegimeState.TRENDING,
            newsVeto = false,
            executionMode = ExecutionMode.PASSIVE_MAKER,
            fallback = DecisionProposal(DecisionState.NEUTRAL, 0.0L, "Deterministic router", DecisionSource.DETERMINISTIC)
        )
        assertEquals(DecisionState.NEUTRAL, decision.state)
        assertEquals(DecisionSource.DETERMINISTIC, decision.source)
    }

    @Test
    fun `warmed meta-labeler below threshold`() {
        val labeler = DecisionMetaLabeler()
        repeat(60) { labeler.learn(bearishFeatures, success = false) }
        assertFalse(labeler.isColdStart)
        val decision = AdaptiveDecisionEngine.evaluate(
            proposal = DecisionProposal(DecisionState.LONG, 0.95L, "AI Decision Engine: decide_long", DecisionSource.AI_DECISION_ENGINE),
            features = bearishFeatures,
            metaLabeler = labeler,
            regime = MarketRegimeState.TRENDING,
            newsVeto = false,
            executionMode = ExecutionMode.PASSIVE_MAKER,
            fallback = DecisionProposal(DecisionState.NEUTRAL, 0.0L, "Deterministic router", DecisionSource.DETERMINISTIC)
        )
        assertTrue(decision.calibratedProbability < 0.70)
        assertEquals(DecisionState.NEUTRAL, decision.state)
    }

    @Test
    fun `trading with news veto`() {
        val labeler = DecisionMetaLabeler()
        repeat(60) { labeler.learn(bullishFeatures, success = false) }
        val decision = AdaptiveDecisionEngine.evaluate(
            proposal = DecisionProposal(DecisionState.SHORT, 0.95L, "AI Decision Engine: decide_short", DecisionSource.AI_DECISION_ENGINE),
            features = bearishFeatures,
            metaLabeler = labeler,
            regime = MarketRegimeState.TRENDING,
            newsVeto = true,
            executionMode = ExecutionMode.PASSIVE_MAKER,
            fallback = DecisionProposal(DecisionState.NEUTRAL, 0.0L, "Deterministic router", DecisionSource.DETERMINISTIC)
        )
        assertEquals(DecisionState.NEUTRAL, decision.state)
        assertTrue(decision.newsVeto)
    }

    @Test
    fun `flat verdict no trade`() {
        val labeler = DecisionMetaLabeler()
        val decision = AdaptiveDecisionEngine.evaluate(
            proposal = DecisionProposal(DecisionState.NEUTRAL, 0.0L, "No directional proposal", DecisionSource.AI_DECISION_ENGINE),
            features = bullishFeatures,
            metaLabeler = labeler,
            regime = MarketRegimeState.TRENDING,
            newsVeto = false,
            executionMode = ExecutionMode.PASSIVE_MAKER,
            fallback = DecisionProposal(DecisionState.NEUTRAL, 0.0L, "Deterministic fallback", DecisionSource.DETERMINISTIC)
        )
        assertEquals(DecisionState.NEUTRAL, decision.state)
        assertEquals(0.0, decision.calibratedProbability, 1e-12)
        assertEquals(DecisionSource.AI_DECISION_ENGINE, decision.source)
    }
}