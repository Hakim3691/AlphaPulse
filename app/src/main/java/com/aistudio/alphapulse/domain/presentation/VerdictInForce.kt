package dev.daemonlogic.alphapulse.domain.presentation

import dev.daemonlogic.alphapulse.data.repository.DecisionLedgerRow

/**
 * §21 / C-29 — which verdict the ledger should read as still in force.
 *
 * Why this exists
 * ---------------
 * Coalescing ([dev.daemonlogic.alphapulse.data.repository.DecisionCoalescing]) writes one
 * row per verdict, not one per evaluation cycle, so the row a quiet coin shows is the
 * `NEUTRAL` that is *still* its call — it just looked identical to a stale row from
 * hours ago, because nothing on the row said so. The newest verdict per coin and
 * reference horizon is that live call, and it stays in force only while it is still
 * pending: once the forecast under it settles the verdict has been graded and there is
 * nothing left in force for that horizon. The marker is therefore a pure projection over
 * the rows already on screen — no schema change, no second table, nothing to keep in
 * sync with the audit trail.
 *
 * Grouping is per horizon on purpose: a 1h verdict issued an hour ago is still the
 * call for its horizon even after the 5m verdict has moved on.
 *
 * Spec Ref: §21 Prediction Audit Ledger, §29 Decision Router, C-29
 */
object VerdictInForce {

    const val LABEL_IN_FORCE = "IN FORCE"
    const val LABEL_EXPIRED = "EXPIRED"

    /**
     * C-80: a verdict that outlived its horizon is expired, not in force.
     *
     * Why this exists
     * ---------------
     * The ledger marked the newest pending verdict `IN FORCE` forever, because a verdict
     * without a covering settled forecast simply stayed pending (C-29's grading rule). The
     * released build showed a 15m call reading `since 22:36:33` long after its horizon had
     * passed, which looked like a decision that never expired. Expiry is a projection, not a
     * rewrite: once `issuedTimestamp + horizon` has elapsed, the call is labelled EXPIRED and
     * stops claiming to be live, without touching a row that a later settlement can still grade.
     */
    fun horizonMs(referenceHorizon: String): Long? {
        val trimmed = referenceHorizon.trim().lowercase(java.util.Locale.US)
        if (trimmed.isEmpty()) return null
        val amount = trimmed.dropLast(1).toIntOrNull() ?: return null
        if (amount <= 0) return null
        return when (trimmed.last()) {
            'm' -> amount * 60_000L
            'h' -> amount * 3_600_000L
            'd' -> amount * 86_400_000L
            else -> null
        }
    }

    /** True when the verdict is still ungraded and its horizon has elapsed. */
    fun isExpired(row: DecisionLedgerRow, nowMs: Long): Boolean {
        if (row.settled) return false
        val horizon = horizonMs(row.record.referenceHorizon) ?: return false
        return nowMs >= row.record.issuedTimestamp + horizon
    }

    /** Ids of the newest pending verdicts whose own horizon has already elapsed. */
    fun expiredIds(rows: List<DecisionLedgerRow>, nowMs: Long): Set<String> = rows
        .groupBy { it.record.symbol to it.record.referenceHorizon }
        .values
        .mapNotNull { group ->
            group.maxWithOrNull(compareBy({ it.record.issuedTimestamp }, { it.record.id }))
        }
        .filter { isExpired(it, nowMs) }
        .map { it.record.id }
        .toSet()

    /** `IN FORCE`, `EXPIRED`, or null for an older row that keeps its PENDING label. */
    fun label(row: DecisionLedgerRow, nowMs: Long): String? {
        if (row.settled) return null
        if (isExpired(row, nowMs)) return LABEL_EXPIRED
        return if (ids(listOf(row)).contains(row.record.id)) LABEL_IN_FORCE else null
    }

    /**
     * Ids of the verdicts still in force: the newest row of each (symbol, reference
     * horizon) group, when that newest row is still pending.
     */
    fun ids(rows: List<DecisionLedgerRow>): Set<String> = rows
        .groupBy { it.record.symbol to it.record.referenceHorizon }
        .values
        .mapNotNull { group ->
            // Ties on the timestamp resolve by id so the marker never flickers between
            // two rows written in the same millisecond.
            group.maxWithOrNull(
                compareBy({ it.record.issuedTimestamp }, { it.record.id })
            )
        }
        .filter { !it.settled }
        .map { it.record.id }
        .toSet()
}
