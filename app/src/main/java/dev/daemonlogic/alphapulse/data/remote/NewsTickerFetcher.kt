package dev.daemonlogic.alphapulse.data.remote

import dev.daemonlogic.alphapulse.domain.adaptive.NewsHeadline
import dev.daemonlogic.alphapulse.domain.adaptive.NewsTickerEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Fetches the active-coin news ticker: four public RSS wires plus the Binance
 * aggTrade tape for whale prints. Every failure is swallowed per source so one
 * unreachable wire cannot blank the ticker; when everything fails the ticker is
 * simply absent.
 */
/** One ticker refresh: the displayed text and the relevant headlines it scored. */
data class NewsTickerSnapshot(
    val tickerText: String = "",
    val headlines: List<String> = emptyList()
)

object NewsTickerFetcher {

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    /** Fetch and filter headlines + whale prints for [symbol]. Never throws. */
    suspend fun fetchTicker(symbol: String): String = fetchSnapshot(symbol).tickerText

    /** Fetch the ticker text and the relevant headline titles for [symbol]. Never throws. */
    suspend fun fetchSnapshot(symbol: String): NewsTickerSnapshot = withContext(Dispatchers.IO) {
        if (symbol.isBlank()) return@withContext NewsTickerSnapshot()
        val headlines = mutableListOf<NewsHeadline>()
        for ((source, url) in NewsTickerEngine.FEEDS) {
            runCatching {
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", "AlphaPulse/1.1.4 (Android; arm64-v8a)")
                    .build()
                client.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val body = response.body?.string().orEmpty()
                        headlines += NewsTickerEngine.parseRss(body, source)
                    }
                }
            }
        }
        runCatching {
            val request = Request.Builder()
                .url(NewsTickerEngine.SQUARE_URL)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14; OnePlus 10 Pro) AlphaPulse/1.1.4")
                .header("Accept", "text/html,application/json")
                .build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    headlines += NewsTickerEngine.parseSquareNews(response.body?.string().orEmpty())
                }
            }
        }
        val whales = runCatching {
            val request = Request.Builder()
                .url("https://api.binance.com/api/v3/aggTrades?symbol=${symbol.uppercase()}&limit=100")
                .build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    NewsTickerEngine.parseAggTradeWhales(response.body?.string().orEmpty(), symbol)
                } else {
                    emptyList()
                }
            }
        }.getOrDefault(emptyList())
        val relevant = NewsTickerEngine.headlinesForSymbol(headlines, symbol)
        NewsTickerSnapshot(
            tickerText = NewsTickerEngine.tickerText(relevant, whales, symbol),
            headlines = relevant.map { it.title }
        )
    }
}
