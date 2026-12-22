package dev.daemonlogic.alphapulse.engine

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [33])
class PublicDerivativesDataSourceBddSpec {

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
}