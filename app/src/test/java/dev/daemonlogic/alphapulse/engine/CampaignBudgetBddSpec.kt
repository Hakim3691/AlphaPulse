package dev.daemonlogic.alphapulse.engine

import dev.daemonlogic.alphapulse.data.model.CryptoAsset
import dev.daemonlogic.alphapulse.data.model.MarketRegime
import dev.daemonlogic.alphapulse.data.model.RiskEnvelope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * C-95 — a book is sized by the wallet, and it fits the wallet.
 *
 * The released build printed `$500 / $280 / $0` on the proactive cards while the paper
 * wallet said `Max gross $1`, and every board carried `SUPPRESSED (GUARDRAIL)`: the
 * engine was sizing from its own `1000.0` default, and the risk engine then refused a
 * book that was 350x the configured cap.
 *
 * Spec Ref: §20 Exposure Safety, §36, C-95
 */
class CampaignBudgetBddSpec {

    private fun asset() = CryptoAsset(
        symbol = "SOLUSDT",
        baseAsset = "SOL",
        lastPrice = 100.0,
        priceChange24h = 0.5,
        quoteVolume24h = 120_000_000.0,
        orderBookSpreadPct = 0.04,
        fundingRatePct = 0.01,
        predictedFundingPct = 0.01,
        openInterestUsd = 50_000_000.0,
        basisPremiumPct = 0.02,
        atr5m = 0.4,
        atr1h = 0.9,
        atr4h = 1.8,
        regime = MarketRegime.BALANCE,
        tacticalBias = 0,
        strategicBias = 0,
        primaryPainPath = "NONE"
    )

    @Test
    fun `given a paper wallet when the envelope is read then it is the cap less live gross`() {
        assertEquals(
            1.0,
            CampaignBudget.envelopeFor(
                RiskEnvelope(maxGrossExposureUsd = 1.0, currentGrossExposureUsd = 0.0)
            ),
            1e-9
        )
        assertEquals(
            4_000.0,
            CampaignBudget.envelopeFor(
                RiskEnvelope(maxGrossExposureUsd = 5_000.0, currentGrossExposureUsd = 1_000.0)
            ),
            1e-9
        )
    }

    @Test
    fun `given no cap or an exhausted one when the envelope is read then nothing is allocatable`() {
        assertEquals(
            0.0,
            CampaignBudget.envelopeFor(
                RiskEnvelope(maxGrossExposureUsd = 0.0, currentGrossExposureUsd = 0.0)
            ),
            1e-9
        )
        assertEquals(
            0.0,
            CampaignBudget.envelopeFor(
                RiskEnvelope(maxGrossExposureUsd = 100.0, currentGrossExposureUsd = 100.0)
            ),
            1e-9
        )
        assertEquals(
            0.0,
            CampaignBudget.envelopeFor(
                RiskEnvelope(maxGrossExposureUsd = 100.0, currentGrossExposureUsd = 250.0)
            ),
            1e-9
        )
    }

    @Test
    fun `given a book that over-subscribes the envelope when fitted then the sum fits and nothing is negative`() {
        // Given: the role shares of a bullish book (two primaries alone are 100%).
        val demand = listOf(500.0, 500.0, 280.0, 120.0)

        // When: it is fitted to a one-dollar wallet.
        val fitted = CampaignBudget.fit(demand, 1.0)

        // Then: the book occupies the envelope without exceeding it.
        assertTrue("the book must fit the $1 cap: $fitted", fitted.sum() <= 1.0 + 1e-9)
        assertTrue("no board may be negative: $fitted", fitted.all { it >= 0.0 })
        assertEquals(1.0, fitted.sum(), 1e-9)
    }

    @Test
    fun `given a book inside the envelope when fitted then every budget is preserved`() {
        val budgets = listOf(12.5, 7.0, 0.5)

        assertEquals(budgets, CampaignBudget.fit(budgets, 100.0))
    }

    @Test
    fun `given a zero cap when a book is fitted then every budget is zero`() {
        assertEquals(listOf(0.0, 0.0), CampaignBudget.fit(listOf(500.0, 280.0), 0.0))
    }

    @Test
    fun `given a one dollar wallet when the engine plans a book then no board exceeds the cap and the ladders agree`() {
        // Given: the shipped paper wallet from the report — $1 of gross exposure.
        val envelope = CampaignBudget.envelopeFor(
            RiskEnvelope(maxGrossExposureUsd = 1.0, currentGrossExposureUsd = 0.0)
        )

        // When: the engine plans the book for a coin with synthesised structure.
        val planned = CampaignEngine().planCampaigns(
            asset(),
            StructureEngine().buildLevelMap(asset()),
            emptyList(),
            envelopeUsd = envelope
        )

        // Then: every board fits the wallet, together and individually.
        assertTrue("the book must plan at least one board", planned.isNotEmpty())
        assertTrue(
            "the book must fit the $1 cap: ${planned.map { it.sizeBudgetUsd }}",
            planned.sumOf { it.sizeBudgetUsd } <= 1.0 + 1e-9
        )
        assertTrue(
            "no single board may exceed the cap: ${planned.map { it.sizeBudgetUsd }}",
            planned.all { it.sizeBudgetUsd in 0.0..1.0 }
        )
        // C-95: the ladder is the exposure the board claims — no hidden 5x notional.
        planned.filter { it.sizeBudgetUsd > 0.0 }.forEach { board ->
            val notional = board.entryLadder.sumOf { it.notionalUsd }
            assertTrue(
                "${board.id} stages $notional against a ${board.sizeBudgetUsd} budget",
                notional <= board.sizeBudgetUsd + 0.01
            )
        }
    }

    @Test
    fun `given a sub-ten-dollar budget when it is labelled then it prints cents instead of a misleading zero`() {
        assertEquals("$0.36", CampaignBudget.label(0.36))
        assertEquals("$0.09", CampaignBudget.label(0.085))
        assertEquals("$12", CampaignBudget.label(12.4))
        assertEquals("$0", CampaignBudget.label(0.0))
    }
}
