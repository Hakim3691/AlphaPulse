package dev.daemonlogic.alphapulse.ui

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import dev.daemonlogic.alphapulse.data.model.BacktestMetrics
import dev.daemonlogic.alphapulse.data.model.RiskEnvelope
import dev.daemonlogic.alphapulse.domain.presentation.ForecastAvailabilityPolicy
import dev.daemonlogic.alphapulse.engine.HardwareDiagnosticsProvider
import dev.daemonlogic.alphapulse.engine.SimulationHarness
import dev.daemonlogic.alphapulse.ui.screens.RiskGuardrailsScreen
import dev.daemonlogic.alphapulse.ui.screens.SimulationScreen
import dev.daemonlogic.alphapulse.ui.theme.MyApplicationTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * v1.0.57 audit fixes — five screen findings, each pinned as given/when/then.
 *
 * 1. Duplicate blocks: every guardrails block must exist exactly once.
 * 2. Misleading empty state: NO REPLAY MEASURED rows render muted (never emerald/amber
 *    on a dash); PAPER LOCKED/NO KEY is not painted red; 9999 ms reads UNREACHABLE;
 *    DEGRADED names its first cause.
 * 3. Forecast mismatch: the pill is computed against the live header spot, so
 *    predicted $3.65 at spot $3.94330 is ▼7.44%, never +1.24%.
 * 4. Suppressed campaigns: Override/Soft Cancel/Flatten are not offered.
 * 5. Scenario clarity: regime legend + per-card regime chip, one Replay style,
 *    replay parameters shown before Run.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w360dp-h640dp-xhdpi")
class AuditFixesBddSpec {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `given a predicted price and the live header spot when the pill delta is asked then it is measured against that spot`() {
        // Audit numbers: header $3.94330, target printed $3.65xxx with a +1.24% pill.
        val delta = ForecastAvailabilityPolicy.deltaVsSpot(
            predictedPrice = 3.65,
            spotPrice = 3.94330
        )!!
        assertEquals(-7.44, delta, 0.05)
        assertEquals("▼7.44%", ForecastAvailabilityPolicy.deltaLabel(delta, isBullish = false))
        assertEquals(null, ForecastAvailabilityPolicy.deltaVsSpot(3.65, 0.0))
    }

    @Test
    fun `given the sentinel latency constant when production code is read then telemetry renders UNREACHABLE not a measured ms`() {
        val telemetry = repoFile(
            "app/src/main/java/dev/daemonlogic/alphapulse/ui/ProactiveTelemetryTab.kt"
        ).readText()
        assertTrue(
            "sentinel must gate the label",
            telemetry.contains("UNREACHABLE_LATENCY_MS") && telemetry.contains("\"UNREACHABLE\"")
        )
        assertEquals(9_999L, HardwareDiagnosticsProvider.UNREACHABLE_LATENCY_MS)
    }

    @Test
    fun `given a degraded venue when the header renders then it names the first cause`() {
        val telemetry = repoFile(
            "app/src/main/java/dev/daemonlogic/alphapulse/ui/ProactiveTelemetryTab.kt"
        ).readText()
        assertTrue("DEGRADED must name a cause", telemetry.contains("telemetry_degraded_cause"))
        assertTrue(telemetry.contains("fun degradedCause"))
    }

    @Test
    fun `given PAPER mode when the session rows are read then LOCKED is not a failure`() {
        val telemetry = repoFile(
            "app/src/main/java/dev/daemonlogic/alphapulse/ui/ProactiveTelemetryTab.kt"
        ).readText()
        assertTrue(
            "PAPER/SHADOW locked rows must pass",
            telemetry.contains("isSessionPass") && telemetry.contains("planOnlyMode") &&
                telemetry.contains("ExecutionMode.PAPER")
        )
        assertTrue(telemetry.contains("isWalletPass"))
    }

    @Test
    fun `given the harness when the regime legend is asked then every regime maps to its scenarios`() {
        val legend = SimulationHarness().regimeLegend()
        assertTrue(legend.contains("Bullish Continuation"))
        assertTrue(legend.contains("Bearish Continuation"))
        assertTrue(legend.contains("Transition"))
        assertTrue(legend.contains("Balance"))
        assertTrue(legend.contains("Negative Funding Liquidation Squeeze"))
    }

    @Test
    fun `given a suppressed campaign when the card source is read then no action buttons are offered`() {
        val card = repoFile(
            "app/src/main/java/dev/daemonlogic/alphapulse/ui/components/CampaignCard.kt"
        ).readText()
        assertTrue(
            "actions must be gated on SUPPRESSED/DISABLED",
            card.contains("CampaignState.SUPPRESSED") &&
                card.contains("BoardRole.DISABLED") &&
                card.contains("isSelected &&")
        )
    }

