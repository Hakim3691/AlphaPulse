package dev.daemonlogic.alphapulse.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import dev.daemonlogic.alphapulse.data.model.AuditLogAction
import dev.daemonlogic.alphapulse.data.model.AuditLogEntry
import dev.daemonlogic.alphapulse.data.model.BacktestMetrics
import dev.daemonlogic.alphapulse.data.model.CryptoAsset
import dev.daemonlogic.alphapulse.data.model.EvidenceFrame
import dev.daemonlogic.alphapulse.data.model.ExecutionMode
import dev.daemonlogic.alphapulse.data.model.LiquidationContext
import dev.daemonlogic.alphapulse.data.model.MarketRegime
import dev.daemonlogic.alphapulse.data.model.RiskEnvelope
import dev.daemonlogic.alphapulse.data.model.VenueHealth
import dev.daemonlogic.alphapulse.engine.LiveEvidence
import dev.daemonlogic.alphapulse.engine.LiveMarketDataProvider
import dev.daemonlogic.alphapulse.engine.ReplayEngine.ReplayResult
import dev.daemonlogic.alphapulse.engine.ReplayProvenance
import dev.daemonlogic.alphapulse.engine.SimulationHarness
import dev.daemonlogic.alphapulse.engine.UniverseProvenancePolicy
import dev.daemonlogic.alphapulse.ui.components.EvidenceItemRow
import dev.daemonlogic.alphapulse.ui.screens.SimulationScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * v1.1.9 — the four on-device fixes:
 *  1. VIP workspace header shows the active-coin news ticker, not Stop-out/Ping/RAM.
 *  2. Dashboard LIVE EVIDENCE OI Δ 1H uses a real measured delta when samples exist.
 *  3. Replay benchmark uses the effective replay view for all metrics, while C-83
 *     still withholds a benchmark measured on another coin.
 *  4. Audit ledger header and row cells share fixed column widths on a narrow phone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h640dp-xhdpi")
class V119BddSpec {

    @get:Rule
    val compose = createComposeRule()

    // ---- 1. VIP header ticker ----

