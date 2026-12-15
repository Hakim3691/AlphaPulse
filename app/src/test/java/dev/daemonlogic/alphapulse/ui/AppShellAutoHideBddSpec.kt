package dev.daemonlogic.alphapulse.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.alphapulse.contract.ModuleInstallState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Phase 1 §7 / v1.0.50 chrome contract: the bottom bar follows the shared chrome state.
 *
 * v1.0.48 shipped `navBarVisible` that nothing flipped, and v1.0.49's scroll-direction
 * rule still only hid the footer. The bar now leaves when [ChromeVisibilityState] hides
 * and returns when the state reveals.
 *
 * Spec Ref: Phase 1 §7, C-33, C-57
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h640dp-xhdpi")
class AppShellAutoHideBddSpec {

    @get:Rule
    val compose = createComposeRule()

    private fun mountShell(installState: ModuleInstallState, chrome: ChromeVisibilityState) {
        compose.setContent {
            AppShell(
                installState = installState,
                downloadProgress = 0,
                onUnlockTrader = {},
                onTraderTab = {},
                chrome = chrome
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(240.dp)
                        .testTag("core_body")
                )
            }
        }
    }

    @Test
    fun `given the unlocked app when the chrome hides then the bottom bar leaves and returns on reveal`() {
        val chrome = ChromeVisibilityState()
        mountShell(ModuleInstallState.INSTALLED, chrome)

        compose.onNodeWithTag("app_bottom_nav").assertExists()

        chrome.hideInstantly()
        compose.waitForIdle()
        compose.onNodeWithTag("app_bottom_nav").assertDoesNotExist()

        chrome.reveal()
        compose.waitForIdle()
        compose.onNodeWithTag("app_bottom_nav").assertExists()
    }

    @Test
    fun `given the pre-entitlement app when the chrome hides then the unlock bar leaves too`() {
        val chrome = ChromeVisibilityState()
        mountShell(ModuleInstallState.ENTITLEMENT_REQUIRED, chrome)

        compose.onNodeWithTag("app_bottom_nav").assertExists()

        chrome.hideInstantly()
        compose.waitForIdle()
        compose.onNodeWithTag("app_bottom_nav").assertDoesNotExist()

        chrome.reveal()
        compose.waitForIdle()
        compose.onNodeWithTag("app_bottom_nav").assertExists()
    }
}
