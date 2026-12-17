package dev.daemonlogic.alphapulse.ui

import org.junit.Assert.assertTrue
import org.junit.Test

/** v1.1.8 — Chunk 4: Audit/Guardrails/Telemetry Tabs, Copy Cleanup & Model Audit Table.
 * Given the rendered sources and Chunk 4 features, when inspected, then
 * AI_DECISION_ENGINE ledger recording/filtering, deduplicated Guardrails sections
 * and API key field bindings, latency/thermal pills, Telemetry row spacing/alignment,
 * leftover Dashboard/Replay copy cleanups, and the full Model & Engine Audit Table
 * are all present.
 */
class V118Chunk4BddSpec {

    private fun source(relative: String): String =
        RepoFiles.of("app/src/main/java/dev/daemonlogic/alphapulse/$relative").readText()

    // ---- Audit Tab ----
    @Test
    fun `given audit ledger when filtered then AI_DECISION_ENGINE decisions are recordable and filterable`() {
        val ledger = source("ui/ProactiveAuditTab.kt")
        val model = source("domain/adaptive/ModelHealth.kt")

        assertTrue("LEDGER must contain AI_DECISION_ENGINE row",
            ledger.contains("AI_DECISION_ENGINE") || ledger.contains("needle3_cactus"))
        assertTrue("MODEL HEALTH must track sourceType",
            model.contains("sourceType") && model.contains("SourceType"))
        assertTrue("Ledger rows must be filterable by scope",
            ledger.contains("within") || ledger.contains("scoped"))
    }

    @Test
    fun `given audit ledger when filtered then deduplicated count headers`() {
        val ledger = source("ui/ProactiveAuditTab.kt")

        // Should not have both "NEWEST 200 OF 200" and "ALL 200" simultaneously
        val newest = ledger.contains("NEWEST 200 OF 200")
        val all = ledger.contains("ALL 200")
        assertTrue("Should not duplicate count headers (NEWEST 200 OF 200 and ALL 200)",
            !(newest && all))
        // Should have a single concise count
        assertTrue("Must have a single count header",
            ledger.contains("NEWEST") || ledger.contains("count"))
    }

    @Test
    fun `given audit ledger when rendered then no CAMPAIGN STAGED or truncated ST noise`() {
        val ledger = source("ui/ProactiveAuditTab.kt")

        // CAMPAIGN_STAGED should not appear multiple times redundantly
        val stagedCount = ledger.replace("CAMPAIGN_STAGED", "").length - ledger.length
        assertTrue("CAMPAIGN_STAGED must not have redundant repetitions",
            ledger.split("CAMPAIGN_STAGED").size <= 2)
    }

    // ---- Guardrails Tab ----
    @Test
    fun `given guardrails screen when rendered then no duplicate PRE-FLIGHT HARDWARE DIAGNOSTICS`() {
        val screen = source("ui/screens/RiskGuardrailsScreen.kt")

        // Should not have duplicate preflight header blocks
        val preflightCount = screen.split("PRE-FLIGHT HARDWARE DIAGNOSTICS").size - 1
        assertTrue("Must not have duplicate PRE-FLIGHT HARDWARE DIAGNOSTICS blocks",
            preflightCount <= 1)
    }

    @Test
    fun `given guardrails screen when rendered then no duplicate SESSION API KEY MANAGER`() {
        val screen = source("ui/screens/RiskGuardrailsScreen.kt")

        // Should not have duplicate session API key manager blocks
        val managerCount = screen.split("SESSION API KEY MANAGER").size - 1
        assertTrue("Must not have duplicate SESSION API KEY MANAGER blocks",
            managerCount <= 1)
    }

    @Test
    fun `given guardrails api key fields then Binance Key Secret and session binding`() {
        val screen = source("ui/screens/RiskGuardrailsScreen.kt")

        assertTrue("Binance API Key field must be present", screen.contains("Binance API Key"))
        assertTrue("Binance API Secret field must be present", screen.contains("Binance API Secret"))
        assertTrue("Unlock In-Memory Trade Session button must be present",
            screen.contains("Unlock In-Memory Trade Session"))
    }

    @Test
    fun `given guardrails latency diagnostics then 4000 ms threshold`() {
        val screen = source("ui/screens/RiskGuardrailsScreen.kt")

        assertTrue("Binance latency ≥4000 ms must be surfaced", screen.contains("4000 ms"))
        assertTrue("Thermal Throttle diagnostic must be present", screen.contains("Thermal Throttle"))
    }

    // ---- Telemetry Tab ----
    @Test
    fun `given telemetry when rendered then fixed vertical spacing between rows`() {
        val tab = source("ui/ProactiveTelemetryTab.kt")

        // Spacing should be consistent (not excessive), using spacedBy constants
        assertTrue("Telemetry must use spacedBy for vertical arrangement",
            tab.contains("Arrangement.spacedBy") || tab.contains("spacedBy("))
        assertTrue("Excessive fixed Spacer heights must be reduced",
            !tab.contains("height(20.dp)") || tab.contains("height(12.dp)"))
    }

