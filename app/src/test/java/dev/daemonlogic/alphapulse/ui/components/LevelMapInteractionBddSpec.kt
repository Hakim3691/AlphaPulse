package dev.daemonlogic.alphapulse.ui.components

import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import dev.daemonlogic.alphapulse.data.model.LevelMap
import dev.daemonlogic.alphapulse.data.model.LevelZone
import dev.daemonlogic.alphapulse.data.model.ZoneType
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * C-87 — tapping the level map names the shelf under the finger.
 *
 * Spec Ref: §8 Structure, §39 UI, C-86, C-87
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h640dp-xhdpi")
class LevelMapInteractionBddSpec {

    @get:Rule
    val compose = createComposeRule()

    private val map = LevelMap(
        asset = "BTWUSDT",
        zones = listOf(
            LevelZone(
                id = "shelf-1",
                zoneType = ZoneType.HTF_RESISTANCE,
                priceLow = 99.0,
                priceHigh = 111.0,
                timeframe = "4h",
                confidence = 70,
                touches = 2,
                freshnessScore = 60
            )
        ),
        dominantPivot = 105.0,
        damageScore = 10,
        confidenceSummary = 60,
        timestamp = 0L
    )

    @Test
    fun `given a rendered level map when the chart is tapped then the shelf detail is shown`() {
        compose.setContent {
            LevelMapCanvas(levelMap = map, currentPrice = 105.0, activeCampaign = null)
        }

        compose.onNodeWithText("TAP A BAND FOR DETAIL").assertExists()

        compose.onNodeWithTag("level_map_tap").performTouchInput { click(center) }

        compose.onNodeWithTag("level_map_detail")
            .assertTextContains("4h HTF Resistance Band", substring = true)
    }
}
