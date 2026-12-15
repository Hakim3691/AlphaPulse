package dev.daemonlogic.alphapulse.engine

import dev.daemonlogic.alphapulse.data.model.CryptoAsset
import dev.daemonlogic.alphapulse.data.model.MarketRegime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * C-70 — the offline seed is a placeholder, never a tradable universe.
 *
 * The Audit tab recorded `SOLUSDT CAMPAIGN STAGED` and `LADDER SLICE FILLED` while the
 * filtered screen did not admit SOLUSDT at all: the campaign engine painted the seed's
 * rows, ran the paper fill loop over them, and the audit tab showed every symbol it ever
 * saw. A coin may only be staged, filled or replayed once the screen admits it, and the
 * ledger view may only show coin rows for the admitted universe while keeping the
 * engine's own portfolio/system rows.
 *
 * Spec Ref: §4, §29, §36, C-70
 */
class TradingAdmissionBddSpec {

    private fun asset(symbol: String) = CryptoAsset(
        symbol = symbol,
        baseAsset = symbol.removeSuffix("USDT"),
        lastPrice = 10.0,
        priceChange24h = 1.0,
        quoteVolume24h = 120_000_000.0,
        orderBookSpreadPct = 0.03,
        fundingRatePct = 0.01,
        predictedFundingPct = 0.01,
        openInterestUsd = 60_000_000.0,
        basisPremiumPct = 0.0,
        atr5m = 0.04,
        atr1h = 0.11,
        atr4h = 0.3,
        regime = MarketRegime.BALANCE,
        tacticalBias = 10,
        strategicBias = -4,
        primaryPainPath = "Range rotation"
    )

    private val seedUniverse = listOf(asset("SOLUSDT"), asset("NEARUSDT"))
    private val admittedUniverse = listOf(asset("SUIUSDT"), asset("RENDERUSDT"))

    @Test
    fun `given the offline seed universe when admission is asked then nothing is admitted`() {
        val admitted = TradingAdmission.admittedSymbols(seedUniverse, universeIsLive = false)

        assertTrue(admitted.isEmpty())
        assertFalse(TradingAdmission.admits("SOLUSDT", seedUniverse, universeIsLive = false))
    }

    @Test
    fun `given a screened universe when admission is asked then exactly its symbols are admitted`() {
        val admitted = TradingAdmission.admittedSymbols(admittedUniverse, universeIsLive = true)

        assertEquals(setOf("SUIUSDT", "RENDERUSDT"), admitted)
        assertTrue(TradingAdmission.admits("SUIUSDT", admittedUniverse, universeIsLive = true))
        assertFalse(TradingAdmission.admits("SOLUSDT", admittedUniverse, universeIsLive = true))
    }

    @Test
    fun `given a seed asset staged while the screen admits other coins then its boards are not tradable`() {
        val boards = listOf("SOLUSDT", "SUIUSDT", "SOLUSDT", "RENDERUSDT")

        val tradable = TradingAdmission.admitting(
            items = boards,
            symbolOf = { it },
            universe = admittedUniverse,
            universeIsLive = true
        )

        assertEquals(listOf("SUIUSDT", "RENDERUSDT"), tradable)
    }

    @Test
    fun `given the offline seed when its boards are filtered then no board survives`() {
        val tradable = TradingAdmission.admitting(
            items = seedUniverse.map { it.symbol },
            symbolOf = { it },
            universe = seedUniverse,
            universeIsLive = false
        )

        assertTrue(tradable.isEmpty())
    }

    @Test
    fun `given a blank symbol when admission is asked then it is never admitted`() {
        assertFalse(TradingAdmission.admits("", admittedUniverse, universeIsLive = true))
        assertFalse(TradingAdmission.admits("  ", admittedUniverse, universeIsLive = true))
    }

    @Test
    fun `given the trade loop when read then paper fills and replays are gated by admission`() {
        val source = dev.daemonlogic.alphapulse.ui.RepoFiles
            .of("app/src/main/java/dev/daemonlogic/alphapulse/ui/MainViewModel.kt")
            .readText()

        assertTrue(
            "The campaign universe must be filtered through TradingAdmission before staging",
            source.contains("TradingAdmission.admitting(")
        )
        assertTrue(
            "The paper fill loop must not fill a symbol the screen has not admitted",
            source.contains("TradingAdmission.admits(") ||
                source.contains("admittedSymbols")
        )
        assertTrue(
            "A replay must refuse a coin that is not in the admitted universe",
            source.contains("REPLAY_SYMBOL_NOT_ADMITTED")
        )
    }
}
