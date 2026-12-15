package dev.daemonlogic.alphapulse.domain.pattern

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * §2-§4 / C-72 — a formation is a sequence of slots, not an all-or-nothing trigger.
 *
 * Before this spec the ledger only ever issued a pattern once every candle of it had
 * printed, so "the formation is developing" was unrepresentable: candle 1 of 3 and the
 * confirmation candle produced the same (absent) answer. These scenarios pin the slot
 * alignment — which pattern is forming, how many of its candles have already occurred,
 * and which candle is the current one — while leaving the *identity* of a completed
 * formation where C-23 put it: with the deterministic classifier.
 *
 * Spec Ref: Directive §2 Validity Framework, §3 Taxonomy, C-72
 */
class PatternSequenceBddSpec {

    private fun bar(
        o: Double,
        h: Double,
        l: Double,
        c: Double,
        openTime: Long = 0L
    ) = PatternCandle(openTime = openTime, open = o, high = h, low = l, close = c, volume = 10.0)

    /** A downtrend that a Morning Star's first (bearish) candle can sit at the end of. */
    private fun downtrend(): List<PatternCandle> = listOf(
        bar(106.0, 106.4, 105.2, 105.4),
        bar(105.4, 105.8, 104.4, 104.6),
        bar(104.6, 105.0, 103.6, 103.8),
        bar(103.8, 104.2, 102.8, 103.0)
    )

    /** A full-bodied bearish bar: slot 1 of 3 of a Morning Star. */
    private fun morningStarFirst() = bar(103.0, 103.2, 101.0, 101.2)

    /** A small-bodied hesitation bar: slot 2 of 3. */
    private fun morningStarSecond() = bar(101.2, 101.5, 100.9, 101.1)

    /** The confirmation bar that closes above the first candle's midpoint (102.1). */
    private fun morningStarThird() = bar(101.1, 102.6, 101.0, 102.4)

    @Test
    fun `given the first candle of a morning star when the sequence is aligned then it is recognised as slot one of three rather than no pattern`() {
        val stage = PatternSequence.stage(
            downtrend() + morningStarFirst(),
            PatternHorizon.M15,
            "morning-star"
        ) ?: throw AssertionError("A bearish first candle must open a Morning Star sequence")

        assertEquals("morning-star", stage.patternId)
        assertEquals(3, stage.totalSlots)
        assertEquals(1, stage.completedSlots)
        assertEquals(0, stage.currentIndex)
        assertEquals(2, stage.remainingSlots)
        assertEquals("1/3", stage.slotLabel)
        assertTrue("the realised slot must be fully fitted: ${stage.fitScore}", stage.fitScore >= 0.99)
        assertEquals(SlotDirection.DOWN, stage.expectationAt(0))
        assertEquals(SlotDirection.NEUTRAL, stage.expectationAt(1))
        assertEquals(SlotDirection.UP, stage.expectationAt(2))
    }

    @Test
    fun `given two of three morning star candles when the sequence is aligned then the current candle is slot two and only the confirmation remains`() {
        val stage = PatternSequence.stage(
            downtrend() + morningStarFirst() + morningStarSecond(),
            PatternHorizon.M15,
            "morning-star"
        ) ?: throw AssertionError("A hesitation bar after the first candle must keep the sequence alive")

        assertEquals("morning-star", stage.patternId)
        assertEquals(2, stage.completedSlots)
        assertEquals(1, stage.currentIndex)
        assertEquals(1, stage.remainingSlots)
        assertEquals("2/3", stage.slotLabel)
        assertEquals(2, stage.nextSlot)
        assertFalse(stage.complete)
    }

    @Test
    fun `given all three candles when the sequence is aligned then the formation is complete and the classifier owns its identity`() {
        val series = downtrend() + morningStarFirst() + morningStarSecond() + morningStarThird()
        val stage = PatternSequence.stage(series, PatternHorizon.M15, "morning-star")
            ?: throw AssertionError("A completed Morning Star must still align to its slots")

        assertTrue("the sequence must be complete: $stage", stage.complete)
        assertEquals(3, stage.completedSlots)
        assertEquals(0, stage.remainingSlots)
        assertEquals("3/3", stage.slotLabel)

        val completed = PatternClassifier.classify(series, PatternHorizon.M15)
            .firstOrNull { it.id == "morning-star" }
        assertTrue("the deterministic classifier must still name the completed formation", completed != null)
    }

    @Test
    fun `given a confirmation candle that closes back below the first candle when the sequence is aligned then the failed confirmation is not a completed slot`() {
        // The third candle exists, but it invalidates the formation instead of confirming it.
        val invalidating = bar(101.1, 101.3, 99.4, 99.6)
        val series = downtrend() + morningStarFirst() + morningStarSecond() + invalidating

        val stage = PatternSequence.stage(series, PatternHorizon.M15, "morning-star")
        assertTrue(
            "an invalidated confirmation must never be reported as a completed morning star",
            stage == null || !stage.complete
        )
        assertNull(
            "the classifier must not claim the formation either",
            PatternClassifier.classify(series, PatternHorizon.M15).firstOrNull { it.id == "morning-star" }
        )
    }

    @Test
    fun `given a candle that contradicts the first slot when the sequence is aligned then the prefix is rejected`() {
        // A bullish bar cannot be slot 1 (a bearish candle) of a Morning Star.
        val bullish = bar(101.0, 103.4, 100.8, 103.2)

        assertNull(
            "a contradictory prior candle must void the prefix rather than be force-fitted",
            PatternSequence.stage(downtrend() + bullish, PatternHorizon.M15, "morning-star")
        )
    }

    @Test
    fun `given a formation bound to another horizon when the sequence is aligned then it is not offered`() {
        // Morning Star is a 15m formation; a 1m screen must never claim it.
        assertNull(
            PatternSequence.stage(
                downtrend() + morningStarFirst() + morningStarSecond(),
                PatternHorizon.M1,
                "morning-star"
            )
        )
    }

    @Test
    fun `given a series with several possible readings when it is aligned then the most advanced sequence wins`() {
        val stage = PatternSequence.align(
            downtrend() + morningStarFirst() + morningStarSecond(),
            PatternHorizon.M15
        ) ?: throw AssertionError("a developing sequence must be reported")

        assertEquals("morning-star", stage.patternId)
        assertEquals(2, stage.completedSlots)
    }

    @Test
    fun `given a formation with no slot template when its slot count is asked for then it is treated as a single candle`() {
        assertEquals("double-bottom stays a completion-only structure", 1, PatternSequence.slotCount("double-bottom"))
        assertEquals(3, PatternSequence.slotCount("morning-star"))
        assertEquals(6, PatternSequence.slotCount("rising-flag"))
    }

    @Test
    fun `given a formation the classifier completed when a stage is built for it then every slot counts as realised`() {
        val stage = PatternSequence.completedStage("double-bottom", 0.74)

        assertEquals(1, stage.totalSlots)
        assertEquals(1, stage.completedSlots)
        assertTrue(stage.complete)
        assertEquals(0.74, stage.fitScore, 0.0)
    }

    @Test
    fun `given too little history when the sequence is aligned then nothing is claimed`() {
        assertNull(PatternSequence.stage(listOf(morningStarFirst()), PatternHorizon.M15, "morning-star"))
        assertNull(PatternSequence.align(listOf(morningStarFirst()), PatternHorizon.M15))
    }
}
