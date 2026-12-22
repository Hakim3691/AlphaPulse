package dev.daemonlogic.alphapulse.ui.components

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import dev.daemonlogic.alphapulse.data.db.PredictionEntity
import dev.daemonlogic.alphapulse.data.model.FilterBadgeData
import dev.daemonlogic.alphapulse.data.model.ScreenedCoin
import dev.daemonlogic.alphapulse.domain.presentation.ForecastLedgerScope
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * UI guard for the forecast horizon table's asset scope.
 *
 * The table renders only rows the [ForecastLedgerScope] allows. With a selected coin it
 * shows that coin across its horizons; with no selection or a filter-excluded coin it
 * shows the explicit empty state and zero coin rows.
 *
 * Spec Ref: §21 Prediction Audit Ledger, §2 Screening & Universe Discovery
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w411dp-h891dp-xhdpi")
class PriceLedgerAssetScopeBddSpec {

    @get:Rule
    val compose = createComposeRule()

    private fun coin(symbol: String, price: Double = 1.0) = ScreenedCoin(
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
        calmarRatio = 1.0,
        sharpeRatio = 1.0,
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

    private fun prediction(symbol: String, horizonId: String, label: String) = PredictionEntity(
        id = "$symbol-$horizonId",
        symbol = symbol,
        horizonId = horizonId,
        horizonLabel = label,
        modelType = "Tri-Factor",
        minutes = 15,
        issuedTimestamp = 1_000L,
        targetTimestamp = 901_000L,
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

    private val predictions = listOf(
        prediction("BANKUSDT", "1m", "1 Minute"),
        prediction("BANKUSDT", "15m", "15 Minutes"),
        prediction("ARKUSDT", "1m", "1 Minute"),
        prediction("ANTUSDT", "1m", "1 Minute")
    )

    @Test
    fun `given a selected coin when the ledger renders then only that coin's rows are shown`() {
        val coins = listOf(coin("BANKUSDT"), coin("ARKUSDT"), coin("ANTUSDT", 140.0))
        val scope = ForecastLedgerScope.resolve(
            predictions = predictions,
            selectedSymbol = "BANKUSDT",
            screenedCoins = coins
        )
        compose.setContent {
            PredictionLedgerSection(
                predictions = predictions,
                horizonFilter = "ALL",
                onFilterChange = {},
                onClearClick = {},
                onExportClick = {},
                scope = scope
            )
        }

        compose.onAllNodesWithText("BANK").assertCountEquals(2)
        compose.onNodeWithText("1 Minute").assertExists()
        compose.onNodeWithText("15 Minutes").assertExists()
        compose.onAllNodesWithText("ARK").assertCountEquals(0)
        compose.onAllNodesWithText("ANT").assertCountEquals(0)
    }

    @Test
    fun `given no coin selected when the ledger renders then it shows the empty state and no coin rows`() {
        val scope = ForecastLedgerScope.resolve(
            predictions = predictions,
            selectedSymbol = "",
            screenedCoins = listOf(coin("BANKUSDT"), coin("ARKUSDT"))
        )
        compose.setContent {
            PredictionLedgerSection(
                predictions = predictions,
                horizonFilter = "ALL",
                onFilterChange = {},
                onClearClick = {},
                onExportClick = {},
                scope = scope
            )
        }

        compose.onNodeWithText("No coin selected").assertExists()
        compose.onAllNodesWithText("BANK").assertCountEquals(0)
        compose.onAllNodesWithText("ARK").assertCountEquals(0)
        compose.onAllNodesWithText("ANT").assertCountEquals(0)
    }

    @Test
    fun `given the selected coin is excluded by a filter then the ledger shows the filter empty state`() {
        val scope = ForecastLedgerScope.resolve(
            predictions = predictions,
            selectedSymbol = "ANTUSDT",
            screenedCoins = listOf(coin("ANTUSDT", 140.0)),
            under10Only = true
        )
        compose.setContent {
            PredictionLedgerSection(
                predictions = predictions,
                horizonFilter = "ALL",
                onFilterChange = {},
                onClearClick = {},
                onExportClick = {},
                scope = scope
            )
        }

        compose.onNodeWithText("No forecast rows match the active filter").assertExists()
        compose.onAllNodesWithText("ANT").assertCountEquals(0)
        compose.onAllNodesWithText("BANK").assertCountEquals(0)
    }
}
