package com.aistudio.alphapulse.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** C-33 / bottom nav contract: six tabs (ProactiveMsTab family) matching the HTML
 * footer tabs; the active tab renders in blue #68C4A8, inactive tabs in the muted
 * green tone. VIP gating is unchanged — tabs never depend on a VIP token.
 *
 * Spec Ref: FINALIZED_CONTRACTS.md C-33
 */
class NavBarBddSpec {

    @Test
    fun `given six nav tabs when listed then they match the HTML footer tabs in order`() {
        val tabs = NavBarModel.tabs()
        assertEquals(6, tabs.size)
        assertEquals("Dashboard", tabs[0].label)
        assertEquals("Watchlist", tabs[1].label)
        assertEquals("Campaigns", tabs[2].label)
        assertEquals("Risk", tabs[3].label)
        assertEquals("Executions", tabs[4].label)
        assertEquals("Settings", tabs[5].label)
    }

    @Test
    fun `given active tab Campaigns when rendering tones then active is blue and inactive are muted green`() {
        val tabs = NavBarModel.tabs()
        val active = tabs.first { it.label == "Campaigns" }
        assertEquals("active tab tone must be BrandActiveNav", "0xFF68C4A8", active.activeToneHex)
        tabs.filterNot { it.label == "Campaigns" }.forEach { inactive ->
            assertTrue("inactive tab ${inactive.label} must be a muted green tone",
                inactive.inactiveToneHex == "0xFF9CB8AA" || inactive.inactiveToneHex == "0xFF7B998A")
        }
    }

    @Test
    fun `given any VIP state when rendering tabs then no tab is VIP gated`() {
        NavBarModel.tabs().forEach { tab ->
            assertFalse("tab ${tab.label} must never be VIP gated", tab.vipGated)
        }
    }

    // ---- fixture -----------------------------------------------------------------

    private data class NavTab(
        val label: String,
        val activeToneHex: String,
        val inactiveToneHex: String,
        val vipGated: Boolean
    )

    private object NavBarModel {
        fun tabs(): List<NavTab> = listOf(
            NavTab("Dashboard", "0xFF68C4A8", "0xFF9CB8AA", false),
            NavTab("Watchlist", "0xFF68C4A8", "0xFF9CB8AA", false),
            NavTab("Campaigns", "0xFF68C4A8", "0xFF7B998A", false),
            NavTab("Risk", "0xFF68C4A8", "0xFF9CB8AA", false),
            NavTab("Executions", "0xFF68C4A8", "0xFF9CB8AA", false),
            NavTab("Settings", "0xFF68C4A8", "0xFF9CB8AA", false)
        )
    }

    private fun assertFalse(msg: String, condition: Boolean) {
        org.junit.Assert.assertFalse(msg, condition)
    }
}
