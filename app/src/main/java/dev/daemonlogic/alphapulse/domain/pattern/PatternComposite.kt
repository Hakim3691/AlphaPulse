package dev.daemonlogic.alphapulse.domain.pattern

import kotlin.math.min
import kotlin.math.round

/**
 * The composite confidence of a pattern prediction (C-72).
 *
 * Why this exists
 * ---------------
 * The ledger used to display the classifier's geometry heuristic with a bounded +/- nudge
 * from the ensemble. That treats a formation that has fully printed and one that has not as
 * the same kind of claim, and it hides how much of the number is measurement versus forecast.
 *
 * The rule here is explicit and auditable:
 *
 * ```
 * confidence = (fit + directionNudge) * realisedShare
 *            + mlProbability * mlShare * agreementDamp * staleDamp * healthDamp
 * ```
 *
 * - `realisedShare` is the fraction of the formation that has actually occurred, `mlShare`
 *   the rest. A completed formation therefore reproduces C-25 exactly: the classifier's
 *   confidence plus the bounded bonus/penalty, with no model term at all.
 * - The model term carries the damping, so disagreement, a stale forecast and a degenerate
 *   weight share can only lower what the models are allowed to claim.
 * - A composite below [PatternClassifier.MIN_CONFIDENCE] is not a formation: the caller
 *   issues no row rather than clamping a weak claim up to the floor.
 *
 * Spec Ref: Directive §4, C-25, C-72, C-73
 */
object PatternComposite {

    /** Agreement maps onto [AGREEMENT_FLOOR, 1]: total disagreement halves the model term. */
    const val AGREEMENT_FLOOR = 0.50

    /** Each bar of staleness beyond the horizon costs this much of the model term. */
    const val STALE_STEP = 0.10

    /** Staleness damping never goes below this. */
    const val STALE_FLOOR = 0.60

    /** A contributing share at or above this fraction of nominal is healthy. */
    const val HEALTH_FLOOR = 0.50

    /** Applied to the model term when the contributing shares are degenerate. */
    const val HEALTH_DAMP = 0.85

    /** Feed latency beyond this threshold is considered degraded. */
    const val LATENCY_THRESHOLD_MS = 250L

    /** Feed latency beyond this threshold is considered severely degraded. */
    const val LATENCY_SEVERE_MS = 1000L

    /** Applied to the model term when latency is degraded. */
    const val LATENCY_DAMP_DEGRADED = 0.85

    /** Applied to the model term when latency is severely degraded. */
    const val LATENCY_DAMP_SEVERE = 0.60

    /** Hard ceiling: a displayed probability is never 1.00. */
    const val CEILING = 0.99

    /** Recorded when the composite cannot clear the classifier's own floor. */
    const val REFUSED_BELOW_FLOOR = "composite below classifier floor"

    data class Result(
        val geometryFit: Double,
        val realizedShare: Double,
        val mlProbability: Double?,
        val mlShare: Double,
        val agreement: Double?,
        val stalenessMs: Long?,
        val weightHealth: Double?,
        val realizedTerm: Double,
        val mlTerm: Double,
        val confidence: Double,
        val refusal: String?
    ) {
        val issued: Boolean get() = refusal == null
    }

    /**
     * @param fit structural fit of the candles that have occurred, in [0, 1]
     * @param completedSlots how many of the formation's candles are realised
     * @param totalSlots how many the formation is made of
     * @param aligned C-25's direction verdict, or null when the ensemble has no opinion
     * @param forecast the mounted models' evidence, including the per-slot probability
     * @param barMs the horizon's bar length, the staleness unit
     */
    fun evaluate(
        fit: Double,
        completedSlots: Int,
        totalSlots: Int,
        aligned: Boolean?,
        forecast: PatternForecastEvidence,
        barMs: Long
    ): Result {
        val total = totalSlots.coerceAtLeast(1)
        val completed = completedSlots.coerceIn(0, total)
        val realizedShare = completed.toDouble() / total
        val mlShare = 1.0 - realizedShare

        val geometry = fit.coerceIn(0.0, 1.0) + when (aligned) {
            true -> PatternForecastEvidence.AGREEMENT_BONUS
            false -> -PatternForecastEvidence.CONTRADICTION_PENALTY
            null -> 0.0
        }
        val realizedTerm = geometry * realizedShare

        val mlProbability = forecast.mlProbability?.coerceIn(0.0, 1.0)
        val mlTerm = if (mlProbability == null) {
            0.0
        } else {
            mlProbability * mlShare * agreementDamp(forecast.agreement) *
                staleDamp(forecast.stalenessMs, barMs) * healthDamp(forecast.weightHealth) *
                latencyDamp(forecast.latencyMs)
        }

        val composite = realizedTerm + mlTerm
        val rounded = round(min(CEILING, composite) * 100.0) / 100.0
        val refusal = if (composite < PatternClassifier.MIN_CONFIDENCE) REFUSED_BELOW_FLOOR else null

        return Result(
            geometryFit = fit,
            realizedShare = realizedShare,
            mlProbability = mlProbability,
            mlShare = mlShare,
            agreement = forecast.agreement,
            stalenessMs = forecast.stalenessMs,
            weightHealth = forecast.weightHealth,
            realizedTerm = realizedTerm,
            mlTerm = mlTerm,
            confidence = rounded,
            refusal = refusal
        )
    }

    private fun agreementDamp(agreement: Double?): Double {
        if (agreement == null) return 1.0
        return AGREEMENT_FLOOR + (1.0 - AGREEMENT_FLOOR) * agreement.coerceIn(0.0, 1.0)
    }

    private fun staleDamp(stalenessMs: Long?, barMs: Long): Double {
        if (stalenessMs == null || barMs <= 0L || stalenessMs <= barMs) return 1.0
        val extraBars = stalenessMs.toDouble() / barMs - 1.0
        return (1.0 - STALE_STEP * extraBars).coerceAtLeast(STALE_FLOOR)
    }

    private fun healthDamp(health: Double?): Double {
        if (health == null) return 1.0
        return if (health >= HEALTH_FLOOR) 1.0 else HEALTH_DAMP
    }

    /**
     * Latency dampening: when the Binance feed is degraded (>250ms) or unreachable
     * (9999ms), the model term is dampened so stale data cannot inflate confidence.
     * Unknown latency (null) is treated as healthy (no dampening).
     */
    fun latencyDamp(latencyMs: Long?): Double {
        if (latencyMs == null) return 1.0
        return when {
            latencyMs >= LATENCY_SEVERE_MS -> LATENCY_DAMP_SEVERE
            latencyMs >= LATENCY_THRESHOLD_MS -> LATENCY_DAMP_DEGRADED
            else -> 1.0
        }
    }
}
