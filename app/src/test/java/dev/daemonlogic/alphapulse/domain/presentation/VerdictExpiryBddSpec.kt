package dev.daemonlogic.alphapulse.domain.presentation

import dev.daemonlogic.alphapulse.data.db.DecisionRecordEntity
import dev.daemonlogic.alphapulse.data.repository.DecisionLedgerRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * C-80 — a verdict that outlived its horizon is expired, not in force.
 *
 * The released build showed a 15m call reading `since 22:36:33` long after 15m had
 * passed. C-29 grades a verdict only when a covering forecast settles, so a verdict with
 * no covering forecast stayed pending forever and the ledger kept calling it live.
 * Expiry is a projection over the rows: no row is rewritten, and a later settlement can
 * still grade it.
 *
 * Spec Ref: §21 Audit Ledger, §29 Decision Router, C-29, C-80
 */
class VerdictExpiryBddSpec {

    private val base = 1_700_000_000_000L

    private fun row(
        id: String,
        issued: Long,
        horizon: String = "15m",
        settled: Boolean = false
    ) = DecisionLedgerRow(
        record = DecisionRecordEntity(
            id = id,
            symbol = "SOLUSDT",
            issuedTimestamp = issued,
            state = "LONG",
            confidence = 0.62,
            source = "NEEDLE3",
            referenceHorizon = horizon,
            reason = "Needle 3: long"
        ),
        settled = settled,
        hit = if (settled) true else null
    )

    @Test
    fun `given a 15m verdict past its horizon with no settlement when projected then it expires`() {
        val verdict = row(id = "a", issued = base)

        assertTrue(VerdictInForce.isExpired(verdict, base + 15 * 60_000L))
        assertEquals(VerdictInForce.LABEL_EXPIRED, VerdictInForce.label(verdict, base + 15 * 60_000L))
        assertEquals(setOf("a"), VerdictInForce.expiredIds(listOf(verdict), base + 15 * 60_000L))
    }

    @Test
    fun `given a verdict still inside its horizon when projected then it is in force`() {
        val verdict = row(id = "a", issued = base)

        assertFalse(VerdictInForce.isExpired(verdict, base + 14 * 60_000L))
        assertEquals(
            VerdictInForce.LABEL_IN_FORCE,
            VerdictInForce.label(verdict, base + 14 * 60_000L)
        )
        assertEquals(emptySet<String>(), VerdictInForce.expiredIds(listOf(verdict), base + 14 * 60_000L))
    }

    @Test
    fun `given a graded verdict when projected then expiry does not override the grade`() {
        val verdict = row(id = "a", issued = base, settled = true)

        assertFalse(VerdictInForce.isExpired(verdict, base + 3_600_000L))
        assertEquals(null, VerdictInForce.label(verdict, base + 3_600_000L))
    }

    @Test
    fun `given an hourly verdict and a fifteen minute verdict when an hour has passed then only the fast one expires`() {
        val fast = row(id = "a", issued = base, horizon = "15m")
        val slow = row(id = "b", issued = base, horizon = "1h")
        val now = base + 30 * 60_000L

        assertEquals(setOf("a"), VerdictInForce.expiredIds(listOf(fast, slow), now))
        assertEquals(VerdictInForce.LABEL_IN_FORCE, VerdictInForce.label(slow, now))
    }
}
