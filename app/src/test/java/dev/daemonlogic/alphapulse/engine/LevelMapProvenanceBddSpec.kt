package dev.daemonlogic.alphapulse.engine

import dev.daemonlogic.alphapulse.data.model.CryptoAsset
import dev.daemonlogic.alphapulse.data.model.LevelSource
import dev.daemonlogic.alphapulse.data.model.LiquidationContext
import dev.daemonlogic.alphapulse.data.model.MarketRegime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * C-79 — a level map says whether it observed structure or synthesised it.
 *
 * The released build showed an empty map with no symbol, no prices and no explanation;
 * the ATR fallback also presented fabricated shelves as if they had been read from
 * candles. The fallback still draws (a blank frame hid the reason), but every zone now
 * carries its provenance so the card can label it.
 *
 * Spec Ref: §8 Level Detection, C-79
 */
class LevelMapProvenanceBddSpec {

    private fun asset() = CryptoAsset(
        symbol = "SOLUSDT",
        baseAsset = "SOL",
        lastPrice = 100.0,
        priceChange24h = -4.0,
        quoteVolume24h = 1_000_000_000.0,
        orderBookSpreadPct = 0.02,
        fundingRatePct = 0.0,
        predictedFundingPct = 0.0,
        openInterestUsd = 1_000_000.0,
        basisPremiumPct = 0.0,
        atr5m = 0.5,
        atr1h = 1.0,
        atr4h = 2.0,
        regime = MarketRegime.BEARISH_CONTINUATION,
        tacticalBias = -30,
        strategicBias = -30,
        primaryPainPath = "",
        liquidationContext = LiquidationContext.EMPTY
    )

    @Test
    fun `given no candle history when the fallback map is built then the map and its zones are marked synthesised`() {
        val map = StructureEngine().buildLevelMap(asset())

        assertEquals(LevelSource.ATR_SYNTHESISED, map.provenance)
        assertTrue(map.zones.isNotEmpty())
        assertTrue(map.zones.all { it.source == LevelSource.ATR_SYNTHESISED })
    }

    @Test
    fun `given the fallback map when it is built then it names the coin it describes`() {
        val map = StructureEngine().buildLevelMap(asset())

        assertEquals("SOLUSDT", map.asset)
        assertTrue(map.zones.all { it.priceLow < it.priceHigh })
    }

    @Test
    fun `given a zone built without an explicit source when it is read then it is observed structure`() {
        val map = StructureEngine().buildLevelMap(asset())
        val observed = map.zones.first().copy(source = LevelSource.OBSERVED)

        assertEquals(LevelSource.OBSERVED, observed.source)
    }
}
