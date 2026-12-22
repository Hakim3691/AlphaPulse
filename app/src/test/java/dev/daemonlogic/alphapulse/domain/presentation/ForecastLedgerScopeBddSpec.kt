package dev.daemonlogic.alphapulse.domain.presentation

import dev.daemonlogic.alphapulse.data.db.PredictionEntity
import dev.daemonlogic.alphapulse.data.model.FilterBadgeData
import dev.daemonlogic.alphapulse.data.model.ScreenedCoin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The forecast horizon table must show only the selected coin's rows.
 *
 * Issue: with no coin selected (or after a filter excluded the selected coin) the price
 * prediction table showed every coin's rows at once - BANK, ARK, ANT, ... across all five
 * horizons. The scope below is the single filter that the screen and the table share; it
 * must return 0 rows and an explicit empty message instead of falling back to other coins.
 *
 * Spec Ref: §21 Prediction Audit Ledger, §2 Screening & Universe Discovery, C-99
 */
class ForecastLedgerScopeBddSpec {

    private fun coin(
        symbol: String,
        price: Double = 1.0,
        calmar: Double = 1.0,
        sharpe: Double = 1.0
    ) = ScreenedCoin(
        symbol = symbol,
        lastPrice = price,
        highPrice = price * 1.05,
        lowPrice = price * 0.95,
        openPrice = price,
        volume = 1_000_000.0,
        realTakerBuyRatio = 0.55,
        displacement = 0.5,
        exactOI = 1_000_000.0,
        volToOiRatio = 2.0,
        priceChangePercent = 1.5,
        calmarRatio = calmar,
        sharpeRatio = sharpe,
        annualizedVol = 0.4,
        maxDrawdown = 0.2,
        daysPassedAll = 9,
        passedTodayAll = true,
        passed10DRule = false,
        filter1 = FilterBadgeData(true, "1M Vol"),
        filter2 = FilterBadgeData(true, "55.0%"),
        filter3 = FilterBadgeData(true, "2.00x"),
        filter4 = FilterBadgeData(true, "50.0% Ext")
    )

    private fun prediction(
        symbol: String,
        horizonId: String,
        horizonLabel: String,
        minutes: Int,
        index: Int
    ) = PredictionEntity(
        id = "$symbol-$horizonId",
        symbol = symbol,
        horizonId = horizonId,
        horizonLabel = horizonLabel,
        modelType = "Tri-Factor",
        minutes = minutes,
        issuedTimestamp = 1_000L + index,
        targetTimestamp = 61_000L + minutes * 60_000L,
        basePrice = 1.0,
        predictedPrice = 1.01,
        upperBound = 1.02,
        lowerBound = 0.99,
        muK = 0.01,
        muP = 0.01,
        muAlpha = 0.01,
        settled = false,
        versionTag = "test"
    )

    private val horizons = listOf(
        Triple("1m", "1 Minute", 1),
        Triple("5m", "5 Minutes", 5),
        Triple("15m", "15 Minutes", 15),
        Triple("30m", "30 Minutes", 30),
        Triple("1h", "1 Hour", 60)
    )

    private val multiCoinPredictions = listOf("BANKUSDT", "ARKUSDT", "ANTUSDT").flatMap { symbol ->
        horizons.mapIndexed { index, (id, label, minutes) ->
            prediction(symbol, id, label, minutes, index)
        }
    }

    @Test
    fun `given one selected coin and predictions for three coins then only that coin's horizon rows are returned`() {
        val result = ForecastLedgerScope.resolve(
            predictions = multiCoinPredictions,
            selectedSymbol = "BANKUSDT",
            screenedCoins = listOf(
                coin("BANKUSDT", price = 0.0134),
                coin("ARKUSDT", price = 0.119),
                coin("ANTUSDT", price = 140.0)
            )
        )

        assertEquals(ForecastScopeState.SCOPED, result.state)
        assertEquals(5, result.rows.size)
        assertTrue(
            "Only BANKUSDT rows may render",
            result.rows.all { it.symbol == "BANKUSDT" }
        )
        assertEquals(
            listOf("1 Minute", "5 Minutes", "15 Minutes", "30 Minutes", "1 Hour"),
            result.rows.map { it.horizonLabel }
        )
    }

    @Test
    fun `given no coin selected then the table resolves to zero rows and the no coin empty state`() {
        val result = ForecastLedgerScope.resolve(
            predictions = multiCoinPredictions,
            selectedSymbol = "",
            screenedCoins = listOf(coin("BANKUSDT"), coin("ARKUSDT"), coin("ANTUSDT"))
        )

        assertEquals(ForecastScopeState.NO_COIN_SELECTED, result.state)
        assertTrue("No coin means no rows", result.rows.isEmpty())
        assertEquals("No coin selected", result.emptyMessage)
    }

