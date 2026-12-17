package dev.daemonlogic.alphapulse.domain.adaptive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.1.3 active-coin news ticker: RSS parsing, symbol relevance and aggTrade whale detection.
 */
class NewsTickerBddSpec {

    private val rss = """
        <rss><channel>
          <item><title><![CDATA[Bitcoin ETF inflows hit record high]]></title><link>https://example.com/btc</link></item>
          <item><title>Ethereum upgrade goes live on mainnet</title><link>https://example.com/eth</link></item>
          <item><title>Fed holds rates steady amid inflation debate</title><link>https://example.com/macro</link></item>
        </channel></rss>
    """.trimIndent()

    @Test
    fun `given an RSS feed when parsed then titles are cleaned and CDATA is unwrapped`() {
        val headlines = NewsTickerEngine.parseRss(rss, "CoinDesk")

        assertEquals(3, headlines.size)
        assertEquals("Bitcoin ETF inflows hit record high", headlines.first().title)
        assertEquals("CoinDesk", headlines.first().source)
    }

    @Test
    fun `given parsed headlines when filtered for the active symbol then only the coin and macro terms remain`() {
        val headlines = NewsTickerEngine.parseRss(rss, "CoinDesk")

        val eth = NewsTickerEngine.headlinesForSymbol(headlines, "ETHUSDT")
        val sol = NewsTickerEngine.headlinesForSymbol(headlines, "SOLUSDT")

        assertTrue(eth.any { it.title.contains("Ethereum") })
        assertTrue("Macro headlines are active for every coin", eth.any { it.title.contains("Fed") })
        assertFalse("A coin that is not named in a non-macro headline must not receive it",
            sol.any { it.title.contains("Ethereum") })
        assertTrue("Market-wide headlines are active for every coin", sol.any { it.title.contains("Fed") })
    }

    @Test
    fun `given the aggTrade tape when parsed then only trades above the whale threshold are kept and side is derived from maker flag`() {
        val json = """
            [
              {"p":"60000.0","q":"10.0","m":false},
              {"p":"60000.0","q":"1.0","m":true},
              {"p":"60000.0","q":"5.0","m":true}
            ]
        """.trimIndent()

        val whales = NewsTickerEngine.parseAggTradeWhales(json, "BTCUSDT", thresholdUsd = 300_000.0)

        assertEquals(2, whales.size)
        assertTrue(whales.first().isBuy)
        assertFalse(whales[1].isBuy)
        assertEquals(600_000.0, whales.first().notionalUsd, 1e-9)
    }

    @Test
    fun `given headlines and a whale print when the ticker text is built then both appear on one line`() {
        val text = NewsTickerEngine.tickerText(
            headlines = listOf(NewsHeadline("Bitcoin ETF inflows hit record high", "CoinDesk")),
            whales = listOf(WhaleTrade("BTCUSDT", 600_000.0, 60_000.0, 10.0, isBuy = true)),
            symbol = "BTCUSDT"
        )

        assertTrue(text.contains("WHALE BTC BUY"))
        assertTrue(text.contains("CoinDesk: Bitcoin ETF inflows hit record high"))
    }

    @Test
    fun `given no headlines and no whale prints when the ticker text is built then it is blank`() {
        assertEquals("", NewsTickerEngine.tickerText(emptyList(), emptyList()))
    }

    @Test
    fun `given a Binance Square payload when parsed then titles are tagged SQUARE and malformed input is silent`() {
        val json = """{"items":[{"title":"Whale moves 50,000 BTC to exchange"},{"title":"Bitcoin ETF sees record inflow"}]}"""
        val headlines = NewsTickerEngine.parseSquareNews(json)

        assertEquals(2, headlines.size)
        assertTrue(headlines.all { it.source == "SQUARE" })
        assertTrue(headlines.first().title.contains("Whale"))
        assertTrue("A JS-blocked page must not throw or invent headlines",
            NewsTickerEngine.parseSquareNews("<html><body>enable js</body></html>").isEmpty())
        assertTrue(NewsTickerEngine.parseSquareNews("").isEmpty())
    }

    @Test
    fun `given a macro-only headline when filtered for a coin then it is tagged MARKET and boosted terms sort first`() {
        val headlines = listOf(
            NewsHeadline("Fed holds rates steady", "CoinDesk"),
            NewsHeadline("BTC whale accumulation hits record ETF inflow", "Cointelegraph"),
            NewsHeadline("Ethereum staking update", "The Block")
        )

        val btc = NewsTickerEngine.headlinesForSymbol(headlines, "BTCUSDT")

        assertTrue(btc.first().title.contains("whale"))
        assertTrue(btc.any { it.title.contains("Fed") && it.source == "MARKET" })
        assertTrue("Direct coin news keeps its real source", btc.any { it.source == "Cointelegraph" })
    }

    @Test
    fun `given a tape with one sudden print when whale detection runs then the z-score catches it even below the fixed floor`() {
        val normal = List(20) { WhaleTrade("BTCUSDT", 50_000.0, 50_000.0, 1.0, isBuy = true) }
        val spike = WhaleTrade("BTCUSDT", 1_000_000.0, 50_000.0, 20.0, isBuy = false)

        val whales = NewsTickerEngine.detectWhales(normal + spike, thresholdUsd = 2_000_000.0)

        assertEquals(1, whales.size)
        assertEquals(1_000_000.0, whales.first().notionalUsd, 1e-9)
    }
}
