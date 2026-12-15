package dev.daemonlogic.alphapulse.ui.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import dev.daemonlogic.alphapulse.data.model.BacktestMetrics
import dev.daemonlogic.alphapulse.engine.SimulationHarness
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * C-85 — every scenario card shows a usable Replay action at 360dp.
 *
 * The title had no weight, so at phone width it pushed the button out of its row and the
 * card showed a featureless blue sliver with no glyph or label.
 *
 * Spec Ref: §37 Historical Replay, C-82, C-85
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h640dp-xhdpi")
class ReplayCardActionBddSpec {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `given the replay tab at 360dp when it renders then each scenario keeps a labelled play action`() {
        compose.setContent {
            SimulationScreen(
                metrics = BacktestMetrics(),
                selectedScenario = null,
                onRunScenario = {},
                selectedSymbol = "BTWUSDT"
            )
        }

        val cards = SimulationHarness().availableScenarios
        compose.onNodeWithTag("scenario_coverage").assertExists()

        // A LazyColumn composes only what is on screen, so each card is scrolled to in
        // turn; every one of them must keep its labelled action at 360dp.
        cards.forEach { scenario ->
            val tag = "scenario_replay_${scenario.id}"
            compose.onNodeWithTag("simulation_screen").performScrollToNode(hasTestTag(tag))
            compose.onNodeWithTag(tag).assertIsDisplayed()
        }
    }
}
