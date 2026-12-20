package dev.daemonlogic.alphapulse.domain.screener

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SHOW ALL — the full active universe is kept apart from the quant-screened subset.
 *
 * Given the venue's 24h tickers and trading statuses, when the active universe is built,
 * then only TRADING USDT pairs above the volume floor are kept, quant metrics stay zero,
 * and coins the quant screen later rejects are still present for ALL ACTIVE.
 */
class ActiveUniverseBddSpec {

    private fun ticker(
        symbol: String,
        price: Double,
        quoteVolume: Double,
        changePct: Double = 0.0
    ) = ActiveUniverse.Ticker(
        symbol = symbol,
        lastPrice = price,
        highPrice = price * 1.05,
        lowPrice = price * 0.95,
        openPrice = price,
        quoteVolume = quoteVolume,
        priceChangePercent = changePct
    )

    @Test
    fun `given tickers and venue statuses when the active universe is built then active TRADING USDT pairs above the volume floor remain`() {
        val tickers = listOf(
            ticker("BRUSDT", 0.35240, 2_000_000.0, 1.2),
            ticker("BTWUSDT", 3.59080, 5_000_000.0, -0.4),
            ticker("BCHUSDT", 420.0, 9_000_000.0, 2.5),
            ticker("DEADUSDT", 1.0, 8_000_000.0), // venue status BREAK
            ticker("ETHBTC", 0.05, 10_000_000.0), // wrong quote asset
            ticker("DUSTUSDT", 0.01, 500_000.0) // under the active volume floor
        )
        val statuses = mapOf(
            "BRUSDT" to "TRADING",
            "BTWUSDT" to "TRADING",
            "BCHUSDT" to "TRADING",
            "DEADUSDT" to "BREAK",
            "ETHBTC" to "TRADING",
            "DUSTUSDT" to "TRADING"
        )

        val coins = ActiveUniverse.fromTickers(tickers, statuses)

        assertEquals(listOf("BRUSDT", "BTWUSDT", "BCHUSDT"), coins.map { it.symbol })
        assertEquals(420.0, coins.last().lastPrice, 0.0)
        assertEquals(9_000_000.0, coins.last().volume, 0.0)
        assertTrue("active-only coins must not pretend to be quant-screened", coins.all { it.calmarRatio == 0.0 && it.sharpeRatio == 0.0 })
    }

    @Test
    fun `given the same negative Calmar and Sharpe when the full active universe is read then BCH and BNB stay available`() {
        val tickers = listOf(
            ticker("BRUSDT", 0.35240, 2_000_000.0),
            ticker("BTWUSDT", 3.59080, 5_000_000.0),
            ticker("BCHUSDT", 420.0, 9_000_000.0),
            ticker("BNBUSDT", 610.0, 12_000_000.0)
        )

        val active = ActiveUniverse.fromTickers(tickers, statuses = null)
        val screened = active.filter { it.calmarRatio > 0.0 && it.sharpeRatio > 0.0 }

        assertEquals(4, active.size)
        assertTrue("the quant screen rejects every fixture row", screened.isEmpty())
        assertEquals(
            listOf("BCHUSDT", "BNBUSDT"),
            active.map { it.symbol }.filter { it != "BRUSDT" && it != "BTWUSDT" }
        )
    }
}