    @Test
    fun `given a selected symbol with no coin row after a refresh then the table is empty`() {
        val result = ForecastLedgerScope.resolve(
            predictions = multiCoinPredictions,
            selectedSymbol = "BANKUSDT",
            screenedCoins = listOf(coin("ARKUSDT"))
        )

        assertEquals(ForecastScopeState.NO_COIN_SELECTED, result.state)
        assertTrue(result.rows.isEmpty())
        assertEquals("No coin selected", result.emptyMessage)
    }

    @Test
    fun `given the ten dollar filter excludes the selected coin then the table resolves to zero rows`() {
        val result = ForecastLedgerScope.resolve(
            predictions = multiCoinPredictions,
            selectedSymbol = "ANTUSDT",
            screenedCoins = listOf(coin("ANTUSDT", price = 140.0)),
            under10Only = true
        )

        assertEquals(ForecastScopeState.FILTERED_OUT, result.state)
        assertTrue("A filtered-out coin must not show rows", result.rows.isEmpty())
        assertEquals("No forecast rows match the active filter", result.emptyMessage)
    }

    @Test
    fun `given the quant gate excludes the selected coin then the table resolves to zero rows`() {
        val result = ForecastLedgerScope.resolve(
            predictions = multiCoinPredictions,
            selectedSymbol = "BANKUSDT",
            screenedCoins = listOf(coin("BANKUSDT", calmar = -0.5, sharpe = -0.2))
        )

        assertEquals(ForecastScopeState.FILTERED_OUT, result.state)
        assertTrue(result.rows.isEmpty())
    }

    @Test
    fun `given zero verified coins in strict mode then the table resolves to zero rows`() {
        val result = ForecastLedgerScope.resolve(
            predictions = multiCoinPredictions,
            selectedSymbol = "BANKUSDT",
            screenedCoins = emptyList(),
            activeCoins = listOf(coin("BANKUSDT"))
        )

        assertEquals(ForecastScopeState.NO_VERIFIED_COINS, result.state)
        assertTrue(result.rows.isEmpty())
        assertEquals("No forecast rows match the active filter", result.emptyMessage)
    }

    @Test
    fun `given SHOW ALL includes an active-only selected coin then its rows render`() {
        val result = ForecastLedgerScope.resolve(
            predictions = multiCoinPredictions,
            selectedSymbol = "BANKUSDT",
            screenedCoins = emptyList(),
            activeCoins = listOf(coin("BANKUSDT")),
            showAllActive = true
        )

        assertEquals(ForecastScopeState.SCOPED, result.state)
        assertEquals(5, result.rows.size)
        assertTrue(result.rows.all { it.symbol == "BANKUSDT" })
    }

    @Test
    fun `given the horizon filter is 15m then only the 15m row of the selected coin renders`() {
        val result = ForecastLedgerScope.resolve(
            predictions = multiCoinPredictions,
            selectedSymbol = "ARKUSDT",
            screenedCoins = listOf(coin("ARKUSDT"), coin("BANKUSDT")),
            horizonFilter = "15m"
        )

        assertEquals(1, result.rows.size)
        assertEquals("ARKUSDT", result.rows.single().symbol)
        assertEquals("15m", result.rows.single().horizonId)
    }

    @Test
    fun `given a refresh replaces the universe then no previous coin rows bleed into the new snapshot`() {
        val before = ForecastLedgerScope.resolve(
            predictions = multiCoinPredictions,
            selectedSymbol = "BANKUSDT",
            screenedCoins = listOf(coin("BANKUSDT"), coin("ARKUSDT"))
        )
        // Refresh removes BANKUSDT from the screened list while the old snapshot still
        // carries BANK and ARK rows. Neither old rows nor the selected symbol may leak.
        val afterRefresh = ForecastLedgerScope.resolve(
            predictions = multiCoinPredictions,
            selectedSymbol = "BANKUSDT",
            screenedCoins = listOf(coin("ARKUSDT"))
        )
        // Selecting the new coin with the refreshed predictions returns only that coin.
        val afterSwitch = ForecastLedgerScope.resolve(
            predictions = multiCoinPredictions,
            selectedSymbol = "ARKUSDT",
            screenedCoins = listOf(coin("ARKUSDT"))
        )

        assertEquals(5, before.rows.size)
        assertTrue(afterRefresh.rows.isEmpty())
        assertEquals(ForecastScopeState.NO_COIN_SELECTED, afterRefresh.state)
        assertEquals(5, afterSwitch.rows.size)
        assertTrue(
            "No BANKUSDT row may survive the switch to ARKUSDT",
            afterSwitch.rows.all { it.symbol == "ARKUSDT" }
        )
    }
}