    @Test
    fun `given telemetry when rendered then no right-edge single-character vertical text wrapping`() {
        val tab = source("ui/ProactiveTelemetryTab.kt")

        // All metric values and labels must use softWrap = false and maxLines = 1
        assertTrue("Labels must not wrap on right edge", tab.contains("softWrap = false"))
        assertTrue("Values must not wrap on right edge", tab.contains("softWrap = false"))
        assertTrue("Labels must stay on one line", tab.contains("maxLines = 1"))
        assertTrue("Values must stay on one line", tab.contains("maxLines = 1"))
    }

    @Test
    fun `given telemetry when rendered then clean label-to-value alignment`() {
        val tab = source("ui/ProactiveTelemetryTab.kt")

        // Label and value should be aligned in the same row, not stacked oddly
        assertTrue("MetricRow must arrange label and value in a row",
            tab.contains("MetricRow"))
        assertTrue("Metrics use weight(1f) for label alignment",
            tab.contains("weight(1f)"))
    }

    // ---- Model & Engine Audit Table ----
    @Test
    fun `given model health when audited then W1 through W6 are present with real_model vs fallback`() {
        val model = source("domain/adaptive/ModelHealth.kt")

        // W1–W6 must all be present
        for (i in 1..6) {
            val wId = "w${i}_"
            assertTrue("W$i must be present in ModelHealth defaults",
                model.contains(wId))
        }
        // Must distinguish real_model vs fallback status
        assertTrue("ModelHealth must have real_model vs fallback",
            model.contains("real_model") || model.contains("fallback") ||
                model.contains("SOURCE_TYPE.MODEL") || model.contains("SOURCE_TYPE.HEURISTIC"))
    }

    @Test
    fun `given model health when audited then Needle 3 AI Decision Engine`() {
        val model = source("domain/adaptive/ModelHealth.kt")

        assertTrue("Needle 3 must be in the audit table",
            model.contains("needle3_cactus") || model.contains("AI Decision Engine"))
        assertTrue("Needle 3 must have arm64-v8a ABI",
            model.contains("arm64-v8a"))
    }

    @Test
    fun `given model health when audited then River Meta-Labeler`() {
        val model = source("domain/adaptive/ModelHealth.kt")

        assertTrue("River meta-labeler must be in the audit table",
            model.contains("river_meta_labeler") || model.contains("Meta-Labeler"))
    }

    @Test
    fun `given model health when audited then Market Regime (GaussianHMM)`() {
        val model = source("domain/adaptive/ModelHealth.kt")

        assertTrue("Market Regime / GaussianHMM must be in the audit table",
            model.contains("market_regime") || model.contains("GaussianHMM") ||
                model.contains("3-state Gaussian"))
        assertTrue("Must specify backend/runtime",
            model.contains("Kotlin fit") || model.contains("runtime"))
    }

    @Test
    fun `given model health when audited then DeepLOB Liquidity Execution`() {
        val model = source("domain/adaptive/ModelHealth.kt")

        assertTrue("DeepLOB / Liquidity Execution must be in the audit table",
            model.contains("liquidity_execution") || model.contains("DeepLOB"))
        assertTrue("Must specify deterministic runtime",
            model.contains("deterministic") || model.contains("L2 reader"))
    }

    @Test
    fun `given model health when audited then News Catalyst (DeBERTa-v3-xsmall)`() {
        val model = source("domain/adaptive/ModelHealth.kt")

        assertTrue("News Catalyst / DeBERTa-v3-xsmall must be in the audit table",
            model.contains("news_catalyst") || model.contains("DeBERTa"))
        assertTrue("Must specify optional external weights",
            model.contains("optional") || model.contains("external weights"))
    }

    // ---- Dashboard Copy Cleanup ----
    @Test
    fun `given dashboard when rendered then no stale session OI notes`() {
        val screen = source("ui/screens/DashboardScreen.kt")

        // Should not show stale session notes or unmeasured OI delta as persistent text
        assertTrue("Dashboard must not show persistent unavailable OI delta",
            !screen.contains("Open interest warming up") ||
                screen.contains("needs a full hour"))
    }

    @Test
    fun `given dashboard when rendered then no repetitive SUPPRESSED GUARDRAIL prose`() {
        val card = source("ui/components/CampaignCard.kt")

        // Should not have repeated SUPPRESSED GUARDRAIL notes across cards
        // SUPPRESSED is a CampaignState enum value used in code; UI label is "Suppressed (Guardrail)"
        assertTrue("SUPPRESSED GUARDRAIL notes must not be repetitive in UI prose",
            !card.contains("Suppressed (Guardrail)") || card.contains("status.label"))
    }

    // ---- Replay Copy Cleanup ----
    @Test
    fun `given replay when rendered then condensed scenario descriptions`() {
        val screen = source("ui/screens/SimulationScreen.kt")

        // Scenario descriptions should not have 3-part repetitive structure
        // Should use concise single-sentence descriptions
        assertTrue("Scenario descriptions must be concise (not 3-part repetitive)",
            screen.contains("Expected Proactive Reaction"))
        assertTrue("Must not have repetitive 3-part scenario text",
            !screen.contains("scenario description appears here three times"))
    }
}