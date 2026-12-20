package dev.daemonlogic.alphapulse.ui.viewmodel

import dev.daemonlogic.alphapulse.data.model.FilterBadgeData
import dev.daemonlogic.alphapulse.data.model.ScreenedCoin
import dev.daemonlogic.alphapulse.ui.components.UniverseSelectionLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SHOW ALL — the reducer and selector must return the full active universe, not just
 * flip the header chrome over the already-screened list.
 *
 * Reproduces the reported screen: BR and BTW had positive Calmar/Sharpe and were the
 * only "b" matches in the screened set. Active coins the quant screen rejected (BCH,
 * BNB, BAND, BONK, ...) must appear when SHOW ALL is on, and disappear when it is off.
 *
 * Spec Ref: §2 Screening & Universe Discovery, §39 workspace panels, C-99
 */
class UniverseShowAllBddSpec {

    private fun coin(
        symbol: String,
        price: Double,
        calmar: Double = 0.0,
        sharpe: Double = 0.0
    ) = ScreenedCoin(
        symbol = symbol,
        lastPrice = price,
        highPrice = price * 1.05,
        lowPrice = price * 0.95,
        openPrice = price,
        volume = 5_000_000.0,
        realTakerBuyRatio = 55.0,
        displacement = 0.0,
        exactOI = 0.0,
        volToOiRatio = 0.0,
        priceChangePercent = 1.0,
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

    private val screened = listOf(
        coin("BRUSDT", 0.35240, calmar = 1.4, sharpe = 0.9),
        coin("BTWUSDT", 3.59080, calmar = 1.1, sharpe = 0.7),
        coin("ETHUSDT", 3200.0, calmar = 0.8, sharpe = 0.6)
    )

    private val active = listOf(
        coin("BRUSDT", 0.35240),
        coin("BTWUSDT", 3.59080),
        coin("BCHUSDT", 420.0),
        coin("BNBUSDT", 610.0),
        coin("BANDUSDT", 1.25),
        coin("BONKUSDT", 0.00002),
        coin("ETHUSDT", 3200.0),
        coin("SOLUSDT", 145.0),
        coin("XRPUSDT", 2.1),
        coin("DOGEUSDT", 0.31)
    )

    private fun state() = AlphaPulseUiState(
        isReady = true,
        screenedCoins = screened,
        allActiveCoins = active,
        selectedSymbol = "BRUSDT"
    )

    @Test
    fun `given SHOW ALL is off when query b is typed then only quant-screened matching coins are offered`() {
        val state = state().withUniverseSwitches(showAllActive = false)

        val rows = state.visibleUniverse("b")

        assertFalse(state.showAllActive)
        assertEquals("SCREENED UNIVERSE", UniverseSelectionLabel.title(state.showAllActive))
        assertEquals(listOf("BRUSDT", "BTWUSDT"), rows.map { it.symbol })
        assertTrue("BCH is active but excluded by the quant screen", rows.none { it.symbol == "BCHUSDT" })
    }

    @Test
    fun `given SHOW ALL is toggled on then ALL ACTIVE state emits active coins excluded by quant screening`() {
        val before = state().withUniverseSwitches(showAllActive = false)
        val after = before.withUniverseSwitches(showAllActive = true)

        assertTrue(after.showAllActive)
        assertEquals("ALL ACTIVE", UniverseSelectionLabel.title(after.showAllActive))
        assertEquals("Active Pairs Only (Quant Bypassed)", UniverseSelectionLabel.footer(after.showAllActive))

        val screenedSymbols = before.visibleUniverse().map { it.symbol }.toSet()
        val rows = after.visibleUniverse()
        val added = rows.filter { it.symbol !in screenedSymbols }.map { it.symbol }

        assertEquals(10, rows.size)
        assertEquals(screenedSymbols.size + 7, rows.size)
        assertEquals(
            listOf("BCHUSDT", "BNBUSDT", "BANDUSDT", "BONKUSDT", "SOLUSDT", "XRPUSDT", "DOGEUSDT"),
            added
        )
        assertTrue(
            "the full active list must be larger than the screened list, not identical",
            rows.size > screenedSymbols.size
        )
    }

    @Test
    fun `given SHOW ALL is on when query b is typed then all matching active coins are returned and the count is at least the screened count`() {
        val screenedMatches = state().withUniverseSwitches(showAllActive = false).visibleUniverse("b")
        val activeMatches = state().withUniverseSwitches(showAllActive = true).visibleUniverse("b")

        assertEquals(2, screenedMatches.size)
        assertEquals(
            listOf("BRUSDT", "BTWUSDT", "BCHUSDT", "BNBUSDT", "BANDUSDT", "BONKUSDT"),
            activeMatches.map { it.symbol }
        )
        assertTrue(
            "ALL ACTIVE must not lose any matching screened coin and must add active-only ones",
            activeMatches.size >= screenedMatches.size
        )
        assertTrue(activeMatches.size > screenedMatches.size)
        assertTrue(activeMatches.any { it.symbol == "BCHUSDT" })
    }

    @Test
    fun `given SHOW ALL toggles on and back off then the screened list is restored`() {
        val on = state().withUniverseSwitches(showAllActive = true)
        val off = on.withUniverseSwitches(showAllActive = false)

        assertTrue(on.showAllActive)
        assertFalse(off.showAllActive)
        assertEquals("SCREENED UNIVERSE", UniverseSelectionLabel.title(off.showAllActive))
        assertEquals(listOf("BRUSDT", "BTWUSDT"), off.visibleUniverse("b").map { it.symbol })
        assertTrue(off.visibleUniverse().none { it.symbol == "BCHUSDT" })
    }

    @Test
    fun `given SHOW ALL and the ten dollar cap when each switch changes then rows stay deterministic and a new active snapshot replaces old rows`() {
        val showAll = state().withUniverseSwitches(showAllActive = true)
        val capped = showAll.withUniverseSwitches(under10Only = true)

        assertEquals(
            listOf("BRUSDT", "BTWUSDT", "BANDUSDT", "BONKUSDT", "XRPUSDT", "DOGEUSDT"),
            capped.visibleUniverse().map { it.symbol }
        )

        val released = capped.withUniverseSwitches(under10Only = false)
        assertEquals(10, released.visibleUniverse().size)
        assertTrue(released.visibleUniverse().any { it.symbol == "BCHUSDT" })

        val selectedExpensive = capped.copy(selectedSymbol = "BCHUSDT")
        assertTrue(
            "the <= $10 cap must keep the inspected coin reachable (C-99)",
            selectedExpensive.visibleUniverse().any { it.symbol == "BCHUSDT" }
        )

        val refreshed = state().copy(
            showAllActive = true,
            allActiveCoins = listOf(
                coin("NEWUSDT", 2.0),
                coin("BRUSDT", 0.35240),
                coin("BNBUSDT", 610.0)
            )
        )
        assertEquals(
            listOf("NEWUSDT", "BRUSDT", "BNBUSDT"),
            refreshed.visibleUniverse().map { it.symbol }
        )
        assertTrue("old active-only rows must not leak after a refresh", refreshed.visibleUniverse().none { it.symbol == "BCHUSDT" })
        assertEquals(
            "no duplicates after a refresh",
            refreshed.visibleUniverse().size,
            refreshed.visibleUniverse().map { it.symbol }.toSet().size
        )
    }

    @Test
    fun `given SHOW ALL toggle when the reducer state is dumped then counts and symbols change for query b`() {
        val before = state()
        val after = before.withUniverseSwitches(showAllActive = true)
        val beforeMatches = before.visibleUniverse("b")
        val afterMatches = after.visibleUniverse("b")

        println(
            "UNIVERSE_STATE before showAll=${before.showAllActive} title=${UniverseSelectionLabel.title(before.showAllActive)} " +
                "full=${before.allActiveCoins.size} query=b count=${beforeMatches.size} " +
                "symbols=${beforeMatches.map { it.symbol }}"
        )
        println(
            "UNIVERSE_STATE after  showAll=${after.showAllActive} title=${UniverseSelectionLabel.title(after.showAllActive)} " +
                "full=${after.allActiveCoins.size} query=b count=${afterMatches.size} " +
                "symbols=${afterMatches.map { it.symbol }}"
        )

        assertEquals(10, before.allActiveCoins.size)
        assertEquals(10, after.allActiveCoins.size)
        assertEquals(2, beforeMatches.size)
        assertEquals(6, afterMatches.size)
        assertEquals(listOf("BCHUSDT", "BNBUSDT", "BANDUSDT", "BONKUSDT"), afterMatches.drop(2).map { it.symbol })
    }
}
