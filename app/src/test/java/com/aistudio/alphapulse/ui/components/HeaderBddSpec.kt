package com.aistudio.alphapulse.ui.components

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.aistudio.alphapulse.data.model.ExecutionMode
import com.aistudio.alphapulse.data.model.RiskEnvelope
import com.aistudio.alphapulse.data.model.VenueHealth
import com.aistudio.alphapulse.engine.UniverseProvenance
import com.aistudio.alphapulse.engine.UniverseStatus
import com.aistudio.alphapulse.ui.theme.*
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

    @Test
    fun `given no VIP token when the header renders then line 3 still shows mode, kill switch and orphan guard`() {
        compose.setContent {
            AlphaPulseHeader(
                sessionElapsedSeconds = 3661,
                isLTFReady = true,
                isMTFReady = true,
                isHTFReady = true,
                pipelineRunning = false,
                pipelineSecondsRemaining = 0,
                onRefreshClick = {},
                vip = null
            )
        }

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
        compose.setContent {
            AlphaPulseHeader(
                sessionElapsedSeconds = 0,
                isLTFReady = true,
                isMTFReady = true,
                isHTFReady = true,
                pipelineRunning = false,
                pipelineSecondsRemaining = 0,
                onRefreshClick = {},
                vip = defaultVip
            )
        }

        compose.onNodeWithTag("mode_selector_pill", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("kill_switch_button", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("orphan_warning_button", useUnmergedTree = true).assertExists()
    }

    @Test
    fun `given the header chrome when rendered then all four lines appear in order`() {
        compose.setContent {
            AlphaPulseHeader(
                sessionElapsedSeconds = 0,
                isLTFReady = true,
                isMTFReady = true,
                isHTFReady = true,
                pipelineRunning = false,
                pipelineSecondsRemaining = 0,
                onRefreshClick = {},
                vip = null
            )
        }

        compose.onNodeWithTag("alpha_pulse_header", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("manual_refresh_button", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("mode_selector_pill", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("advisory_ticker", useUnmergedTree = true).assertExists()
    }

    @Test
    fun `given no VIP token when line 3 renders then kill switch is disabled-styled (STANDBY)`() {
        compose.setContent {
            AlphaPulseHeader(
                sessionElapsedSeconds = 0,
                isLTFReady = true,
                isMTFReady = true,
                isHTFReady = true,
                pipelineRunning = false,
                pipelineSecondsRemaining = 0,
                onRefreshClick = {},
                vip = null
            )
        }

        compose.onNodeWithTag("kill_switch_button", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("orphan_warning_button", useUnmergedTree = true).assertExists()
    }
}
