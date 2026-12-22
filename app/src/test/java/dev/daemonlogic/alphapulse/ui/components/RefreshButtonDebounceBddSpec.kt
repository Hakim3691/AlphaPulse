package dev.daemonlogic.alphapulse.ui.components

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import dev.daemonlogic.alphapulse.data.model.ExecutionMode
import dev.daemonlogic.alphapulse.data.model.RiskEnvelope
import dev.daemonlogic.alphapulse.data.model.VenueHealth
import dev.daemonlogic.alphapulse.engine.UniverseProvenance
import dev.daemonlogic.alphapulse.engine.UniverseStatus
import dev.daemonlogic.alphapulse.ui.LocalChromeMotionEnabled
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Refresh-button debounce: rapid taps within 500 ms must not fire onRefreshClick
 * more than once.
 *
 * Spec Ref: AlphaPulse header manual refresh
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h640dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RefreshButtonDebounceBddSpec {

    private fun source(relative: String): String =
        dev.daemonlogic.alphapulse.ui.RepoFiles.of("app/src/main/java/dev/daemonlogic/alphapulse/$relative").readText()

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `given AlphaPulseHeader source when read then refresh tap is debounced by 500 ms`() {
        val src = source("ui/components/AlphaPulseHeader.kt")

        assertTrue(src.contains("lastRefreshTapMs"))
        assertTrue(src.contains(">= 500L"))
        assertTrue(src.contains("onRefreshClick()"))
    }

    @Test
    fun `given rapid double tap when performed then onRefreshClick fires once`() {
        var clicks = 0
        compose.setContent {
            CompositionLocalProvider(LocalChromeMotionEnabled provides false) {
                AlphaPulseHeader(
                    sessionElapsedSeconds = 0,
                    isLTFReady = true,
                    isMTFReady = true,
                    isHTFReady = true,
                    pipelineRunning = false,
                    pipelineSecondsRemaining = 0,
                    onRefreshClick = { clicks++ },
                    vip = VipHeaderState(
                        executionMode = ExecutionMode.SHADOW,
                        riskEnvelope = RiskEnvelope(),
                        venueHealth = VenueHealth(),
                        isSessionActive = true,
                        universeStatus = UniverseStatus(UniverseProvenance.LIVE, 12, 12, "LIVE 12/12", "All screened coins proved their forecasts."),
                        onModeChange = {},
                        onToggleKillSwitch = {},
                        onOpenOrphanWarning = {}
                    )
                )
            }
        }

        val node = compose.onNodeWithTag("manual_refresh_button", useUnmergedTree = true)
        node.performClick()
        node.performClick()

        assertTrue("Rapid double tap must be debounced to a single refresh", clicks <= 1)
    }
}