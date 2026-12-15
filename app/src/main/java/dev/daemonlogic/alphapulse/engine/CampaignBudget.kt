package dev.daemonlogic.alphapulse.engine

import dev.daemonlogic.alphapulse.data.model.RiskEnvelope
import java.util.Locale
import kotlin.math.floor
import kotlin.math.max

/**
 * C-95 — a planned book is sized by the operator's wallet, never by a literal.
 *
 * Every production caller of [CampaignEngine.planCampaigns] omitted the old
 * `totalRiskBudgetUsd` argument, so the default `1000.0` sized the whole desk: a user who
 * configured a $1 gross cap still saw `$500` and `$280` boards, and the risk engine then
 * refused them for breaching a cap the sizing had never read. Budgets now come from
 * `RiskEnvelope.maxGrossExposureUsd` less whatever is already live, and the finished book
 * is normalised to fit it — role shares (two primaries are already 100% of the envelope)
 * and the §15 bias overlay can no longer over-subscribe it.
 *
 * Spec Ref: §20 Exposure Safety, §36, C-95
 */
object CampaignBudget {

    /**
     * The §37 replay harness's own sandbox envelope. A replay measures a strategy over
     * history, not the operator's wallet, and it never reaches the staging gate; keeping
     * the number here means the production path has no fallback to inherit.
     */
    const val REPLAY_SANDBOX_USD: Double = 1_000.0

    /** Gross exposure still available to new boards, or `0.0` when there is none. */
    fun envelopeFor(envelope: RiskEnvelope): Double {
        val cap = envelope.maxGrossExposureUsd
        if (!cap.isFinite() || cap <= 0.0) return 0.0
        val live = envelope.currentGrossExposureUsd
        if (!live.isFinite() || live < 0.0) return cap
        return max(0.0, cap - live)
    }

    /** A whole number of cents, rounded down: a printed budget is never more than allocated. */
    fun cents(value: Double): Double {
        if (!value.isFinite() || value <= 0.0) return 0.0
        return floor(value * 100.0 + 1e-9) / 100.0
    }

    /**
     * Scales [budgets] down so their sum is at most [envelopeUsd].
     *
     * A book that already fits is returned unchanged (to the cent). A book that does not
     * is scaled proportionally, floored per board, and the sub-cent remainder is given to
     * the largest board so the envelope is used without ever being exceeded.
     */
    fun fit(budgets: List<Double>, envelopeUsd: Double): List<Double> {
        if (budgets.isEmpty()) return budgets
        val cap = if (envelopeUsd.isFinite()) max(0.0, envelopeUsd) else 0.0
        val positive = budgets.map { if (it.isFinite() && it > 0.0) it else 0.0 }
        val demand = positive.sum()
        if (demand <= 0.0) return budgets.map { 0.0 }
        if (demand <= cap) return positive.map { cents(it) }

        val factor = cap / demand
        val floored = positive.map { cents(it * factor) }
        val largest = floored.indices.maxByOrNull { floored[it] } ?: return floored
        val remaining = cents(cap - floored.sum())
        if (remaining <= 0.0) return floored
        return floored.mapIndexed { i, value ->
            if (i == largest) cents(value + remaining) else value
        }
    }

    /**
     * C-95: the board's own label. A $1 wallet used to print `$0` for every board because
     * the card truncated to whole dollars; below $10 the budget is printed to the cent.
     */
    fun label(usd: Double): String {
        if (!usd.isFinite() || usd <= 0.0) return "$0"
        return when {
            usd >= 10_000.0 -> String.format(Locale.US, "$%,.0f", usd)
            usd >= 1_000.0 -> String.format(Locale.US, "$%,.0f", usd)
            usd >= 10.0 -> String.format(Locale.US, "$%.0f", usd)
            else -> String.format(Locale.US, "$%.2f", usd)
        }
    }
}
