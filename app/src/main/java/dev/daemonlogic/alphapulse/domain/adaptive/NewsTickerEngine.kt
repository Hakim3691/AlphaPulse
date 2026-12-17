package dev.daemonlogic.alphapulse.domain.adaptive

/** One headline item from a crypto news feed. */
data class NewsHeadline(
    val title: String,
    val source: String,
    val link: String = "",
    val publishedAt: Long = 0L
)

/** One large aggregate trade observed on the active symbol's tape. */
data class WhaleTrade(
    val symbol: String,
    val notionalUsd: Double,
    val price: Double,
    val quantity: Double,
    val isBuy: Boolean
)

/**
 * Active-coin news ticker logic (v1.1.3).
 *
 * Aggregates RSS headlines from the public crypto wires, filters them to the
 * active coin plus market-wide macro terms, and detects whale prints on the
 * Binance aggTrade tape. All parsing is pure Kotlin so the ticker is testable
 * without a network; the HTTP fetcher lives in [dev.daemonlogic.alphapulse.data.remote.NewsTickerFetcher].
 */
object NewsTickerEngine {

    /** Public RSS wires polled by the ticker, in display order. */
    val FEEDS: List<Pair<String, String>> = listOf(
        "CoinDesk" to "https://www.coindesk.com/arc/outboundfeeds/rss/",
        "Cointelegraph" to "https://cointelegraph.com/rss",
        "The Block" to "https://www.theblock.co/rss.xml",
        "CryptoSlate" to "https://cryptoslate.com/feed/"
    )

    /** Free Binance Square news page, parsed lightly and tagged SQUARE. */
    const val SQUARE_URL: String = "https://www.binance.com/en-BT/square/news/all"

    /** Macro terms that make a headline relevant to every active coin. */
    val MARKET_TERMS: List<String> = listOf(
        "bitcoin", "btc", "crypto", "market", "fed", "fomc",
        "cpi", "inflation", "rate", "sec", "etf", "liquidation", "whale"
    )

    /** Whale / institutional terms promoted to the front of the ticker. */
    val BOOST_KEYWORDS: List<String> = listOf(
        "whale", "institutional", "accumulation", "treasury", "etf",
        "exchange inflow", "exchange outflow", "mint", "burn",
        "liquidation", "hack", "fomc", "cpi"
    )

    /** Number of boost terms in [title]; higher ranks first on the ticker. */
    fun boostScore(title: String): Int {
        val lower = title.lowercase()
        return BOOST_KEYWORDS.count { lower.contains(it) }
    }

    /**
     * Parse the Binance Square news page / JSON payload into headlines tagged SQUARE.
     * The page mixes HTML and embedded JSON, so both title shapes are read; a JS-blocked
     * or rate-limited response simply yields no headlines (silent fallback).
     */
    fun parseSquareNews(payload: String, limit: Int = 8): List<NewsHeadline> {
        if (payload.isBlank()) return emptyList()
        val out = mutableListOf<NewsHeadline>()
        val jsonTitle = Regex("\\\"title\\\"\\s*:\\s*\\\"((?:\\\\.|[^\\\"\\\\])+)\\\"")
        jsonTitle.findAll(payload).forEach { match ->
            val title = clean(match.groupValues[1].replace("\\\"", "\"").replace("\\'", "'"))
            if (title.length >= 8) out += NewsHeadline(title = title, source = "SQUARE")
        }
        if (out.isEmpty()) {
            val anchor = Regex("<a[^>]+href=\\\"([^\\\"]*)\\\"[^>]*>(.*?)</a>", setOf(RegexOption.DOT_MATCHES_ALL))
            anchor.findAll(payload).forEach { match ->
                val title = clean(match.groupValues[2])
                if (title.length >= 20) {
                    out += NewsHeadline(title = title, source = "SQUARE", link = match.groupValues[1])
                }
            }
        }
        return out.distinctBy { it.title.lowercase() }.take(limit)
    }

    private val ITEM_PATTERN = Regex("<item>(.*?)</item>", setOf(RegexOption.DOT_MATCHES_ALL))
    private val TITLE_PATTERN = Regex("<title>(.*?)</title>", setOf(RegexOption.DOT_MATCHES_ALL))
    private val LINK_PATTERN = Regex("<link>(.*?)</link>", setOf(RegexOption.DOT_MATCHES_ALL))
    private val TITLE_BLOCK_PATTERN = Regex("<title>(.*?)</title>", setOf(RegexOption.DOT_MATCHES_ALL))
    private val CDATA_PATTERN = Regex("<!\\[CDATA\\[(.*?)]]>", setOf(RegexOption.DOT_MATCHES_ALL))
    private val HTML_TAG_PATTERN = Regex("<[^>]+>")

    /** Parse an RSS document to at most [limit] headlines. Never throws. */
    fun parseRss(xml: String, source: String, limit: Int = 8): List<NewsHeadline> {
        if (xml.isBlank()) return emptyList()
        val items = ITEM_PATTERN.findAll(xml).map { it.groupValues[1] }
        // Some feeds use <entry> (Atom); treat each entry as an item too.
        val entries = if (items.any()) items else Regex("<entry>(.*?)</entry>", setOf(RegexOption.DOT_MATCHES_ALL))
            .findAll(xml).map { it.groupValues[1] }
        return entries.take(limit).mapNotNull { block ->
            val rawTitle = TITLE_PATTERN.find(block)?.groupValues?.get(1)
                ?: TITLE_BLOCK_PATTERN.find(block)?.groupValues?.get(1)
                ?: return@mapNotNull null
            val title = clean(rawTitle)
            if (title.isBlank()) return@mapNotNull null
            val link = LINK_PATTERN.find(block)?.groupValues?.get(1)?.trim().orEmpty()
            NewsHeadline(title = title, source = source, link = link)
        }.toList()
    }

