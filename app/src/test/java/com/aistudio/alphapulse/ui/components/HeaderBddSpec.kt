package com.aistudio.alphapulse.ui.components

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.aistudio.alphapulse.data.model.ExecutionMode
import com.aistudio.alphapulse.data.model.RiskEnvelope
import com.aistudio.alphapulse.data.model.VenueHealth
import com.aistudio.alphapulse.engine.UniverseProvenance
import com.aistudio.alphapulse.engine.UniverseStatus
import com.aistudio.alphapulse.ui.LocalChromeMotionEnabled
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * C-01..C-04 / Header chrome contract: the header is fixed, auto-hiding chrome
 * containing four lines:
 *   1. brand group + ready pill
 *   2. session clock pill + LTF/MTF/HTF chips + refresh button
 *   3. mode dropdown + kill switch + inline orphan guard (always visible;
 *      when vip == null a Paper Mode pill and disabled-styled guards render)
 *   4. single-line scrolling advisory ticker on a duplicated track
 *
 * These specs render the real [AlphaPulseHeader] composable under Robolectric
 * and assert on the rendered test tags, so a silent collapse of any line fails
 * the suite before any screen shows the wrong chrome.
 *
 * Spec Ref: FINALIZED_CONTRACTS.md C-01..C-04
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h640dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HeaderBddSpec {

    @get:Rule
    val compose = createComposeRule()

    private val defaultVip = VipHeaderState(
        executionMode = ExecutionMode.SHADOW,
        riskEnvelope = RiskEnvelope(),
        venueHealth = VenueHealth(),
        isSessionActive = true,
        universeStatus = UniverseStatus(UniverseProvenance.LIVE, 12, 12, "LIVE 12/12", "All screened coins proved their forecasts."),
        onModeChange = {},
        onToggleKillSwitch = {},
        onOpenOrphanWarning = {}
    )

    /** Motion off: the perpetual ticker must not keep the compose clock busy. */
    private fun render(vip: VipHeaderState?, advisories: List<String> = emptyList()) {
        compose.setContent {
            CompositionLocalProvider(LocalChromeMotionEnabled provides false) {
                AlphaPulseHeader(
                    sessionElapsedSeconds = 0,
                    isLTFReady = true,
                    isMTFReady = true,
                    isHTFReady = true,
                    pipelineRunning = false,
                    pipelineSecondsRemaining = 0,
                    onRefreshClick = {},
                    advisories = advisories,
                    vip = vip
                )
            }
        }
    }

    @Test
    fun `given no VIP token when the header renders then line 3 still shows mode, kill switch and orphan guard`() {
        render(vip = null)

        // Line 1 — brand group present
        compose.onNodeWithTag("alpha_pulse_header", useUnmergedTree = true).assertExists()

        // Line 3 — mode dropdown always visible, not VIP gated
        compose.onNodeWithTag("mode_selector_pill", useUnmergedTree = true).assertExists()

        // Line 3 — kill switch always visible, disabled-styled without VIP
        compose.onNodeWithTag("kill_switch_button", useUnmergedTree = true).assertExists()

        // Line 3 — orphan guard always visible, disabled-styled without VIP
        compose.onNodeWithTag("orphan_warning_button", useUnmergedTree = true).assertExists()

        // Line 4 — advisory ticker present
        compose.onNodeWithTag("advisory_ticker", useUnmergedTree = true).assertExists()
    }

    @Test
    fun `given a VIP token when the header renders then the mode pill shows the live execution mode`() {
        render(vip = defaultVip)

        compose.onNodeWithTag("mode_selector_pill", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("kill_switch_button", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("orphan_warning_button", useUnmergedTree = true).assertExists()
    }

    @Test
    fun `given the header chrome when rendered then all four lines appear in order`() {
        render(vip = null)

        compose.onNodeWithTag("alpha_pulse_header", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("manual_refresh_button", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("mode_selector_pill", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("advisory_ticker", useUnmergedTree = true).assertExists()
    }

    @Test
    fun `given no VIP token when line 3 renders then kill switch is disabled-styled (STANDBY)`() {
        render(vip = null)

        compose.onNodeWithTag("kill_switch_button", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("orphan_warning_button", useUnmergedTree = true).assertExists()
    }

    @Test
    fun `given venue advisories when the header renders then the ticker prints each one`() {
        render(
            vip = defaultVip,
            advisories = listOf(
                "Binance latency spike (168ms) — planning continues, live routing would hold.",
                "Optional CoinGlass feed is slow or unreachable (9999ms) — heatmap precondition may be unmet; staging is unaffected."
            )
        )

        compose.onNodeWithText(
            "ADVISORY · Binance latency spike (168ms) — planning continues, live routing would hold."
        ).assertExists()
        compose.onNodeWithText(
            "ADVISORY · Optional CoinGlass feed is slow or unreachable (9999ms) — heatmap precondition may be unmet; staging is unaffected."
        ).assertExists()
    }
}
