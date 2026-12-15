package dev.daemonlogic.alphapulse.domain.pattern

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * C-72 — the `§73 skip` audit line is a state change, not a heartbeat.
 *
 * A horizon with no open prediction re-runs the issuing path every cycle, so an unconditioned
 * refusal line repeats every few seconds and buries the `§73 issue` rows an operator is
 * actually reviewing. These scenarios pin the two reasons a refusal is still worth printing:
 * the boundary is new, or the refusal itself changed.
 *
 * Spec Ref: C-72, SPEC_TRACEABILITY §73
 */
class PatternSkipAuditBddSpec {

    private fun bar(o: Double, h: Double, l: Double, c: Double, openTime: Long) =
        PatternCandle(openTime = openTime, open = o, high = h, low = l, close = c, volume = 10.0)

    /** One of three morning-star candles: a real sequence the floor refuses. */
    private fun underFloor() = PatternLedgerEngine.attempt(
        symbol = "VVVUSDT",
        candles = listOf(
            bar(100.0, 101.6, 99.9, 101.5, 0L),
            bar(101.4, 101.5, 100.0, 100.2, 900_000L)
        ),
        horizon = PatternHorizon.M15,
        nowMs = 5_341_000L
    )

    /** Two 1h bars: that horizon's structures have no slot template, so nothing is forming. */
    private fun noFormation() = PatternLedgerEngine.attempt(
        symbol = "VVVUSDT",
        candles = listOf(
            bar(100.0, 101.0, 99.0, 100.5, 0L),
            bar(100.5, 101.5, 99.5, 101.0, 3_600_000L)
        ),
        horizon = PatternHorizon.H1,
        nowMs = 7_241_000L
    )

    @Test
    fun `given the same boundary refused identically every cycle when it is audited then it is printed once`() {
        val audit = PatternSkipAudit()
        val boundary = PatternLedgerEngine.idOf("VVVUSDT", PatternHorizon.M15, 6_240_000L)

        assertTrue("the first refusal of a boundary is news", audit.shouldLog(boundary, underFloor()))
        assertFalse(
            "the same refusal on the next cycle must not print again",
            audit.shouldLog(boundary, underFloor())
        )
        assertFalse(
            "and it must stay quiet for the rest of the boundary",
            audit.shouldLog(boundary, underFloor())
        )
    }

    @Test
    fun `given a boundary whose refusal changes when it is audited then the change is printed`() {
        val audit = PatternSkipAudit()
        val boundary = PatternLedgerEngine.idOf("VVVUSDT", PatternHorizon.M15, 6_240_000L)

        assertTrue(audit.shouldLog(boundary, noFormation()))
        assertTrue(
            "a different reason on the same boundary is a new decision",
            audit.shouldLog(boundary, underFloor())
        )
        assertFalse("and the new refusal is not repeated either", audit.shouldLog(boundary, underFloor()))
    }

    @Test
    fun `given the next boundary with the same refusal when it is audited then it is printed once more`() {
        val audit = PatternSkipAudit()

        assertTrue(audit.shouldLog(PatternLedgerEngine.idOf("VVVUSDT", PatternHorizon.M15, 6_240_000L), underFloor()))
        assertTrue(
            "a new boundary is a new decision even when the refusal reads the same",
            audit.shouldLog(PatternLedgerEngine.idOf("VVVUSDT", PatternHorizon.M15, 7_140_000L), underFloor())
        )
    }

    @Test
    fun `given more boundaries than the audit holds when they are remembered then the oldest is forgotten`() {
        val audit = PatternSkipAudit(limit = 2)

        assertTrue(audit.shouldLog("a", underFloor()))
        assertTrue(audit.shouldLog("b", underFloor()))
        assertTrue(audit.shouldLog("c", underFloor()))
        assertTrue(
            "the memo is bounded, so a forgotten boundary prints again instead of growing forever",
            audit.shouldLog("a", underFloor())
        )
    }
}
