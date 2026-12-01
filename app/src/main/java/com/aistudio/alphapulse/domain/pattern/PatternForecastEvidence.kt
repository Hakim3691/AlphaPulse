package com.aistudio.alphapulse.domain.pattern

/**
 * The mounted TSFM ensemble's read on one pattern horizon.
 *
 * Why this exists
 * ---------------
 * The price ledger already blends Chronos-Bolt and TimesFM into the cone it audits, but the
 * pattern ledger was scoring pure candle geometry. That made "pattern prediction" a second,
 * weaker product hiding inside the same screen: two ledgers that disagree about whether a
 * model was consulted. This type carries the same models' weighted median move into the
 * pattern prediction, so the pattern row records which TSFMs spoke and whether they agreed
 * with the formation the classifier found.
 *
 * Rules
 * -----
 * The classifier remains the only source of the *pattern*: settlement is graded against
 * realized geometry, so a model must never fabricate the thing it would later be scored on.
 * The ensemble may only move the prior by a bounded amount ([AGREEMENT_BONUS] /
 * [CONTRADICTION_PENALTY]) and only when its drift clears [MIN_DRIFT_PCT]. No mounted model,
 * no forecast, or a flat forecast leaves the geometry untouched.
 *
 * C-73 adds the other reading: [mlProbability] is the same models' probability that the
 * candles still needed to finish a forming sequence will print as the formation requires,
 * with [agreement], [stalenessMs] and [weightHealth] as the terms that are allowed to damp
 * it. It is null for a completed formation, which has no candle left to predict.
 *
 * Spec Ref: Directive §4 SGD Pipeline, §16 Model Strategy, C-25
 */
data class PatternForecastEvidence(
    /** `chronos`, `timesfm`, `chronos+timesfm`; empty when no model produced a forecast. */
    val provider: String = "",
    /** Weighted ensemble median move over the horizon, in percent of spot. */
    val driftPct: Double = 0.0,
    /** True when the models point the same way as the formation; null when undecidable. */
    val aligned: Boolean? = null,
    /** Probability the remaining candles of a forming formation complete, or null. */
    val mlProbability: Double? = null,
    /** `1 - |pA - pB|` between the two answering models; null with fewer than two. */
    val agreement: Double? = null,
    /** Age of the oldest contributing forecast at issue time; null when none answered. */
    val stalenessMs: Long? = null,
    /** Contributing members' share against the nominal mounted share, in [0, 1]. */
    val weightHealth: Double? = null,
    /** C-74: Binance feed latency in millis at issue time; null when unknown. Used to dampen
     * confidence when the feed is degraded (>250ms) or unreachable (9999ms). */
    val latencyMs: Long? = null
) {

    /** Whether a mounted model actually contributed to this row. */
    val available: Boolean get() = provider.isNotEmpty()

    companion object {

        /** A move smaller than this is noise; it must not re-rank a formation. */
        const val MIN_DRIFT_PCT = 0.005

        /** Confidence added when the ensemble confirms the formation's direction. */
        const val AGREEMENT_BONUS = 0.05

        /** Confidence removed when the ensemble contradicts it. */
        const val CONTRADICTION_PENALTY = 0.10

        /** Recorded when no mounted model produced a forecast for the horizon. */
        val NONE = PatternForecastEvidence()
    }
}