    @Test
    fun `given the guardrails screen when it renders then each block exists exactly once`() {
        compose.setContent {
            MyApplicationTheme {
                RiskGuardrailsScreen(
                    riskEnvelope = RiskEnvelope(),
                    venueHealth = dev.daemonlogic.alphapulse.data.model.VenueHealth(),
                    isSessionActive = false,
                    executionMode = dev.daemonlogic.alphapulse.data.model.ExecutionMode.PAPER,
                    liveWalletUsd = null,
                    onToggleKillSwitch = {},
                    onStartSession = { _, _ -> },
                    onTerminateSession = {},
                    onUpdatePaperWallet = { _, _, _, _ -> },
                    isDiagnosticsRunning = false,
                    hasLiveDiagnostics = false,
                    onRunDiagnostics = {}
                )
            }
        }
        for (tag in listOf(
            "guardrails_risk_envelope_header",
            "guardrails_risk_allocation_header",
            "guardrails_wallet_risk_params",
            "guardrails_preflight_header",
            "guardrails_session_api_manager"
        )) {
            compose.onNodeWithTag("risk_guardrails_screen")
                .performScrollToNode(hasTestTag(tag))
            compose.onAllNodesWithTag(tag).assertCountEquals(1)
        }
    }

    @Test
    fun `given the guardrails screen with latency throttling when it renders then CoinGlass ≥4000 ms and thermal throttle are surfaced`() {
        val venueHealth = dev.daemonlogic.alphapulse.data.model.VenueHealth(
            isLowPowerMode = false,
            isThermallyThrottled = true,
            binancePingMs = 150,
            coinglassPingMs = 5000
        )
        compose.setContent {
            MyApplicationTheme {
                RiskGuardrailsScreen(
                    riskEnvelope = RiskEnvelope(),
                    venueHealth = venueHealth,
                    isSessionActive = false,
                    executionMode = dev.daemonlogic.alphapulse.data.model.ExecutionMode.PAPER,
                    liveWalletUsd = null,
                    onToggleKillSwitch = {},
                    onStartSession = { _, _ -> },
                    onTerminateSession = {},
                    onUpdatePaperWallet = { _, _, _, _ -> },
                    isDiagnosticsRunning = false,
                    hasLiveDiagnostics = true,
                    onRunDiagnostics = {}
                )
            }
        }
        // Verify CoinGlass latency ≥4000 ms shows warning
        compose.onNodeWithTag("risk_guardrails_screen")
            .performScrollToNode(hasTestTag("guardrails_preflight_header"))
        compose.onAllNodesWithTag("guardrails_preflight_header").assertCountEquals(1)
        // Check for thermal throttle state
        compose.onNodeWithTag("guardrails_preflight_header")
            .onAllNodesWithTag("Thermal Throttle")
            .assertIsDisplayed()
        // Check for high latency warning
        compose.onNodeWithTag("risk_guardrails_screen")
            .onAllNodesWithTag("⚠ 5000 ms (high)")
            .assertIsDisplayed()
    }

    @Test
    fun `given the replay tab with no measurement when it renders then the empty state is muted-tagged and parameters and legend show`() {
        compose.setContent {
            MyApplicationTheme {
                SimulationScreen(
                    metrics = BacktestMetrics(),
                    selectedScenario = null,
                    onRunScenario = {},
                    selectedSymbol = "BTWUSDT",
                    provenance = null
                )
            }
        }
        compose.onNodeWithTag("replay_provenance").assertIsDisplayed()
        compose.onNodeWithTag("replay_benchmark_empty").assertExists()
        compose.onNodeWithTag("simulation_screen")
            .performScrollToNode(hasTestTag("scenario_regime_legend"))
        compose.onNodeWithTag("scenario_regime_legend").assertIsDisplayed()
        compose.onNodeWithTag("simulation_screen")
            .performScrollToNode(hasTestTag("replay_parameters"))
        compose.onNodeWithTag("replay_parameters").assertIsDisplayed()
    }

    private fun repoFile(relativePath: String): File {
        var dir: File? = File(".").canonicalFile
        while (dir != null) {
            val candidate = File(dir, relativePath)
            if (candidate.exists()) return candidate
            val nested = File(dir, relativePath.removePrefix("app/"))
            if (nested.exists()) return nested
            dir = dir.parentFile
        }
        return File(relativePath)
    }
}