    /** Base ticker for a symbol: `BTCUSDT` -> `BTC`. */
    fun baseAsset(symbol: String): String =
        symbol.uppercase().removeSuffix("USDT").ifBlank { symbol.uppercase() }

    /**
     * Keep headlines that name the active coin or a market-wide macro term.
     * Macro-only headlines carry the MARKET tag when no direct coin news exists,
     * and boosted whale/institutional terms sort to the front.
     */
    fun headlinesForSymbol(
        headlines: List<NewsHeadline>,
        symbol: String,
        limit: Int = 5
    ): List<NewsHeadline> {
        val base = baseAsset(symbol).lowercase()
        val direct = headlines.filter { item ->
            base.isNotBlank() && item.title.lowercase().contains(base)
        }
        val market = headlines.filter { item ->
            val title = item.title.lowercase()
            !(base.isNotBlank() && title.contains(base)) && MARKET_TERMS.any { title.contains(it) }
        }.map { item -> item.copy(source = "MARKET") }
        val combined = (direct + market).distinctBy { it.title.lowercase() }
        val boosted = combined.filter { boostScore(it.title) > 0 }
        val rest = combined.filter { boostScore(it.title) == 0 }
        return (boosted.sortedByDescending { boostScore(it.title) } + rest).take(limit)
    }

    /**
     * Trades that clear the fixed USD threshold or sit above the rolling z-score
     * cut-off, largest first. [zThreshold] uses the sample mean and deviation of the
     * current tape so a sudden print is caught even below the fixed floor.
     */
    fun detectWhales(
        trades: List<WhaleTrade>,
        thresholdUsd: Double = AdaptiveConfig.WHALE_TRADE_USD_THRESHOLD,
        zThreshold: Double = 3.0
    ): List<WhaleTrade> {
        val valid = trades.filter { it.notionalUsd.isFinite() && it.notionalUsd > 0.0 }
        if (valid.isEmpty()) return emptyList()
        val mean = valid.sumOf { it.notionalUsd } / valid.size
        val variance = valid.sumOf { (it.notionalUsd - mean) * (it.notionalUsd - mean) } / valid.size
        val deviation = kotlin.math.sqrt(variance)
        val zCut = if (deviation > 1e-9) mean + zThreshold * deviation else Double.MAX_VALUE
        return valid
            .filter { it.notionalUsd >= thresholdUsd || it.notionalUsd >= zCut }
            .sortedByDescending { it.notionalUsd }
    }

    /**
     * Parse Binance `/api/v3/aggTrades` JSON to whale prints. The regex reader is
     * deliberately small: the response is a flat array of objects carrying `p`, `q`
     * and `m` (buyer-is-maker), and a malformed response simply yields no prints.
     */
    fun parseAggTradeWhales(
        json: String,
        symbol: String,
        thresholdUsd: Double = AdaptiveConfig.WHALE_TRADE_USD_THRESHOLD
    ): List<WhaleTrade> {
        if (json.isBlank()) return emptyList()
        val pattern = Regex("\"p\"\\s*:\\s*\"([0-9.]+)\"[^}]*\"q\"\\s*:\\s*\"([0-9.]+)\"[^}]*\"m\"\\s*:\\s*(true|false)")
        val trades = pattern.findAll(json).mapNotNull { match ->
            val price = match.groupValues[1].toDoubleOrNull() ?: return@mapNotNull null
            val qty = match.groupValues[2].toDoubleOrNull() ?: return@mapNotNull null
            val buyerIsMaker = match.groupValues[3].toBooleanStrictOrNull() ?: return@mapNotNull null
            WhaleTrade(
                symbol = symbol.uppercase(),
                notionalUsd = price * qty,
                price = price,
                quantity = qty,
                // Buyer-is-maker means the taker sold into the bid: a sell print.
                isBuy = !buyerIsMaker
            )
        }.toList()
        return detectWhales(trades, thresholdUsd)
    }

    /** One compact ticker string, or blank when no headline or whale print is present. */
    fun tickerText(
        headlines: List<NewsHeadline>,
        whales: List<WhaleTrade> = emptyList(),
        symbol: String = ""
    ): String {
        val parts = buildList {
            whales.take(2).forEach { whale ->
                val side = if (whale.isBuy) "BUY" else "SELL"
                add("WHALE ${baseAsset(whale.symbol)} $side ${"%.0fk".format(whale.notionalUsd / 1000.0)}")
            }
            headlines.forEach { headline ->
                add("${headline.source}: ${headline.title}")
            }
        }
        return parts.joinToString("  ·  ")
    }

    private fun clean(raw: String): String = raw
        .replace(CDATA_PATTERN, "$1")
        .replace(HTML_TAG_PATTERN, "")
        .replace("&amp;", "&")
        .replace("&#39;", "'")
        .replace("&quot;", "\"")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .trim()
}
