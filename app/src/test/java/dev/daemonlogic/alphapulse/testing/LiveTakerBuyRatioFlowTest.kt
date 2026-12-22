package dev.daemonlogic.alphapulse.testing

import dev.daemonlogic.alphapulse.data.model.CryptoAsset
import dev.daemonlogic.alphapulse.data.model.EvidenceFrame
import dev.daemonlogic.alphapulse.engine.LiveMarketDataProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Verifies live aggTrade taker-buy ratio flows into EvidenceFrame. */
class LiveTakerBuyRatioFlowTest {

    @Test
    fun `takerBuyRatio from live aggTrade stream updates EvidenceFrame`() {
        val provider = LiveMarketDataProvider()
        val asset = CryptoAsset(
            symbol = "BTCUSDT",
            baseAsset = "BTC",
            quoteAsset = "USDT",
            lastPrice = 50000.0,
            priceChange24h = 0.0,
            quoteVolume24h = 1_000_000_000.0,
            orderBookSpreadPct = 0.02,
            fundingRatePct = 0.0001,
            predictedFundingPct = 0.0001,
            openInterestUsd = 1_000_000_000.0,
            basisPremiumPct = 0.0,
            atr5m = 0.1,
            atr1h = 0.2,
            atr4h = 0.4,
            regime = dev.daemonlogic.alphapulse.data.model.MarketRegime.BALANCE,
            tacticalBias = 0,
            strategicBias = 0,
            primaryPainPath = "",
            liquidationContext = dev.daemonlogic.alphapulse.data.model.LiquidationContext.EMPTY
        )

        // Simulate live taker-buy ratio from aggTrade WebSocket
        val frame = provider.buildEvidenceFrame(asset, takerBuyRatio = 0.55)

        // Frame must use the provided takerBuyRatio, not fallback to neutral
        assertEquals("takerBuyRatio must match", 0.55, frame.takerBuyRatio, 1e-9)

        // rollingVolumeDeltaPct must be populated (not placeholder --)
        assertTrue("rollingVolumeDeltaPct must be populated when taker data present",
            frame.rollingVolumeDeltaPct != -999.0)

        // Δ Vol is no longer substituted from the taker-buy ratio; it stays unavailable.
        assertTrue("rollingVolumeDeltaPct must not be fabricated from taker ratio",
            !frame.isAvailable(dev.daemonlogic.alphapulse.engine.LiveEvidence.FIELD_ROLLING_VOLUME_DELTA))
    }

    @Test
    fun `prioritisesTakerBuyRatioOverAsset`() {
        val provider = LiveMarketDataProvider()
        // Asset with takerBuyRatio = 0.80 from REST ticker, created with ratio from the start
        val asset = CryptoAsset(
            symbol = "ETHUSDT",
            baseAsset = "ETH",
            quoteAsset = "USDT",
            lastPrice = 3000.0,
            priceChange24h = 0.0,
            quoteVolume24h = 500_000_000.0,
            orderBookSpreadPct = 0.02,
            fundingRatePct = 0.0001,
            predictedFundingPct = 0.0001,
            openInterestUsd = 500_000_000.0,
            basisPremiumPct = 0.0,
            atr5m = 0.1,
            atr1h = 0.2,
            atr4h = 0.4,
            regime = dev.daemonlogic.alphapulse.data.model.MarketRegime.BALANCE,
            tacticalBias = 0,
            strategicBias = 0,
            primaryPainPath = "",
            takerBuyRatio = 0.80,
            liquidationContext = dev.daemonlogic.alphapulse.data.model.LiquidationContext.EMPTY
        )

        // Pass takerBuyRatio = 0.55 from live aggTrade stream (must win over asset's 0.80)
        val frame = provider.buildEvidenceFrame(asset, takerBuyRatio = 0.55)

        // Provided takerBuyRatio must win over asset.takerBuyRatio
        assertEquals("provided takerBuyRatio must take priority", 0.55, frame.takerBuyRatio, 1e-9)
    }

    @Test
    fun `fallbackToNeutralWhenNoTakerDataAvailable`() {
        val provider = LiveMarketDataProvider()
        // Asset without takerBuyRatio (default 0.0)
        val asset = CryptoAsset(
            symbol = "ADAUSDT",
            baseAsset = "ADA",
            quoteAsset = "USDT",
            lastPrice = 0.5,
            priceChange24h = 0.0,
            quoteVolume24h = 1_000_000.0,
            orderBookSpreadPct = 0.02,
            fundingRatePct = 0.0001,
            predictedFundingPct = 0.0001,
            openInterestUsd = 10_000_000.0,
            basisPremiumPct = 0.0,
            atr5m = 0.1,
            atr1h = 0.2,
            atr4h = 0.4,
            regime = dev.daemonlogic.alphapulse.data.model.MarketRegime.BALANCE,
            tacticalBias = 0,
            strategicBias = 0,
            primaryPainPath = "",
            liquidationContext = dev.daemonlogic.alphapulse.data.model.LiquidationContext.EMPTY
        )

        val frame = provider.buildEvidenceFrame(asset)

        // Must fall back to neutral 0.5
        assertEquals("fallback to neutral taker ratio", 0.5, frame.takerBuyRatio, 0.0)
    }
}