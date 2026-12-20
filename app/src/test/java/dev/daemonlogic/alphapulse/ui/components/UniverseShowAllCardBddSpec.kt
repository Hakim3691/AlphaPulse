package dev.daemonlogic.alphapulse.ui.components

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import dev.daemonlogic.alphapulse.data.model.FilterBadgeData
import dev.daemonlogic.alphapulse.data.model.ScreenedCoin
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SHOW ALL UI wiring — tapping the chip must make the card read ALL ACTIVE and offer
 * active-only coins through the type-to-filter search, then restore the screened rows
 * when it is switched off.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w411dp-h891dp-xhdpi")
class UniverseShowAllCardBddSpec {

    @get:Rule
    val compose = createComposeRule()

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

    @Test
    fun `given SHOW ALL is tapped on when the dropdown searches b then active-only BCH appears and turning SHOW ALL off removes it`() {
        val screened = listOf(
            coin("BRUSDT", 0.35240, calmar = 1.4, sharpe = 0.9),
            coin("BTWUSDT", 3.59080, calmar = 1.1, sharpe = 0.7)
        )
        val active = screened + listOf(
            coin("BCHUSDT", 420.0),
            coin("BNBUSDT", 610.0),
            coin("ETHUSDT", 3200.0)
        )
        val showAll = mutableStateOf(false)

        compose.setContent {
            ScreenedUniverseCard(
                screenedCoins = screened,
                allActiveCoins = active,
                selectedSymbol = "BRUSDT",
                under10Only = false,
                showAllActive = showAll.value,
                onSelectCoin = {},
                onToggleUnder10 = {},
                onToggleShowAll = { showAll.value = it }
            )
        }

        compose.onNodeWithText("SCREENED UNIVERSE").assertExists()
        compose.onNodeWithTag("universe_show_all").performClick()
        compose.onNodeWithText("ALL ACTIVE").assertExists()
        compose.onAllNodesWithText("ALL ACTIVE").assertCountEquals(1)

        compose.onNodeWithTag("universe_selector_trigger").performClick()
        compose.onNodeWithTag("universe_search_input").performTextInput("b")
        compose.onNodeWithTag("universe_option_BRUSDT").assertExists()
        compose.onNodeWithTag("universe_option_BTWUSDT").assertExists()
        compose.onNodeWithTag("universe_option_BCHUSDT").assertExists()
        compose.onNodeWithTag("universe_option_BNBUSDT").assertExists()

        compose.runOnIdle { showAll.value = false }
        compose.onNodeWithText("SCREENED UNIVERSE").assertExists()
        compose.onNodeWithTag("universe_option_BRUSDT").assertExists()
        compose.onNodeWithTag("universe_option_BTWUSDT").assertExists()
        compose.onNodeWithTag("universe_option_BCHUSDT").assertDoesNotExist()
        compose.onNodeWithTag("universe_option_BNBUSDT").assertDoesNotExist()
    }
}
