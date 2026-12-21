package dev.daemonlogic.alphapulse.engine

import dev.daemonlogic.alphapulse.data.model.CryptoAsset
import dev.daemonlogic.alphapulse.data.model.LiquidationContext
import dev.daemonlogic.alphapulse.data.model.MarketRegime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * C-74 — live evidence is measured, or it says it could not be.
 *
 * The released build printed `OI Δ 1H 63351016.51%` and a `TAKER BUY 54%` that no feed
 * had observed: `FeatureEngine` filled them from `Random` and treated an absolute USD
 * open interest as a percentage. Because those numbers feed the invalidation engines, a
 * fabricated one can cancel a sound board. These scenarios pin the measured path.
 *
 * Spec Ref: §25 Monitoring Loop, §27 Invalidation, C-74
 */
class LiveEvidenceBddSpec {

    private val now = 1_700_000_000_000L

    private fun asset(oi: Double = 1_000_000.0) = CryptoAsset(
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
    fun `given an hour of real open interest samples when the delta is computed then it is the measured change`() {
        val samples = listOf(
            OiSample(now - LiveEvidence.OI_WINDOW_MS, 1_000_000.0),
            OiSample(now - 30 * 60_000L, 1_020_000.0),
            OiSample(now, 1_100_000.0)
        )

        assertEquals(10.0, LiveEvidence.oiDelta1hPct(samples, now)!!, 1e-9)
    }

    @Test
    fun `given only a few minutes of samples when the delta is computed then it is withheld instead of guessed`() {
        val samples = listOf(
            OiSample(now - 5 * 60_000L, 1_000_000.0),
            OiSample(now, 1_010_000.0)
        )

        assertNull(LiveEvidence.oiDelta1hPct(samples, now))
    }

    @Test
    fun `given a stale newest sample when the delta is computed then it is withheld`() {
        val samples = listOf(
            OiSample(now - LiveEvidence.OI_WINDOW_MS, 1_000_000.0),
            OiSample(now - 30 * 60_000L, 1_010_000.0)
        )

        assertNull(LiveEvidence.oiDelta1hPct(samples, now))
    }

    @Test
    fun `given an implausible jump when the delta is computed then it is withheld rather than cancelling a board`() {
        val samples = listOf(
            OiSample(now - LiveEvidence.OI_WINDOW_MS, 1.0),
            OiSample(now, 1_000_000.0)
        )

        assertNull(LiveEvidence.oiDelta1hPct(samples, now))
    }

    @Test
    fun `given a live frame when the feed never measured taker share then the frame marks it unavailable`() {
        val frame = LiveEvidence.assemble(asset(), emptyList(), now)

        assertTrue(frame.isAvailable(LiveEvidence.FIELD_OI_1H).not())
        assertTrue(frame.isAvailable(LiveEvidence.FIELD_TAKER).not())
        assertTrue(frame.isAvailable(LiveEvidence.FIELD_BASIS).not())
        assertEquals(LiveEvidence.NEUTRAL_TAKER_RATIO, frame.takerBuyRatio, 0.0)
    }

    @Test
    fun `given a measured open interest window when the frame is assembled then the oi reading is the measured delta`() {
        val samples = listOf(
            OiSample(now - LiveEvidence.OI_WINDOW_MS, 2_000_000.0),
            OiSample(now, 1_900_000.0)
        )

        val frame = LiveEvidence.assemble(asset(), samples, now)

        assertTrue(frame.isAvailable(LiveEvidence.FIELD_OI_1H))
        assertEquals(-5.0, frame.oiDelta1hPct, 1e-9)
        assertFalse(frame.recentImpulseQuality.contains("Random"))
    }

    @Test
    fun `given a missing funding feed when the frame is assembled then funding is marked unavailable`() {
        val noFundingAsset = asset().copy(fundingRatePct = 0.0)
        val frame = LiveEvidence.assemble(noFundingAsset, emptyList(), now)

        assertFalse(frame.isAvailable(LiveEvidence.FIELD_FUNDING))
        assertEquals(0.0, frame.fundingRateChangePct, 1e-9)
    }

    @Test
    fun `given a non-finite funding value when the frame is assembled then funding is marked unavailable`() {
        val badFundingAsset = asset().copy(fundingRatePct = Double.NaN)
        val frame = LiveEvidence.assemble(badFundingAsset, emptyList(), now)

        assertFalse(frame.isAvailable(LiveEvidence.FIELD_FUNDING))
    }

    @Test
    fun `given a real funding rate when the frame is assembled then funding is available`() {
        val frame = LiveEvidence.assemble(asset(), emptyList(), now)

        assertTrue(frame.isAvailable(LiveEvidence.FIELD_FUNDING))
    }

    @Test
    fun `given live aggTrade taker-buy data when buildEvidenceFrame runs then delta vol is populated not --`() {
        val provider = LiveMarketDataProvider()
        val frame = provider.buildEvidenceFrame(asset(), takerBuyRatio = 0.55)

        assertEquals(0.55, frame.takerBuyRatio, 1e-9)
        assertTrue(frame.rollingVolumeDeltaPct > -10.0)
        assertTrue("Δ Vol must not be placeholder -- when taker data present", frame.rollingVolumeDeltaPct != -999.0)
    }
}
