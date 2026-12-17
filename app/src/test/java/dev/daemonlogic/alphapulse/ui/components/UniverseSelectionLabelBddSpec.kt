package dev.daemonlogic.alphapulse.ui.components

import dev.daemonlogic.alphapulse.data.model.FilterBadgeData
import dev.daemonlogic.alphapulse.data.model.ScreenedCoin
import dev.daemonlogic.alphapulse.core.Formatters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * C-99 — the universe selector never invents a price and never hides the coin in use.
 *
 * The screenshot that produced this scenario showed `BTW ($0.00000)` beside a live spot of
 * `$3.01480`: the selected row had no usable price, and the card printed the `0.0` it fell
 * back to as if it were a quote. It also narrowed the list under the `≤ $10 Only` cap
 * without keeping the selected coin, so a filter could make the inspected coin vanish.
 */
class UniverseSelectionLabelBddSpec {

    @Test
    fun `given a selected row with no price and a live spot when the label is built then it quotes the spot`() {
        val label = UniverseSelectionLabel.of(
            selectedSymbol = "BTWUSDT",
            coins = listOf(coin("BTWUSDT", price = 0.0)),
            liveSpotPrice = 3.0148
        )

        assertEquals("BTW (${Formatters.formatPrice5Dec(3.0148)})", label)
    }

    @Test
    fun `given neither the row nor the spot has a price when the label is built then it prints the symbol alone`() {
        val label = UniverseSelectionLabel.of(
            selectedSymbol = "BTWUSDT",
            coins = listOf(coin("BTWUSDT", price = 0.0)),
            liveSpotPrice = 0.0
        )

        assertEquals("BTW", label)
        assertTrue("the label must never print a fabricated zero", !label.contains("0.00000"))
    }

    @Test
    fun `given the price cap is on when the chooser is built then the selected coin is still offered`() {
        val rows = listOf(coin("BTWUSDT", price = 3.0), coin("BIGUSDT", price = 42.0))

        val offered = UniverseSelectionLabel.dropdown(rows, selectedSymbol = "BIGUSDT", under10Only = true)

        assertEquals(listOf("BIGUSDT", "BTWUSDT"), offered.map { it.symbol })
    }

    @Test
    fun `given the quant screen is off when rows are built then only Calmar and Sharpe positive rows are visible`() {
        val rows = listOf(
            coin("BTCUSDT", price = 60000.0, calmar = 1.2, sharpe = 0.8),
            coin("DUSTUSDT", price = 2.0, calmar = 0.0, sharpe = 0.0)
        )

        val screened = UniverseSelectionLabel.visible(rows, "BTCUSDT", under10Only = false, showAllActive = false)
        val all = UniverseSelectionLabel.visible(rows, "BTCUSDT", under10Only = false, showAllActive = true)

        assertEquals(listOf("BTCUSDT"), screened.map { it.symbol })
        assertEquals(listOf("BTCUSDT", "DUSTUSDT"), all.map { it.symbol })
    }

    @Test
    fun `given SHOW ALL is toggled when the card labels are built then title footer badge and export count follow the filter`() {
        assertEquals("SCREENED UNIVERSE", UniverseSelectionLabel.title(false))
        assertEquals("ALL ACTIVE", UniverseSelectionLabel.title(true))
        assertEquals("Calmar > 0 & Sharpe > 0", UniverseSelectionLabel.footer(false))
        assertEquals("Active Pairs Only (Quant Bypassed)", UniverseSelectionLabel.footer(true))
        assertEquals("3 Verified", UniverseSelectionLabel.badge(3))
    }

    @Test
    fun `given the selected coin fails the quant screen when the list is built then the selected coin is still offered`() {
        val rows = listOf(
            coin("BTCUSDT", price = 60000.0, calmar = 1.2, sharpe = 0.8),
            coin("DUSTUSDT", price = 2.0, calmar = 0.0, sharpe = 0.0)
        )

        val visible = UniverseSelectionLabel.visible(rows, "DUSTUSDT", under10Only = true, showAllActive = false)

        assertTrue(visible.any { it.symbol == "DUSTUSDT" })
        assertTrue("BTC is above the cap so it is hidden", visible.none { it.symbol == "BTCUSDT" })
    }

    @Test
    fun `given SHOW ALL and the ten dollar cap are both on when rows are built then both filters compose`() {
        val rows = listOf(
            coin("BTCUSDT", price = 60000.0, calmar = 1.2, sharpe = 0.8),
            coin("DUSTUSDT", price = 2.0, calmar = 0.0, sharpe = 0.0),
            coin("WIDEUSDT", price = 42.0, calmar = 0.1, sharpe = 0.1)
        )

        val visible = UniverseSelectionLabel.visible(rows, "DUSTUSDT", under10Only = true, showAllActive = true)

        assertEquals(listOf("DUSTUSDT"), visible.map { it.symbol })
    }

    private fun coin(
        symbol: String,
        price: Double,
        calmar: Double = 0.0,
        sharpe: Double = 0.0
    ) = ScreenedCoin(
        symbol = symbol,
        lastPrice = price,
        highPrice = 0.0,
        lowPrice = 0.0,
        openPrice = 0.0,
        volume = 0.0,
        realTakerBuyRatio = 0.0,
        displacement = 0.0,
        exactOI = 0.0,
        volToOiRatio = 0.0,
        priceChangePercent = 0.0,
        calmarRatio = calmar,
        sharpeRatio = sharpe,
        annualizedVol = 0.0,
        maxDrawdown = 0.0,
        daysPassedAll = 0,
        passedTodayAll = true,
        passed10DRule = false,
        filter1 = FilterBadgeData(true, ""),
        filter2 = FilterBadgeData(true, ""),
        filter3 = FilterBadgeData(true, ""),
        filter4 = FilterBadgeData(true, "")
    )
}
