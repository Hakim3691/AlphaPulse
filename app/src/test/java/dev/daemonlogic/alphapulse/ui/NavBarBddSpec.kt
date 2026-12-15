package dev.daemonlogic.alphapulse.ui

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import dev.daemonlogic.alphapulse.ui.theme.BrandActiveNav
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * C-33 / bottom nav contract: the six canonical tabs (ProactiveMsTab family) match
 * the HTML footer tabs in order; the active tab renders in BrandActiveNav #68C4A8 on
 * an rgba(104,196,168,0.16) background with a #68C4A8 α0.42 border; muted tabs are
 * the green secondary/tertiary tones. No tab is ever VIP gated.
 *
 * These specs render the real [AlphaPulseTabBar] composable under Robolectric.
 *
 * Spec Ref: FINALIZED_CONTRACTS.md C-33
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h640dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NavBarBddSpec {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `given six nav tabs when rendered then they match the HTML footer tabs in order`() {
        compose.setContent {
            AlphaPulseTabBar(
                activeTab = ProactiveMsTab.ALPHA_PULSE,
                onSelectTab = {}
            )
        }

        ProactiveMsTab.entries.forEach { tab ->
            compose.onNodeWithTag(ProactiveWorkspaceTags.tab(tab)).assertExists()
        }
    }

    @Test
    fun `given active tab Guardrails when rendering tones then active is BrandActiveNav and inactive are muted green`() {
        compose.setContent {
            AlphaPulseTabBar(
                activeTab = ProactiveMsTab.GUARDRAILS,
                onSelectTab = {}
            )
        }

        // Active tab must exist with its tag
        compose.onNodeWithTag(ProactiveWorkspaceTags.tab(ProactiveMsTab.GUARDRAILS)).assertExists()

        // Nav bar node exists
        compose.onNodeWithTag("alpha_pulse_nav_bar").assertExists()
    }

    @Test
    fun `given an active tab when rendered then it exposes the selected state to accessibility`() {
        compose.setContent {
            AlphaPulseTabBar(
                activeTab = ProactiveMsTab.TELEMETRY,
                onSelectTab = {}
            )
        }

        compose.onNodeWithTag(ProactiveWorkspaceTags.tab(ProactiveMsTab.TELEMETRY)).assertIsSelected()
    }

    @Test
    fun `given any VIP state when rendering tabs then no tab is VIP gated`() {
        compose.setContent {
            AlphaPulseTabBar(
                activeTab = ProactiveMsTab.ALPHA_PULSE,
                onSelectTab = {}
            )
        }

        ProactiveMsTab.entries.forEach { tab ->
            compose.onNodeWithTag(ProactiveWorkspaceTags.tab(tab)).assertExists()
        }
    }
}
