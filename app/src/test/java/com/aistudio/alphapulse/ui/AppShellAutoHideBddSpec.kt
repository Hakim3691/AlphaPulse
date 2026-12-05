package com.aistudio.alphapulse.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import com.alphapulse.contract.ModuleInstallState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Phase 1 §7 / v1.0.48 chrome contract: the bottom bar auto-hides while the user reads.
 *
 * v1.0.48 shipped `navBarVisible` in [AppShell], but nothing ever changed it, so the
 * bar was permanently pinned to the bottom of every screen. These scenarios drive the
 * real shell with the real scroll state and a scrollable core slot: the bar must leave
 * on scroll-down and return on scroll-up. The pre-entitlement unlock bar is covered
 * because it skipped the animated wrapper entirely.
 *
 * Spec Ref: Phase 1 §7, C-33, C-57
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h640dp-xhdpi")
class AppShellAutoHideBddSpec {

    @get:Rule
    val compose = createComposeRule()

    /**
     * Mounts the shell exactly as `MainActivity` does: the shell owns the scroll state
     * and hands it to the core content, which is the thing that actually scrolls.
     */
    private fun mountShell(installState: ModuleInstallState) {
        compose.setContent {
            val scrollState = rememberScrollState()
            AppShell(
                installState = installState,
                downloadProgress = 0,
                onUnlockTrader = {},
                onTraderTab = {},
                scrollState = scrollState
            ) { state ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(state)
                        .testTag("scroll_body")
                ) {
                    Box(modifier = Modifier.fillMaxWidth().height(2_400.dp))
                }
            }
        }
    }

    @Test
    fun `given the unlocked app when the content scrolls down then the bottom bar hides and returns on scroll up`() {
        mountShell(ModuleInstallState.INSTALLED)

        compose.onNodeWithTag("app_bottom_nav").assertExists()

        compose.onNodeWithTag("scroll_body").performTouchInput { swipeUp() }
        compose.waitForIdle()
        compose.onNodeWithTag("app_bottom_nav").assertDoesNotExist()

        compose.onNodeWithTag("scroll_body").performTouchInput { swipeDown() }
        compose.waitForIdle()
        compose.onNodeWithTag("app_bottom_nav").assertExists()
    }

    @Test
    fun `given the pre-entitlement app when the content scrolls down then the unlock bar hides too`() {
        mountShell(ModuleInstallState.ENTITLEMENT_REQUIRED)

        compose.onNodeWithTag("app_bottom_nav").assertExists()

        compose.onNodeWithTag("scroll_body").performTouchInput { swipeUp() }
        compose.waitForIdle()
        compose.onNodeWithTag("app_bottom_nav").assertDoesNotExist()
    }
}
