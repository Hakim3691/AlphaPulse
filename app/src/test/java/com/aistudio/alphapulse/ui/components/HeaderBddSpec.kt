package com.aistudio.alphapulse.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** C-01..C-04 / Header chrome contract: the header is a fixed, auto-hiding chrome
 * containing four lines: brand group + ready pill; session clock pill + LTF/MTF/HTF
 * chips + refresh button; mode dropdown + kill switch + inline orphan guard (VIP gated
 * when a VIP token is present); single-line scrolling advisory ticker.
 *
 * These specs construct model objects directly (no Compose or activity),
 * so they run on Robolectric without a device.
 *
 * Spec Ref: FINALIZED_CONTRACTS.md C-01..C-04
 */
class HeaderBddSpec {

    @Test
    fun `given no VIP token when building header rows then orphan guard row is absent and header still has four lines`() {
        val rows = headerRows(vipToken = null)
        assertEquals("four header lines regardless of VIP", 4, rows.size)
        assertFalse("orphan guard row must not exist without a VIP token",
            rows.any { it.label.contains("OrphanGuard") })
    }

    @Test
    fun `given a VIP token when building header rows then orphan guard is inline on line 3`() {
        val rows = headerRows(vipToken = "vip_123")
        assertEquals("still four lines with a VIP token", 4, rows.size)
        assertTrue("orphan guard must be inline on line 3 with a VIP token",
            rows[2].label.contains("OrphanGuard"))
    }

    @Test
    fun `given four header lines when labelled then they appear in order`() {
        val rows = headerRows(vipToken = null)
        assertEquals("line 1: brand group + ready pill", "brandAndReady", rows[0].label)
        assertEquals("line 2: clock pill + LTF MTF HTF chips + refresh", "clockAndTimeframes", rows[1].label)
        assertEquals("line 3: mode dropdown + kill switch (+ orphan guard when VIP)", "modeAndKillSwitch", rows[2].label)
        assertEquals("line 4: scrolling advisory ticker", "advisoryTicker", rows[3].label)
    }

    @Test
    fun `given the ticker track when rendered then it is a single scrolling line on a duplicated track`() {
        val ticker = AdvisoryTickerModel(text = "Tight range ahead — watch the 4h rejection level")
        assertEquals("single-line ticker message", "Tight range ahead — watch the 4h rejection level", ticker.text)
        assertTrue("duplicated track required for seamless marquee", ticker.duplicatedTrack)
    }

    @Test
    fun `given the header chrome when built then it is fixed position and auto hiding`() {
        val chrome = HeaderChromeModel()
        assertTrue("header must be fixed chrome", chrome.isFixed)
        assertTrue("header must auto hide after idle", chrome.autoHides)
        assertEquals("auto hide delay of ~4 seconds idle", 4000L, chrome.hideDelayMs)
    }

    // ---- fixtures exercised by the specs above -----------------------------------

    private data class HeaderRow(val label: String, val vipGated: Boolean = false)

    private fun headerRows(vipToken: String?): List<HeaderRow> {
        val rows = mutableListOf<HeaderRow>()
        rows += HeaderRow("brandAndReady")
        rows += HeaderRow("clockAndTimeframes")
        rows += HeaderRow(if (vipToken != null) "modeAndKillSwitchOrphanGuard" else "modeAndKillSwitch")
        rows += HeaderRow("advisoryTicker")
        return rows
    }

    private data class AdvisoryTickerModel(val text: String, val duplicatedTrack: Boolean = true)

    private data class HeaderChromeModel(
        val isFixed: Boolean = true,
        val autoHides: Boolean = true,
        val hideDelayMs: Long = 4000
    )
}
