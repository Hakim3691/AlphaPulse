package dev.daemonlogic.alphapulse.ui.components

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.daemonlogic.alphapulse.domain.strategy.ScreenerSignal
import dev.daemonlogic.alphapulse.domain.strategy.SignalDirection
import dev.daemonlogic.alphapulse.domain.strategy.StrategySignal
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The §74 board must show what the library actually computed.
 *
 * Why this spec exists
 * --------------------
 * The screeners and models are audited numbers, so the board is not allowed to embellish
 * them: an abstaining model must read FLAT with no level, a missing level must not render as
 * `0.0000`, and the active counter must match the rows it counts. Each of those is a way a
 * trading board misleads an operator while every unit test still passes.
 *
 * Spec Ref: §74 Auxiliary Confluence Screeners & Quantitative Strategy Models
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w411dp-h891dp-xhdpi")
class QuantStrategyBoardBddSpec {

    @get:Rule
    val compose = createComposeRule()

    private val turtle = StrategySignal(
        id = "turtle-breakout",
        name = "Turtle Breakout",
        direction = SignalDirection.BULLISH,
        entry = 119.2,
        exit = 109.8,
        invalidation = 109.8,
        detail = "20-bar high 119.2000 taken"
    )

    private val connors = StrategySignal(
        id = "connors-rsi",
        name = "Connors RSI",
        direction = SignalDirection.NEUTRAL,
        entry = null,
        exit = null,
        invalidation = null,
        detail = "CRSI 44.0000"
    )

    private val superTrend = StrategySignal(
        id = "supertrend",
        name = "SuperTrend",
        direction = SignalDirection.BULLISH,
        entry = 120.0,
        exit = 110.0,
        invalidation = 110.0,
        detail = "SuperTrend long"
    )

    private val donchian = StrategySignal(
        id = "donchian-channel-breakout",
        name = "Donchian Channel Breakout",
        direction = SignalDirection.BULLISH,
        entry = 121.0,
        exit = 111.0,
        invalidation = 111.0,
        detail = "Donchian breakout"
    )

    private val vwap = StrategySignal(
        id = "vwap-reversion",
        name = "VWAP Reversion",
        direction = SignalDirection.BULLISH,
        entry = 118.0,
        exit = 122.0,
        invalidation = 116.0,
        detail = "VWAP reversion long"
    )

    private val shortModel = StrategySignal(
        id = "short-model",
        name = "Short Model",
        direction = SignalDirection.BEARISH,
        entry = 100.0,
        exit = 95.0,
        invalidation = 105.0,
        detail = "short setup"
    )

    private val rsiScreener = ScreenerSignal(
        id = "rsi-14",
        name = "RSI Oversold/Overbought",
        direction = SignalDirection.BULLISH,
        detail = "RSI 22.0000 < 30 (oversold)"
    )

    @Test
    fun `given no evaluation yet when the board renders then it explains the wait`() {
        compose.setContent { QuantStrategyBoardSection(emptyList(), emptyList()) }

        compose.onNodeWithText("Waiting for the first evaluation cycle", substring = true).assertExists()
    }

    @Test
    fun `given a long model and an abstaining model when the board renders then it shows the levels and counts only the active one`() {
        compose.setContent {
            QuantStrategyBoardSection(
                screenerSignals = listOf(rsiScreener),
                strategySignals = listOf(turtle, connors),
                // This scenario audits the FLAT row, so it opens the full catalogue.
                initiallyShowAll = true
            )
        }

        compose.onNodeWithText("1 / 2 ACTIVE").assertExists()
        compose.onNodeWithText("Turtle Breakout").assertExists()
        compose.onNodeWithText("ENTRY 119.2000", substring = true).assertExists()
        compose.onNodeWithText("RSI Oversold/Overbought: LONG").assertExists()
        compose.onNodeWithText("FLAT").assertExists()
    }

