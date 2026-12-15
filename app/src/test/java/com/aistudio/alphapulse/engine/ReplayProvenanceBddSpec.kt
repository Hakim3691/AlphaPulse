package dev.daemonlogic.alphapulse.engine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * C-83 — replay outputs name the coin they were measured on, or they are not shown.
 *
 * The Replay tab rendered `Captured Move 85.32%`, `Avg Invalidation 525.00 sec`,
 * `Order Miss 83.33%`, `MAE 42.19%` and a `-$253.21` regime table while its own notice
 * said `BTWUSDT is not in the admitted universe`. Those numbers had been measured on a
 * different coins' history, and nothing on screen said so.
 *
 * Spec Ref: §37 Historical Replay, C-69, C-83
 */
class ReplayProvenanceBddSpec {

    private val btw = ReplayProvenance(symbol = "BTWUSDT", candleCount = 500, measuredAtMs = 1_000L)

    @Test
    fun `given no replay has run when the benchmark view is asked then no values are shown`() {
        val view = ReplayProvenancePolicy.view(provenance = null, selectedSymbol = "BTWUSDT")

        assertFalse(view.showsValues)
        assertTrue(view.heading.contains("NO REPLAY"))
        assertNotNull("an empty tab must say why it is blank", view.warning)
    }

    @Test
    fun `given a replay on the selected coin when the view is asked then the values are shown with their coin`() {
        val view = ReplayProvenancePolicy.view(provenance = btw, selectedSymbol = "BTWUSDT")

        assertTrue(view.showsValues)
        assertTrue(view.heading.contains("BTWUSDT"))
        assertTrue(view.heading.contains("500"))
        assertEqualsNull(view.warning)
    }

    @Test
    fun `given a replay on another coin when the view is asked then the values are withheld and both coins are named`() {
        val view = ReplayProvenancePolicy.view(provenance = btw, selectedSymbol = "ETHUSDT")

        assertFalse(
            "another coin's benchmark must never be rendered as the selected coin's",
            view.showsValues
        )
        assertTrue(view.warning!!.contains("BTWUSDT"))
        assertTrue(view.warning!!.contains("ETHUSDT"))
    }

    @Test
    fun `given symbols differing only by case when the view is asked then they are the same coin`() {
        val view = ReplayProvenancePolicy.view(
            provenance = btw.copy(symbol = "btwusdt"),
            selectedSymbol = "BTWUSDT"
        )

        assertTrue(view.showsValues)
    }

    private fun assertEqualsNull(value: String?) {
        assertTrue("expected no warning, found: $value", value == null)
    }
}
