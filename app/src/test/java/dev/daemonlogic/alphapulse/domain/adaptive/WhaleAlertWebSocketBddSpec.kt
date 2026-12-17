package dev.daemonlogic.alphapulse.domain.adaptive

import dev.daemonlogic.alphapulse.data.network.WhaleAlertWebSocket
// WhaleTrade and NewsHeadline are in the same package
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v1.1.6 Whale Alert WebSocket gating and USD-threshold whale detection. */
class WhaleAlertWebSocketBddSpec {

    @Test
    fun `whale alert WS not started when credentials not configured`() {
        WhaleAlertWebSocket.startIfReady(null)
        assertFalse(WhaleAlertWebSocket.isRunning)
    }

    @Test
    fun `whale alert WS not started when apiKey empty`() {
        val creds = WhaleAlertWebSocket.WhaleAlertCredentials("")
        WhaleAlertWebSocket.startIfReady(creds)
        assertFalse(WhaleAlertWebSocket.isRunning)
    }

    @Test
    fun `usd-threshold whale detection keeps small trades`() {
        val normal = listOf<WhaleTrade>(
            WhaleTrade("BTCUSDT", 1000.0, 1.0, 1.0, true),
            WhaleTrade("BTCUSDT", 500.0, 1.0, 1.0, false)
        )
        val justAbove = listOf<WhaleTrade>(
            WhaleTrade("BTCUSDT", 250_001.0, 1.0, 1.0, true)
        )
        val justBelow = listOf<WhaleTrade>(
            WhaleTrade("BTCUSDT", 249_999.0, 1.0, 1.0, true)
        )

        // Configurable USD threshold = 250_000.0
        val below = NewsTickerEngine.detectWhales(normal, thresholdUsd = 250_000.0)
        val above = NewsTickerEngine.detectWhales(justAbove, thresholdUsd = 250_000.0)
        val below2 = NewsTickerEngine.detectWhales(justBelow, thresholdUsd = 250_000.0)

        assertEquals(0, below.size)
        assertEquals(1, above.size)
        assertEquals(0, below2.size)
    }

    @Test
    fun `usd-threshold whale detection catches z-score spike`() {
        val normal = List(20) { WhaleTrade("BTCUSDT", 50_000.0, 50_000.0, 1.0, true) }
        val spike = WhaleTrade("BTCUSDT", 1_000_000.0, 50_000.0, 20.0, isBuy = false)

        // A single massive print should be caught even below the fixed floor
        val whales = NewsTickerEngine.detectWhales(normal + spike, thresholdUsd = 2_000_000.0)

        assertEquals(1, whales.size)
        assertEquals(1_000_000.0, whales.first().notionalUsd, 1e-9)
    }

    @Test
    fun `keyword boosting ranks whale institutional terms first`() {
        val headlines = listOf(
            NewsHeadline("Bitcoin price update", "CoinDesk"),
            NewsHeadline("Whale accumulation moves 5000 BTC", "Cointelegraph"),
            NewsHeadline("ETF approval drives market", "The Block")
        )

        val btc = NewsTickerEngine.headlinesForSymbol(headlines, "BTCUSDT")

        // Whale term should boost the headline to the front
        assertTrue(btc.first().title.contains("Whale") || btc.first().title.contains("whale"))
        // ETF term should also boost
        assertTrue(btc.any { it.title.contains("ETF") || it.title.contains("etf") })
    }

    @Test
    fun `keyword boosting with MARKET fallback tags macro headlines`() {
        val headlines = listOf(
            NewsHeadline("Fed holds rates steady", "CoinDesk")
        )

        val btc = NewsTickerEngine.headlinesForSymbol(headlines, "BTCUSDT")

        // No direct coin news → should be tagged MARKET
        assertTrue(btc.any { it.source == "MARKET" })
    }
}