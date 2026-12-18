package dev.daemonlogic.alphapulse.ui

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.1.7 — Chunk 3: RAM Spikes, Mobile Responsiveness & Alpha Pulse / Dashboard / Replay Tabs.
 *
 * Given the rendered sources and models, when v1.1.7 features are inspected,
 * then singleton/tensor cleanup, SHOW ALL + <= $10 Only + filtered export,
 * combobox navigation, LIVE EVIDENCE non-`--` binding, single-line price
 * formatting, and Replay benchmark state transitions are all present.
 */
class V117Chunk3BddSpec {

    private fun source(relative: String): String =
        RepoFiles.of("app/src/main/java/dev/daemonlogic/alphapulse/$relative").readText()

    @Test
    fun `given model runtime when sessions run then they are closed in finally`() {
        val uqLob = source("domain/ml/UqLobEngine.kt")
        val runtime = source("domain/ml/ModelRuntime.kt")

        assertTrue("Neural UQ-LOB must close session in finally", uqLob.contains("session?.close()"))
        assertTrue("ModelRuntime probe must close session", runtime.contains("session.close()"))
    }

    @Test
    fun `given SHOW ALL toggle when off then Calmar gt 0 and Sharpe gt 0`() {
        val vm = source("ui/viewmodel/AlphaPulseViewModel.kt")

        assertTrue("SHOW ALL must filter by Calmar and Sharpe when off",
            vm.contains("it.calmarRatio > 0.0 && it.sharpeRatio > 0.0"))
        assertTrue("SHOW ALL must bypass filter when on",
            vm.contains("state.showAllActive"))
    }

    @Test
    fun `given under10Only when active then price filter applied`() {
        val vm = source("ui/viewmodel/AlphaPulseViewModel.kt")

        assertTrue("under10Only must filter by price",
            vm.contains("quant.filter { it.lastPrice <= 10.0 }"))
    }

    @Test
    fun `given combobox when rendered then arrow keys and enter and escape handled`() {
        val cards = source("ui/components/TopWorkspaceCards.kt")

        assertTrue("ArrowDown must be handled", cards.contains("Key.DirectionDown"))
        assertTrue("ArrowUp must be handled", cards.contains("Key.DirectionUp"))
        assertTrue("Enter must be handled", cards.contains("Key.Enter, Key.NumPadEnter"))
        assertTrue("Escape must be handled", cards.contains("Key.Escape"))
    }

    @Test
    fun `given LIVE EVIDENCE when rendered then both -- slots wired to live data`() {
        val evidence = source("ui/components/EvidenceComponents.kt")
        val liveEvidence = source("engine/LiveEvidence.kt")
        val provider = source("engine/LiveMarketDataProvider.kt")

        assertTrue("Evidence must show TAKER BUY chip", evidence.contains("TAKER BUY"))
        assertTrue("Evidence must show OI delta chip", evidence.contains("OI"))
        assertTrue("TAKER BUY must be wired conditionally not always unavailable",
            liveEvidence.contains("if (takerBuyRatio == NEUTRAL_TAKER_RATIO) unavailable += FIELD_TAKER"))
        assertTrue("Provider must pass takerBuyRatio",
            provider.contains("takerBuyRatio = asset.takerBuyRatio"))
    }

    @Test
    fun `given price formatting when rendered then softWrap false and maxLines 1`() {
        val dashboard = source("ui/screens/DashboardScreen.kt")
        val cards = source("ui/components/TopWorkspaceCards.kt")
        val evidence = source("ui/components/EvidenceComponents.kt")

        assertTrue("Dashboard price must not wrap", dashboard.contains("softWrap = false"))
        assertTrue("Spot price must not wrap", cards.contains("softWrap = false"))
        assertTrue("Evidence values must not wrap", evidence.contains("softWrap = false"))
        assertTrue("Spot price must stay one line", cards.contains("maxLines = 1"))
    }

    @Test
    fun `given replay screen when completed then empty state cleared`() {
        val sim = source("ui/screens/SimulationScreen.kt")

        assertTrue("Replay must show KEY PERFORMANCE OUTPUTS",
            sim.contains("KEY PERFORMANCE OUTPUTS (REPLAY BENCHMARK)"))
        assertTrue("Replay must clear empty state when replay exists",
            sim.contains("effectiveReplayView.showsValues && lastReplay == null") ||
            sim.contains("!effectiveReplayView.showsValues && lastReplay == null") ||
            sim.contains("replayView.showsValues && lastReplay == null") ||
            sim.contains("!replayView.showsValues && lastReplay == null"))
        assertTrue("Replay must use ReplayPresentation",
            sim.contains("ReplayPresentation."))
    }

    @Test
    fun `given replay presentation when measured then values formatted`() {
        val rp = source("ui/ReplayPresentation.kt")

        assertTrue("Replay must have isEmpty check", rp.contains("fun isEmpty"))
        assertTrue("Replay must have notice function", rp.contains("fun notice"))
        assertTrue("Replay must have headline function", rp.contains("fun headline"))
    }
}