    @Test
    fun `given a flat model when SHOW ALL is off then the row is hidden and switching it on reveals it`() {
        compose.setContent {
            QuantStrategyBoardSection(
                screenerSignals = emptyList(),
                strategySignals = listOf(turtle, connors)
            )
        }

        // Directive §3: FLAT setups are noise by default.
        compose.onNodeWithText("Connors RSI").assertDoesNotExist()
        compose.onNodeWithText("Turtle Breakout").assertExists()

        compose.onNodeWithText("SHOW ALL").performClick()

        compose.onNodeWithText("Connors RSI").assertExists()
    }

    @Test
    fun `given a model without levels when the board renders then it says staging suspended instead of empty dashes`() {
        compose.setContent {
            QuantStrategyBoardSection(emptyList(), listOf(connors), initiallyShowAll = true)
        }

        // Phase 1 §3: an unavailable setup publishes a status, not "ENTRY — EXIT —".
        compose.onNodeWithText("STATUS: Staging Suspended (Awaiting Trigger)", substring = true).assertExists()
        compose.onNodeWithText("ENTRY 0.0000", substring = true).assertDoesNotExist()
    }

    @Test
    fun `given four active strategies when SHOW ALL is off then all four render including VWAP Reversion`() {
        val signals = listOf(turtle, superTrend, donchian, vwap, connors)
        compose.setContent { QuantStrategyBoardSection(emptyList(), signals) }

        compose.onNodeWithText("Turtle Breakout").assertExists()
        compose.onNodeWithText("SuperTrend").assertExists()
        compose.onNodeWithText("Donchian Channel Breakout").assertExists()
        compose.onNodeWithText("VWAP Reversion").assertExists()
        compose.onNodeWithText("4 / 5 ACTIVE").assertExists()
        compose.onNodeWithText("Connors RSI").assertDoesNotExist()
    }

    @Test
    fun `given four active strategies when rendered then correlation tallies match the active set`() {
        val signals = listOf(turtle, superTrend, donchian, vwap)
        compose.setContent { QuantStrategyBoardSection(emptyList(), signals) }

        compose.onNodeWithText("BREAKOUT 2", substring = true).assertExists()
        compose.onNodeWithText("TREND 1", substring = true).assertExists()
        compose.onNodeWithText("MEAN REVERSION 1", substring = true).assertExists()
        compose.onNodeWithText("4 / 4 ACTIVE").assertExists()
    }

    @Test
    fun `given no active strategies when SHOW ALL is off then the board reports all flat`() {
        compose.setContent { QuantStrategyBoardSection(emptyList(), listOf(connors)) }

        compose.onNodeWithText("All setups FLAT", substring = true).assertExists()
        compose.onNodeWithText("Connors RSI").assertDoesNotExist()
        compose.onNodeWithText("0 / 1 ACTIVE").assertExists()
    }

    @Test
    fun `given all active strategies when SHOW ALL is off then every strategy renders`() {
        compose.setContent { QuantStrategyBoardSection(emptyList(), listOf(turtle, superTrend)) }

        compose.onNodeWithText("Turtle Breakout").assertExists()
        compose.onNodeWithText("SuperTrend").assertExists()
        compose.onNodeWithText("2 / 2 ACTIVE").assertExists()
    }

    @Test
    fun `given mixed long short and flat strategies when filtered then only non-flat render`() {
        val signals = listOf(turtle, shortModel, connors)
        compose.setContent { QuantStrategyBoardSection(emptyList(), signals) }

        compose.onNodeWithText("Turtle Breakout").assertExists()
        compose.onNodeWithText("Short Model").assertExists()
        compose.onNodeWithText("Connors RSI").assertDoesNotExist()
        compose.onNodeWithText("2 / 3 ACTIVE").assertExists()
    }

    @Test
    fun `given SHOW ALL toggle when switched on and off then flat rows appear and disappear`() {
        val signals = listOf(turtle, connors)
        compose.setContent { QuantStrategyBoardSection(emptyList(), signals) }

        compose.onNodeWithText("Connors RSI").assertDoesNotExist()
        compose.onNodeWithText("SHOW ALL").performClick()
        compose.onNodeWithText("Connors RSI").assertExists()
        compose.onNodeWithText("SHOW ALL").performClick()
        compose.onNodeWithText("Connors RSI").assertDoesNotExist()
    }
}
