package dev.daemonlogic.alphapulse.engine

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [33])
class PublicDerivativesDataSourceBddSpec {

    @After
    fun tearDown() {
        PublicDerivativesDataSource.resetSeams()
    }

    @Test
    fun `given CryptoJargonShadowAdapter when asked supported endpoints then empty`() {
        assertTrue(CryptoJargonShadowAdapter.supportedEndpoints().isEmpty())
        assertFalse(CryptoJargonShadowAdapter.canShadow("funding"))
    }

    @Test
    fun `given unsupported endpoint when reason requested then NO_FALLBACK_ENDPOINT`() {
        assertEquals(
            CryptoJargonShadowAdapter.NO_FALLBACK_ENDPOINT,
            CryptoJargonShadowAdapter.unsupportedReason("openInterestHist")
        )
    }

    @Test
    fun `given shadow funding when called then null (no network)`() = runBlocking {
        assertEquals(null, CryptoJargonShadowAdapter.shadowFunding("BTCUSDT"))
    }

    @Test
    fun `given provenance enum when checked then includes all four sources`() {
        assertEquals(4, DerivativesSource.values().size)
        assertTrue(DerivativesSource.values().contains(DerivativesSource.BINANCE_REST))
        assertTrue(DerivativesSource.values().contains(DerivativesSource.CRYPTO_JARGON_SHADOW))
        assertTrue(DerivativesSource.values().contains(DerivativesSource.CACHE))
        assertTrue(DerivativesSource.values().contains(DerivativesSource.UNAVAILABLE))
    }

    @Test
    fun `given taker buy unavailable provenance when read then source is UNAVAILABLE`() {
        assertEquals(
            DerivativesSource.UNAVAILABLE,
            PublicDerivativesDataSource.takerBuyUnavailableProvenance().source
        )
    }

    @Test
    fun `given Binance primary success when fetchFunding called then provenance is BINANCE_REST`() = runBlocking {
        PublicDerivativesDataSource.binanceFundingFetcher = { 0.0123 }
        PublicDerivativesDataSource.shadowFundingFetcher = { null }
        val field = PublicDerivativesDataSource.fetchFunding("BTCUSDT")
        assertEquals(DerivativesSource.BINANCE_REST, field.provenance.source)
        assertEquals(0.0123, field.value!!, 1e-12)
        assertFalse(field.provenance.isShadowFallback)
    }

    @Test
    fun `given a legitimate zero funding when Binance returns 0_0 then it is preserved as present`() = runBlocking {
        PublicDerivativesDataSource.binanceFundingFetcher = { 0.0 }
        PublicDerivativesDataSource.shadowFundingFetcher = { null }
        val field = PublicDerivativesDataSource.fetchFunding("BTCUSDT")
        assertEquals(DerivativesSource.BINANCE_REST, field.provenance.source)
        assertEquals(0.0, field.value!!, 1e-12)
    }

    @Test
    fun `given Binance degradation when fetchFunding called then Crypto Jargon shadow is attempted`() = runBlocking {
        PublicDerivativesDataSource.binanceFundingFetcher = { null }
        PublicDerivativesDataSource.shadowFundingFetcher = { 0.05 }
        val field = PublicDerivativesDataSource.fetchFunding("BTCUSDT")
        assertEquals(DerivativesSource.CRYPTO_JARGON_SHADOW, field.provenance.source)
        assertTrue(field.provenance.isShadowFallback)
        assertEquals(0.05, field.value!!, 1e-12)
    }

    @Test
    fun `given Binance and shadow both unavailable when fetchFunding called then UNAVAILABLE`() = runBlocking {
        PublicDerivativesDataSource.binanceFundingFetcher = { null }
        PublicDerivativesDataSource.shadowFundingFetcher = { null }
        val field = PublicDerivativesDataSource.fetchFunding("BTCUSDT")
        assertEquals(DerivativesSource.UNAVAILABLE, field.provenance.source)
        assertNull(field.value)
    }

    @Test
    fun `given shadow returns a divergent value on success probe when recorded then divergence is logged`() = runBlocking {
        PublicDerivativesDataSource.binanceFundingFetcher = { 0.01 }
        PublicDerivativesDataSource.shadowFundingFetcher = { 0.09 }
        PublicDerivativesDataSource.clearShadowDivergences()
        PublicDerivativesDataSource.fetchFunding("BTCUSDT")
        assertEquals(1, PublicDerivativesDataSource.shadowDivergences.size)
        assertEquals("FUNDING", PublicDerivativesDataSource.shadowDivergences.first().field)
    }

    @Test
    fun `given LiveEvidence assemble when funding unavailable then fundingSource UNAVAILABLE`() {
        val frame = LiveEvidence.assemble(
            asset = dev.daemonlogic.alphapulse.data.model.CryptoAsset(
                symbol = "SOLUSDT", baseAsset = "SOL", lastPrice = 100.0,
                priceChange24h = 1.0, quoteVolume24h = 1e9, orderBookSpreadPct = 0.02,
                fundingRatePct = 0.0, predictedFundingPct = 0.0, openInterestUsd = 1e6,
                basisPremiumPct = 0.0, atr5m = 0.1, atr1h = 0.2, atr4h = 0.4,
                regime = dev.daemonlogic.alphapulse.data.model.MarketRegime.BALANCE,
                tacticalBias = 10, strategicBias = 10, primaryPainPath = "",
                liquidationContext = dev.daemonlogic.alphapulse.data.model.LiquidationContext.EMPTY
            ),
            samples = emptyList(),
            nowMs = 1_700_000_000_000L
        )
        assertEquals("UNAVAILABLE", frame.fundingSource)
        assertTrue(frame.sourceProvenance.isEmpty() || frame.sourceProvenance is Map<*, *>)
    }
}