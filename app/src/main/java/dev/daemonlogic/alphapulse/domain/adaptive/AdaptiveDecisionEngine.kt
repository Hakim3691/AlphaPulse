package dev.daemonlogic.alphapulse.domain.adaptive

import dev.daemonlogic.alphapulse.domain.decision.DecisionSource
import dev.daemonlogic.alphapulse.domain.decision.DecisionState
import java.util.Locale

/** Stage 1 output: the direction and raw confidence the router proposed. */
data class DecisionProposal(
    val state: DecisionState,
    val confidence: Double,
    val reason: String,
    val source: DecisionSource
)

/** Final verdict after meta-label calibration, regime gating and the news veto. */
data class AdaptiveDecision(
    val state: DecisionState,
    val confidence: Double,
    val source: DecisionSource,
    val reason: String,
    val newsVeto: Boolean,
    val regimeState: String,
    val executionMode: String,
    /** Calibrated meta-label probability in [0,1], or the raw proposal while cold. */
    val calibratedProbability: Double,
    /** Act threshold used for this bar (base threshold plus any chop penalty). */
    val threshold: Double
)

/**
 * AI Decision Engine — Stage 2 gating around the Needle 3 directional proposal.
 *
 * The base act threshold is [AdaptiveConfig.ACT_THRESHOLD] (0.70). The Market
 * Regime Engine adds [AdaptiveConfig.HIGH_VOL_CHOP_PENALTY] during high_vol_chop.
 * A directional proposal is blocked and handed to the deterministic fallback when:
 *
 *  - the News Catalyst Engine flags an active macro-risk veto,
 *  - Needle 3 answered `hold` / `NEUTRAL` / `NO_TRADE` (no direction was proposed),
 *  - or the calibrated probability is below the effective threshold.
 */
object AdaptiveDecisionEngine {

    fun thresholdFor(regime: MarketRegimeState): Double =
        AdaptiveConfig.ACT_THRESHOLD +
            if (regime == MarketRegimeState.HIGH_VOL_CHOP) AdaptiveConfig.HIGH_VOL_CHOP_PENALTY else 0.0

    fun isDirectional(state: DecisionState): Boolean = when (state) {
        DecisionState.STRONG_LONG,
        DecisionState.LONG,
        DecisionState.SHORT,
        DecisionState.STRONG_SHORT -> true
        DecisionState.NEUTRAL,
        DecisionState.NO_TRADE -> false
    }

    fun signOf(state: DecisionState): Double = when (state) {
        DecisionState.STRONG_LONG, DecisionState.LONG -> 1.0
        DecisionState.STRONG_SHORT, DecisionState.SHORT -> -1.0
        DecisionState.NEUTRAL, DecisionState.NO_TRADE -> 0.0
    }

    fun evaluate(
        proposal: DecisionProposal,
        features: MetaFeatures,
        metaLabeler: DecisionMetaLabeler,
        regime: MarketRegimeState,
        newsVeto: Boolean,
        executionMode: ExecutionMode,
        fallback: DecisionProposal
    ): AdaptiveDecision {
        val threshold = thresholdFor(regime)
        val regimeLabel = regime.label
        val modeLabel = executionMode.label
        val calibrated = if (metaLabeler.isColdStart) {
            proposal.confidence.coerceIn(0.0, 1.0)
        } else {
            metaLabeler.probability(features)
        }

        // A flat verdict is not a directional entry; keep it as recorded.
        if (!isDirectional(proposal.state)) {
            return AdaptiveDecision(
                state = proposal.state,
                confidence = proposal.confidence,
                source = proposal.source,
                reason = proposal.reason,
                newsVeto = newsVeto,
                regimeState = regimeLabel,
                executionMode = modeLabel,
                calibratedProbability = calibrated,
                threshold = threshold
            )
        }

        // An active macro-risk veto blocks any directional entry.
        if (newsVeto) {
            return AdaptiveDecision(
                state = DecisionState.NEUTRAL,
                confidence = 0.0,
                source = DecisionSource.DETERMINISTIC,
                reason = "Deterministic Fallback: trade vetoed by News Catalyst Engine macro risk veto.",
                newsVeto = true,
                regimeState = regimeLabel,
                executionMode = modeLabel,
                calibratedProbability = calibrated,
                threshold = threshold
            )
        }

        // Only a model proposal passes through the meta-label gate; the
        // deterministic rules already are the fallback and keep their verdict.
        if (proposal.source != DecisionSource.AI_DECISION_ENGINE) {
            return AdaptiveDecision(
                state = proposal.state,
                confidence = proposal.confidence,
                source = proposal.source,
                reason = proposal.reason,
                newsVeto = newsVeto,
                regimeState = regimeLabel,
                executionMode = modeLabel,
                calibratedProbability = calibrated,
                threshold = threshold
            )
        }

        if (calibrated >= threshold) {
            return AdaptiveDecision(
                state = proposal.state,
                confidence = calibrated,
                source = DecisionSource.AI_DECISION_ENGINE,
                reason = "${proposal.reason} [AI Decision Engine calibrated ${format(calibrated)} " +
                    ">= ${format(threshold)} act threshold, $regimeLabel]",
                newsVeto = newsVeto,
                regimeState = regimeLabel,
                executionMode = modeLabel,
                calibratedProbability = calibrated,
                threshold = threshold
            )
        }

        return AdaptiveDecision(
            state = fallback.state,
            confidence = fallback.confidence,
            source = DecisionSource.DETERMINISTIC,
            reason = "Deterministic Fallback: AI Decision Engine calibrated ${format(calibrated)} " +
                "< ${format(threshold)} act threshold ($regimeLabel), so the rules answer.",
            newsVeto = newsVeto,
            regimeState = regimeLabel,
            executionMode = modeLabel,
            calibratedProbability = calibrated,
            threshold = threshold
        )
    }

    private fun format(value: Double): String = String.format(Locale.US, "%.2f", value)
}
