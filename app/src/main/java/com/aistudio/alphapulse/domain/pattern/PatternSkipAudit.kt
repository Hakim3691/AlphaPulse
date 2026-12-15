package dev.daemonlogic.alphapulse.domain.pattern

/**
 * C-72: the `§73 skip` line is state, not an event.
 *
 * Why this exists
 * ---------------
 * A horizon with no open prediction is re-evaluated every cycle, so an unconditioned audit
 * line printed the same refusal every few seconds and pushed the `§73 issue` lines — the
 * ones that describe a row that was actually written — out of logcat.
 *
 * This class decides whether a refusal is worth printing: once per boundary, plus once more
 * whenever the refusal itself changes. "Changed" means the reason, the sequence or the slot
 * changed. The composite's confidence is not part of that signature on purpose: the newest
 * candle is still printing inside the boundary, so the number drifts every tick without the
 * decision changing.
 *
 * Spec Ref: C-72, SPEC_TRACEABILITY §73
 */
class PatternSkipAudit(private val limit: Int = DEFAULT_LIMIT) {

    /** boundary id -> the refusal signature that was last printed for it. */
    private val printed = LinkedHashMap<String, String>()

    /** Whether this refusal is new for [boundaryId], recording it when it is. */
    fun shouldLog(boundaryId: String, attempt: PatternLedgerEngine.PatternIssueAttempt): Boolean =
        shouldLog(boundaryId, signatureOf(attempt))

    /** Whether this refusal is new for [boundaryId], recording it when it is. */
    fun shouldLog(boundaryId: String, signature: String): Boolean {
        if (printed[boundaryId] == signature) return false
        if (printed.size >= limit && boundaryId !in printed) {
            val oldest = printed.keys.firstOrNull() ?: return true
            printed.remove(oldest)
        }
        printed[boundaryId] = signature
        return true
    }

    /** Forget every boundary, so the next refusal reads as news again (the ledger was cleared). */
    fun clear() {
        printed.clear()
    }

    companion object {

        /** Enough boundaries for several symbols on every horizon without unbounded growth. */
        const val DEFAULT_LIMIT = 512

        /** The refusal itself: its reason, the sequence it named and the slot it stood at. */
        fun signatureOf(attempt: PatternLedgerEngine.PatternIssueAttempt): String =
            "${attempt.skip}|${attempt.stage?.patternId ?: "-"}|${attempt.stage?.slotLabel ?: "-"}"
    }
}
