package dev.daemonlogic.alphapulse.domain.pattern

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * C-75 — a pattern row is graded on the first bar that closes at or after its boundary.
 *
 * The released build left 5m/15m/30m/1h rows reading `Evaluating` for far longer than
 * their horizon. The target clock is the price ledger's phase-locked minute grid, so a
 * 22:51 target sits inside the 22:45-23:00 bar; settlement demanded a bar whose open time
 * equalled `target - horizon`, which such a series never contains. The clock stays as it
 * is (C-23); only the bar chosen to grade it changes.
 *
 * Spec Ref: §73 Pattern Ledger, C-23, C-75
 */
class PatternSettlementAlignmentBddSpec {

    private fun bar(openTime: Long, close: Double = 100.0) = PatternCandle(
        openTime = openTime,
        open = close,
        high = close + 0.5,
        low = close - 0.5,
        close = close,
        volume = 10.0
    )

    /** Thirty flat 1-minute bars: enough for two 15m bars. */
    private fun oneMinuteBars(count: Int = 30, startClose: Double = 100.0): List<PatternCandle> =
        (0 until count).map { index ->
            bar(openTime = index * 60_000L, close = startClose + index * 0.1)
        }

    private fun model(horizon: PatternHorizon) = PatternSgdModel.fromCsv(
        classes = PatternTaxonomy.idsFor(horizon),
        learningRate = PatternSgdModel.DEFAULT_LEARNING_RATE,
        csv = ""
    )

    private fun entryAt(targetTime: Long, horizon: PatternHorizon): PatternLedgerEntry =
        PatternLedgerEntry(
            id = "SOLUSDT-${horizon.id}-$targetTime",
            asset = "SOL",
            horizon = horizon.id,
            targetTime = targetTime,
            issuedTimestamp = 0L,
            predictedPatternId = "DOJI",
            predictedPatternName = "Doji",
            predictedCategory = "Continuation",
            confidence = 0.60,
            status = PatternLedgerEngine.STATUS_PENDING,
            sgdAction = ""
        )

    @Test
    fun `given a 15m target inside a bar when that bar has closed then the row settles`() {
        val horizon = PatternHorizon.M15
        val entry = entryAt(targetTime = 1_200_000L, horizon = horizon)

        val settlement = PatternLedgerEngine.settle(
            entry = entry,
            candles = oneMinuteBars(),
            horizon = horizon,
            model = model(horizon),
            nowMs = 1_800_000L
        )

        assertTrue(
            "a 15m row must not wait for a minute that a 15m series cannot contain",
            settlement.entry.settled
        )
        assertEquals(PatternLedgerEngine.STATUS_SETTLED, settlement.entry.status)
    }

    @Test
    fun `given a 15m target inside a bar when that bar has not closed yet then the row still evaluates`() {
        val horizon = PatternHorizon.M15
        val entry = entryAt(targetTime = 1_200_000L, horizon = horizon)

        val settlement = PatternLedgerEngine.settle(
            entry = entry,
            candles = oneMinuteBars(),
            horizon = horizon,
            model = model(horizon),
            nowMs = 1_500_000L
        )

        assertEquals(PatternLedgerEngine.STATUS_EVALUATING, settlement.entry.status)
    }

    @Test
    fun `given a 1h target when the containing hourly bar closes then the row settles`() {
        val horizon = PatternHorizon.H1
        val entry = entryAt(targetTime = 3_900_000L, horizon = horizon)

        val settlement = PatternLedgerEngine.settle(
            entry = entry,
            candles = oneMinuteBars(count = 120),
            horizon = horizon,
            model = model(horizon),
            nowMs = 7_200_000L
        )

        assertTrue(settlement.entry.settled)
    }

    @Test
    fun `given a 1m target when its aligned bar closes then settlement is unchanged`() {
        val horizon = PatternHorizon.M1
        val entry = entryAt(targetTime = 300_000L, horizon = horizon)

        val settlement = PatternLedgerEngine.settle(
            entry = entry,
            candles = oneMinuteBars(),
            horizon = horizon,
            model = model(horizon),
            nowMs = 300_000L
        )

        assertTrue(settlement.entry.settled)
    }
}
