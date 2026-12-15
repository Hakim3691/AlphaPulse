package dev.daemonlogic.alphapulse.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * C-69 — replay numbers are formatted, and a missing measurement says so.
 *
 * The Replay tab printed raw doubles (`MAE 55.52421719758534%`, `$-3182.79`,
 * `55.784057915807296%`) and showed nothing at all when a replay could not run, which is
 * why an empty or refused replay looked like a dead tab.
 *
 * Spec Ref: §37, §72, C-69
 */
class ReplayPresentationBddSpec {

    @Test
    fun `given a measured percentage when shown then it is rounded to two decimals`() {
        assertEquals("55.78%", ReplayPresentation.percent(55.784057915807296))
        assertEquals("100.00%", ReplayPresentation.percent(100.0))
    }

    @Test
    fun `given a non-finite measurement when shown then it reads as unavailable, never NaN`() {
        assertEquals("—", ReplayPresentation.percent(Double.NaN))
        assertEquals("—", ReplayPresentation.percent(Double.POSITIVE_INFINITY))
        assertEquals("—", ReplayPresentation.seconds(Double.NaN))
        assertEquals("—", ReplayPresentation.usd(Double.NaN))
    }

    @Test
    fun `given seconds and dollars when shown then they carry their unit and rounded value`() {
        assertEquals("375.00 sec", ReplayPresentation.seconds(375.0))
        assertEquals("-$3,182.79", ReplayPresentation.usd(-3182.79))
        assertEquals("$1,240.00", ReplayPresentation.usd(1240.0))
    }

    @Test
    fun `given a replay that could not run when asked for its notice then it explains why`() {
        val refused = ReplayPresentation.notice(
            symbol = "SUIUSDT",
            insufficientHistory = true,
            candleCount = 12,
            minimumCandles = 30,
            symbolAdmitted = true
        )
        assertEquals(
            "SUIUSDT has only 12 persisted 1h candles; a replay needs at least 30.",
            refused
        )

        val unadmitted = ReplayPresentation.notice(
            symbol = "SOLUSDT",
            insufficientHistory = false,
            candleCount = 400,
            minimumCandles = 30,
            symbolAdmitted = false
        )
        assertEquals(
            "SOLUSDT is not in the admitted universe; the replay is held until the screen admits it.",
            unadmitted
        )

        assertEquals(
            null,
            ReplayPresentation.notice(
                symbol = "SUIUSDT",
                insufficientHistory = false,
                candleCount = 400,
                minimumCandles = 30,
                symbolAdmitted = true
            )
        )
    }

    @Test
    fun `given the replay screen when read then it renders the notice and formatted values`() {
        val source = RepoFiles.of(
            "app/src/main/java/dev.daemonlogic.alphapulse/ui/screens/SimulationScreen.kt"
        ).readText()

        assertTrue("The screen must accept the replay notice", source.contains("replayNotice"))
        assertTrue(
            "The replay rows must format their values instead of printing raw doubles",
            source.contains("ReplayPresentation.")
        )
        assertTrue(
            "A refused or empty replay must be visible to the operator",
            source.contains("replay_notice")
        )
    }
}