    @Test
    fun `given a VIP workspace with live news when the header renders then news replaces stop out ping ram`() {
        compose.setContent {
            CompositionLocalProvider(LocalChromeMotionEnabled provides false) {
                ProactiveWorkspaceScreen(
                    state = MainUiState(
                        executionMode = ExecutionMode.PAPER,
                        riskEnvelope = RiskEnvelope(worstCaseStopOutR = 0.8),
                        venueHealth = VenueHealth(binancePingMs = 42, availableRamMb = 2_048),
                        isSessionActive = true,
                        universeStatus = UniverseProvenancePolicy.assess(12, 12, true),
                        newsTickerText = "SQUARE: Bitcoin ETF inflows hit record high  ·  WHALE BTC BUY 600k"
                    ),
                    workspace = ProactiveMsWorkspaceState(activeTab = ProactiveMsTab.DASHBOARD),
                    actions = ProactiveWorkspaceActions(onSelectTab = {}),
                    alphaPulseTab = {}
                )
            }
        }

        compose.onNodeWithText(
            "SQUARE: Bitcoin ETF inflows hit record high",
            substring = true,
            useUnmergedTree = true
        ).assertExists()
        assertTrue(
            "Static Stop-out text must not remain in the VIP header ticker",
            compose.onAllNodesWithText("Stop-out", substring = true, useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        )
        assertTrue(
            "Static Ping text must not remain in the VIP header ticker",
            compose.onAllNodesWithText("Ping:", substring = true, useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        )
        assertTrue(
            "Static RAM text must not remain in the VIP header ticker",
            compose.onAllNodesWithText("RAM:", substring = true, useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        )
    }

    @Test
    fun `given the workspace source when read then it passes the MainUiState news ticker to the shared header`() {
        val source = RepoFiles.of(
            "app/src/main/java/dev/daemonlogic/alphapulse/ui/ProactiveWorkspace.kt"
        ).readText()

        assertTrue(
            "ProactiveWorkspace must pass state.newsTickerText to AlphaPulseHeader",
            source.contains("newsTicker = state.newsTickerText")
        )
    }

    // ---- 2. Dashboard OI Δ 1H ----

    private fun asset(oi: Double): CryptoAsset = CryptoAsset(
        symbol = "SOLUSDT",
        baseAsset = "SOL",
        lastPrice = 100.0,
        priceChange24h = 1.0,
        quoteVolume24h = 1_000_000_000.0,
        orderBookSpreadPct = 0.02,
        fundingRatePct = 0.0001,
        predictedFundingPct = 0.0001,
        openInterestUsd = oi,
        basisPremiumPct = 0.0,
        atr5m = 0.1,
        atr1h = 0.2,
        atr4h = 0.4,
        regime = MarketRegime.BALANCE,
        tacticalBias = 10,
        strategicBias = 10,
        primaryPainPath = "",
        liquidationContext = LiquidationContext.EMPTY
    )

    @Test
    fun `given a stale latest OI sample when the evidence frame builds then fresh asset OI is recorded and the delta is real`() {
        val provider = LiveMarketDataProvider()
        val now = 1_800_000_000_000L
        provider.recordOi("SOLUSDT", 100.0, now - LiveEvidence.OI_WINDOW_MS)
        provider.recordOi("SOLUSDT", 105.0, now - 10 * 60_000L)

        val frame = provider.buildEvidenceFrame(asset(oi = 110.0), nowMs = now)

        assertTrue(
            "OI Δ 1H must be available once a fresh sample joins the one-hour baseline",
            frame.isAvailable(LiveEvidence.FIELD_OI_1H)
        )
        assertEquals(10.0, frame.oiDelta1hPct, 0.01)
    }

    @Test
    fun `given measured live evidence when the dashboard strip renders then OI delta shows a real percent not an em dash`() {
        val evidence = EvidenceFrame(
            timestamp = 1L,
            asset = "SOLUSDT",
            oiDelta1hPct = 10.0,
            fundingRateChangePct = 0.0001,
            basisDeltaBps = 0.0,
            takerBuyRatio = 0.54,
            acceptanceQuality = 0.72,
            rejectionQuality = 0.41,
            trapProbabilityPct = 24,
            lobImbalancePct = 0.2,
            rollingVolumeDeltaPct = 54.0,
            recentImpulseQuality = "Measured from live open interest and funding",
            unavailableFields = emptySet()
        )

        compose.setContent { EvidenceItemRow(evidence = evidence) }

        compose.onNodeWithText("10.00%").assertExists()
    }

    // ---- 3. Replay benchmark ----

    private fun replayResult(symbol: String): ReplayResult = ReplayResult(
        metrics = BacktestMetrics(
            capturedMoveBeforeConfirmationPct = 12.5,
            averageInvalidationSpeedSec = 45.0,
            orderMissRatePct = 1.0,
            maxAdverseExcursionPct = 2.0,
            falsePositiveInvalidationPct = 0.5,
            pnlByRegime = mapOf("Balance" to 100.0)
        ),
        campaigns = emptyList(),
        templates = emptyList(),
        totalTicks = 1,
        degradedFeeds = false,
        insufficientHistory = false,
        candleCount = 120,
        symbol = symbol
    )

    @Test
    fun `given a completed scenario result without separate provenance when the coin matches then all replay metrics use the effective view`() {
        val result = replayResult("BTCUSDT")
        compose.setContent {
            SimulationScreen(
                metrics = result.metrics,
                selectedScenario = SimulationHarness().availableScenarios.first(),
                onRunScenario = {},
                lastReplay = result,
                selectedSymbol = "BTCUSDT"
            )
        }

        compose.onNodeWithTag("replay_provenance").assertExists()
        compose.onNodeWithText("12.50%").assertExists()
        compose.onNodeWithText("45.00 sec").assertExists()
        compose.onNodeWithTag("replay_benchmark_empty").assertDoesNotExist()
    }

    @Test
    fun `given provenance for another coin when the replay screen renders then C-83 warning stays and metrics are withheld`() {
        val result = replayResult("BTCUSDT")
        compose.setContent {
            SimulationScreen(
                metrics = result.metrics,
                selectedScenario = SimulationHarness().availableScenarios.first(),
                onRunScenario = {},
                lastReplay = result,
                selectedSymbol = "ETHUSDT",
                provenance = ReplayProvenance("BTCUSDT", candleCount = 120, measuredAtMs = 1L)
            )
        }

        compose.onNodeWithTag("replay_provenance_warning").assertExists()
        compose.onNodeWithText(
            "The last replay measured BTCUSDT but the selected coin is ETHUSDT",
            substring = true
        ).assertExists()
        compose.onNodeWithText("12.50%").assertDoesNotExist()
    }

    // ---- 4. Audit ledger column alignment ----

    @Test
    fun `given the audit ledger at 360dp when it renders then header and row cells share the same column bounds`() {
        val entry = AuditLogEntry(
            id = 1,
            timestamp = 1_800_000_000_000L,
            asset = "BTCUSDT",
            campaignId = "PREFLIGHT",
            action = AuditLogAction.CAMPAIGN_STAGED,
            reasonCode = "PREFLIGHT_PASSED",
            message = "Pre-flight diagnostics passed"
        )
        compose.setContent { ProactiveAuditTab(entries = listOf(entry)) }

        listOf("TIME", "ASSET", "ACTION", "BOARD", "REASON", "MESSAGE").forEach { column ->
            val header = compose.onNodeWithTag(
                ProactiveAuditTags.headerCell(column),
                useUnmergedTree = true
            ).getUnclippedBoundsInRoot()
            val cell = compose.onNodeWithTag(
                ProactiveAuditTags.cell(entry.id, column),
                useUnmergedTree = true
            ).getUnclippedBoundsInRoot()
            assertEquals(
                "$column header and row must start at the same x",
                header.left.value,
                cell.left.value,
                0.5f
            )
            val headerWidth = (header.right - header.left).value
            val cellWidth = (cell.right - cell.left).value
            assertEquals(
                "$column header and row must have the same width",
                headerWidth,
                cellWidth,
                0.5f
            )
            assertTrue("$column must have a non-zero width", headerWidth > 0f)
        }
        compose.onNodeWithText("CAMPAIGN STAGED", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("PREFLIGHT", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("REASON", useUnmergedTree = true).assertExists()
    }
}
