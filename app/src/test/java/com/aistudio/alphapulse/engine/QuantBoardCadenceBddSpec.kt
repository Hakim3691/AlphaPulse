package dev.daemonlogic.alphapulse.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * C-81 — the quant board states the bar it stands on and when the next one closes.
 *
 * The board evaluates a 500-bar 1h series on purpose — MACD, Triple Screen and the
 * 60-bar breakout need hourly structure — but printed nothing about that cadence, so an
 * operator watching the 10-second cycle read unchanged signals as a stalled engine.
 *
 * Spec Ref: §74 Strategy Library, C-24, C-81
 */
class QuantBoardCadenceBddSpec {

    private val hour = 60L * 60L * 1000L

    @Test
    fun `given a fresh hourly bar when formatted then it names the bar and the next close`() {
        val barOpen = 1_700_000_000_000L
        val freshness = QuantBoardFreshness.of(lastBarOpenMs = barOpen, nowMs = barOpen + 60_000L)

        assertTrue(freshness.asOfLabel.startsWith("AS OF "))
        assertTrue(freshness.asOfLabel.contains("1h bar"))
        assertTrue(freshness.nextRefreshLabel.startsWith("NEXT CLOSE "))
        assertFalse(freshness.isStale)
    }

    @Test
    fun `given a series two bars behind when formatted then it reports the delay instead of a fresh board`() {
        val barOpen = 1_700_000_000_000L
        val freshness = QuantBoardFreshness.of(lastBarOpenMs = barOpen, nowMs = barOpen + 3 * hour)

        assertEquals("NEXT BAR OVERDUE", freshness.nextRefreshLabel)
        assertTrue(freshness.isStale)
    }

    @Test
    fun `given a non-positive interval when formatted then the published one-hour cadence is used`() {
        val barOpen = 1_700_000_000_000L
        val freshness = QuantBoardFreshness.of(lastBarOpenMs = barOpen, nowMs = barOpen, intervalMs = 0L)

        assertTrue(freshness.nextRefreshLabel.contains("NEXT CLOSE"))
        assertFalse(freshness.isStale)
    }
}
