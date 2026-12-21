package dev.daemonlogic.alphapulse.ui

/**
 * Phase 1 §7: the base shell that hosts AlphaPulse and, after the simulated
 * entitlement, the shared navigation.
 *
 * The core analysis surface is a plain content slot. It is never passed the install
 * state, the download progress or a trader callback, so installing or removing
 * `:proactive_trader` cannot restyle or move anything inside it (D6).
 *
 * The bar itself is [AlphaPulseNavBar], the same composable the workspace's host uses:
 * before entitlement it is one `VIP Features` slot, afterwards the six canonical tabs
 * with `Alpha Pulse` first. The old floating auto-trader button and the redundant
 * Analysis tab are deliberately gone — they collided with the bottom cards and
 * duplicated a surface that is already the whole screen.
 *
 * Spec Ref: Phase 1 §7, D5, D6, Directive §3 Bottom Bar, C-57
 */

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.alphapulse.contract.ModuleInstallState
import dev.daemonlogic.alphapulse.ui.theme.BrandDark

@Composable
fun AppShell(
    installState: ModuleInstallState,
    downloadProgress: Int,
    onUnlockTrader: () -> Unit,
    onTraderTab: () -> Unit,
    onSelectTab: (ProactiveMsTab) -> Unit = { if (it != ProactiveMsTab.ALPHA_PULSE) onTraderTab() },
    modifier: Modifier = Modifier,
    scrollState: androidx.compose.foundation.ScrollState = rememberScrollState(),
    chrome: ChromeVisibilityState = rememberChromeVisibility(),
    coreContent: @Composable (scrollState: androidx.compose.foundation.ScrollState) -> Unit
) {
    // One auto-hide state machine for both pieces of chrome. Industry-standard
    // scroll behaviour hides the header and footer on scroll down and reveals them
    // on scroll up; touching either edge also brings them back.
    LaunchedEffect(scrollState, chrome) {
        var lastOffset = scrollState.value
        snapshotFlow { scrollState.value }.collect { offset ->
            chrome.onScroll(offset - lastOffset)
            lastOffset = offset
        }
    }
    CompositionLocalProvider(LocalChromeVisibility provides chrome) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(BrandDark)
                .chromeEdgeProximityReveal(chrome)
        ) {
            Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = BrandDark,
        // The AlphaPulse screen applies the status-bar inset itself; the shell only
        // pays for the bar it adds.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            AlphaPulseNavBar(
                installState = installState,
                downloadProgress = downloadProgress,
                activeTab = ProactiveMsTab.ALPHA_PULSE,
                onSelectTab = onSelectTab,
                onUnlockVip = onUnlockTrader,
                visible = chrome.visible
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                // The screen draws its own fixed header inside this slot, so no top
                // padding is added here. `innerPadding` already reserves the bottom
                // bar's height; because the bar is wrapped in AnimatedVisibility it
                // collapses to zero when hidden, letting the content expand into the
                // released space instead of leaving a 48dp gap.
                .padding(innerPadding)
                .testTag(TraderNavigation.CORE_SURFACE_TAG)
        ) {
            coreContent(scrollState)
        }
            }
        }
    }
}
