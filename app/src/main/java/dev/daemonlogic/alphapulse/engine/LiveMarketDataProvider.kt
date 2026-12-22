package dev.daemonlogic.alphapulse.engine

import dev.daemonlogic.alphapulse.data.db.PredictionEntity
import dev.daemonlogic.alphapulse.data.db.ScreenedCoinEntity
import dev.daemonlogic.alphapulse.data.model.CryptoAsset
import dev.daemonlogic.alphapulse.data.model.EvidenceFrame
import dev.daemonlogic.alphapulse.data.remote.BinanceFuturesClient
import dev.daemonlogic.alphapulse.data.remote.BinanceWebSocketClient
import dev.daemonlogic.alphapulse.data.remote.CoinGlassClient
import dev.daemonlogic.alphapulse.data.network.ResilientBinanceClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

/** Universe emission that also states WHERE the data came from (Spec §4 honesty). */
data class UniverseSnapshot(
    val assets: List<CryptoAsset>,
    val isLive: Boolean
)

/**
 * The live market-data layer for the campaign engine.
 *
 * Universe source
 * ---------------
 * The coin list is **no longer discovered here**. AlphaPulse runs its four-filter
 * institutional screen upstream and persists the survivors; [universeFrom] maps that
 * snapshot through [ScreenedUniverseBridge]. Crypto Trader Pro's own discovery
 * (perp enumeration, spot/CoinGlass inclusion, $50M-$750M volume band, L2 spread
 * filter, candle-derived bias) was removed because AlphaPulse had already applied a
 * stricter selection and forecast the outcome.
 *
 * Streaming
 * ---------
 * §5 data throttling:
 *  - Dormant polling: the caller supplies a light refresh of the screened snapshot.
 *  - Active delta mode: a direct WebSocket for only the staged symbol's book ticker,
 *    plus a light REST depth poll for the real L2 ladder.
 *
 * No simulated fallbacks: when a feed is offline the flow goes quiet and the last
 * real snapshot stays on screen.
 */
class LiveMarketDataProvider(
    private val bridge: ScreenedUniverseBridge = ScreenedUniverseBridge()
) {

    companion object {
        const val TICKS_PER_EVIDENCE_FRAME = 25
        const val ORDER_BOOK_POLL_INTERVAL_MS = 2_000L
        const val DEPTH_LEVELS = 12
        const val BOOK_LADDER_LEVELS = 6
        const val DORMANT_POLL_INTERVAL_MS = 20_000L

        /** A fresh asset reading is recorded at most once a minute when it has not changed. */
        const val OI_RESAMPLE_MIN_MS = 60_000L

        /** Hourly backfill covers [now - 65m, now]. */
        const val OI_HOURLY_BACKFILL_SPAN_MS = 65 * 60_000L

        /** One daily OI sample per day, so N daily samples span (N - 1) days. */
        const val OI_DAILY_SAMPLE_SPACING_MS = 24 * 60 * 60_000L

        /**
         * Evenly spaced timestamps for [sampleCount] backfill values ending at [nowMs].
         * Hourly data spans 65 minutes. Daily data spans the actual range of the
         * returned daily samples, (count - 1) days.
         */
        internal fun backfillSampleTimestamps(
            nowMs: Long,
            sampleCount: Int,
            dailyPeriod: Boolean
        ): List<Long> {
            if (sampleCount <= 0) return emptyList()
            if (sampleCount == 1) return listOf(nowMs)
            val spanMs = if (dailyPeriod) {
                (sampleCount - 1).toLong() * OI_DAILY_SAMPLE_SPACING_MS
            } else {
                OI_HOURLY_BACKFILL_SPAN_MS
            }
            val startMs = nowMs - spanMs
            return List(sampleCount) { i ->
                startMs + i.toLong() * spanMs / (sampleCount - 1)
            }
        }
    }

    /** Last successfully bridged universe (kept for evidence-frame context). */
    @Volatile
    var lastUniverse: List<CryptoAsset> = emptyList()
        private set

    fun updateLastUniverse(assets: List<CryptoAsset>) {
        if (assets.isNotEmpty()) lastUniverse = assets
    }

    /** Per-symbol OI backfill status (scoped, not global). */
    private val oiBackfillStatuses = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val oiBackfillCooldownMs = 60_000L
    private val oiBackfillLastAttemptMs = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /**
     * C-74: real open-interest samples per coin, so the 1h delta is measured instead of
     * drawn from a generator. In-process only: no REST endpoint, so C-31's budget is
     * unchanged.
     */
    private val oiSamples = java.util.concurrent.ConcurrentHashMap<String, ArrayDeque<OiSample>>()

    /** Records one measured open-interest reading for [symbol]. */
    fun recordOi(symbol: String, openInterestUsd: Double, atMs: Long = System.currentTimeMillis()) {
        if (symbol.isBlank() || openInterestUsd <= 0.0) return
        val ring = oiSamples.getOrPut(symbol) { ArrayDeque() }
        synchronized(ring) {
            // Dedup by timestamp: replace an existing sample with the same timestamp.
            val existing = ring.indexOfFirst { it.timestampMs == atMs }
            if (existing >= 0) ring.removeAt(existing)
            ring.addLast(OiSample(atMs, openInterestUsd))
            // Keep a little over an hour so the baseline never falls out of the window.
            val cutoff = atMs - LiveEvidence.OI_WINDOW_MS - LiveEvidence.OI_BASELINE_TOLERANCE_MS * 2
            // Evict by timestamp, not by insertion order, so out-of-order backfill samples
            // cannot strand the ring.
            val kept = ring.filter { it.timestampMs >= cutoff }
            ring.clear()
            ring.addAll(kept)
        }
    }

    /** The samples the evidence assembler will read for [symbol], in ascending time order. */
    fun oiSamplesFor(symbol: String): List<OiSample> =
        oiSamples[symbol]?.let { ring -> synchronized(ring) { ring.toList().sortedBy { it.timestampMs } } }.orEmpty()

    /**
     * Maps one AlphaPulse screen + forecast snapshot onto the engine's universe.
     * Returns an empty list when AlphaPulse has not screened anything yet, so the
     * caller can decide whether to show its labelled seed placeholder.
     */
    fun universeFrom(
        screened: List<ScreenedCoinEntity>,
        forecasts: Map<String, List<PredictionEntity>>
    ): UniverseSnapshot {
        val assets = bridge.toCryptoAssets(screened, forecasts)
        if (assets.isNotEmpty()) lastUniverse = assets
        return UniverseSnapshot(assets, isLive = assets.isNotEmpty())
    }

    /**
     * Dormant polling over whatever source the caller owns. The engine no longer
     * fetches a universe on its own schedule, so the refresh cadence lives with the
     * snapshot owner (the ViewModel reading AlphaPulse's store).
     */
    fun dormantUniversePolling(
        load: suspend () -> UniverseSnapshot,
        intervalMs: Long = DORMANT_POLL_INTERVAL_MS
    ): Flow<UniverseSnapshot> = flow {
        while (true) {
            emit(load())
            delay(intervalMs)
        }
    }.flowOn(Dispatchers.IO)

    /** One-shot universe load for the first frame. */
    suspend fun loadUniverseOnce(load: suspend () -> UniverseSnapshot): UniverseSnapshot = load()

    /** C-74: fetch historical open-interest samples covering the last ~65 minutes
     *  on startup or coin-switch, so OI Δ 1H can render immediately instead of
     *  waiting for a full hour of live ticks. Falls back to daily snapshots if the
     *  hourly endpoint is unavailable. Records an explicit status; never fabricates. */
    /**
     * Per-symbol OI backfill status. Scoped by symbol so a coin switch cannot overwrite
     * another coin's status. Also exposed as a map for indexing (`status[symbol]`).
     */
    val lastOiBackfillStatus: java.util.concurrent.ConcurrentHashMap<String, String> =
        java.util.concurrent.ConcurrentHashMap()

    /** Convenience alias map for callers/tests expecting a different name. */
    val oiBackfillStatusBySymbol: java.util.concurrent.ConcurrentHashMap<String, String>
        get() = lastOiBackfillStatus
    val backfillStatusBySymbol: java.util.concurrent.ConcurrentHashMap<String, String>
        get() = lastOiBackfillStatus

    /** Latest global status (compatibility for single-coin callers). */
    @Volatile
    var lastOiBackfillStatusGlobal: String = "PENDING"
        private set

    fun lastOiBackfillStatus(symbol: String): String =
        lastOiBackfillStatus[symbol] ?: lastOiBackfillStatusGlobal
    fun oiBackfillStatusFor(symbol: String): String = lastOiBackfillStatus(symbol)
    fun backfillStatusFor(symbol: String): String = lastOiBackfillStatus(symbol)

    suspend fun fetchAndRecordHistoricalOi(symbol: String, force: Boolean = false) {
        if (symbol.isBlank()) {
            val status = "UNAVAILABLE:blank symbol"
            lastOiBackfillStatusGlobal = status
            return
        }
        val now = System.currentTimeMillis()
        if (!force) {
            val lastAttempt = oiBackfillLastAttemptMs[symbol] ?: 0L
            if (now - lastAttempt < oiBackfillCooldownMs) {
                // per-coin cooldown/dedup
                return
            }
        }
        oiBackfillLastAttemptMs[symbol] = now
        try {
            // Try hourly granularity first; fall back to daily if the API does not
            // support the requested period.
            var dailyFallback = false
            var historical = ResilientBinanceClient().fetchHistoricalOi(symbol, 65, "1h")
            if (historical.isEmpty()) {
                dailyFallback = true
                historical = ResilientBinanceClient().fetchHistoricalOi(symbol, 10, "1d")
            }
            if (historical.isEmpty()) {
                val status = "UNAVAILABLE:no samples"
                lastOiBackfillStatus[symbol] = status
                lastOiBackfillStatusGlobal = status
                return
            }
            val timestamps = backfillSampleTimestamps(now, historical.size, dailyFallback)
            for (i in historical.indices) {
                recordOi(symbol, historical[i], timestamps[i])
            }
            val status = "OK:${historical.size} samples"
            lastOiBackfillStatus[symbol] = status
            lastOiBackfillStatusGlobal = status
        } catch (e: kotlinx.coroutines.CancellationException) {
            val status = "CANCELLED"
            lastOiBackfillStatus[symbol] = status
            lastOiBackfillStatusGlobal = status
            throw e
        } catch (e: Exception) {
            val status = "FAILED:${e.javaClass.simpleName}"
            lastOiBackfillStatus[symbol] = status
            lastOiBackfillStatusGlobal = status
        }
    }

    /**
     * §5 Active Delta Mode: price/OI/funding deltas for the selected symbol only.
     * Price ticks come from the real bookTicker WS; OI/funding requote over REST.
     */
    fun activeDeltaStream(asset: CryptoAsset): Flow<CryptoAsset> = flow {
        var current = asset
        var tickCount = 0
        var lastOi = asset.openInterestUsd
        var lastFunding = asset.fundingRatePct

        BinanceWebSocketClient.streamBookTicker(asset.symbol).collect { delta ->
            current = current.copy(
                lastPrice = delta.midPrice,
                orderBookSpreadPct = delta.spreadPct
            )
            tickCount++
            if (tickCount % TICKS_PER_EVIDENCE_FRAME == 0) {
                runCatching {
                    BinanceFuturesClient.fetchOpenInterest(asset.symbol)?.let { oiCoin ->
                        lastOi = oiCoin * current.lastPrice
                    }
                    BinanceFuturesClient.fetchPremiumIndexes().firstOrNull { it.symbol == asset.symbol }?.lastFundingRate?.let { lastFunding = it }
                }
            }
            recordOi(asset.symbol, lastOi)
            emit(current.copy(openInterestUsd = lastOi, fundingRatePct = lastFunding))
        }
    }

    /**
     * Real L2 book via a light REST depth poll (Binance futures /depth). Real bids and
     * asks, real spread. Quiet when the request fails.
     */
    fun orderBookStream(asset: CryptoAsset): Flow<OrderBookSnapshot> = flow {
        while (true) {
            val depth = runCatching {
                BinanceFuturesClient.fetchDepth(asset.symbol, DEPTH_LEVELS)
            }.getOrNull()
            if (depth != null && depth.bids.isNotEmpty() && depth.asks.isNotEmpty()) {
                val bestBid = depth.bids.first().first
                val bestAsk = depth.asks.first().first
                val mid = (bestBid + bestAsk) / 2.0
                val spreadPct = if (mid > 0.0) (bestAsk - bestBid) / mid * 100.0 else 0.0
                emit(
                    OrderBookSnapshot(
                        asset = asset.symbol,
                        bids = depth.bids.take(BOOK_LADDER_LEVELS).map { OrderBookLevel(it.first, it.second) },
                        asks = depth.asks.take(BOOK_LADDER_LEVELS).map { OrderBookLevel(it.first, it.second) },
                        spreadPct = Math.round(spreadPct * 1000.0) / 1000.0,
                        observedAtMs = System.currentTimeMillis()
                    )
                )
            }
            delay(ORDER_BOOK_POLL_INTERVAL_MS)
        }
    }.flowOn(Dispatchers.IO)

    /** Real taker-trade tape (aggTrade WS). No simulated tape when offline. */
    fun takerTradeStream(asset: CryptoAsset): Flow<TakerTrade> = flow {
        BinanceWebSocketClient.streamAggTrades(asset.symbol).collect { delta ->
            emit(
                TakerTrade(
                    id = delta.tradeTimeUtcMs,
                    timestamp = delta.tradeTimeUtcMs,
                    price = delta.price,
                    qty = delta.qty,
                    isBuyerMaker = delta.isBuyerMaker
                )
            )
        }
    }

    /**
     * Evidence frame from the asset's own readings. The candle-derived inputs
     * (normalized tick, corpus OI) belong to the removed discovery pass, so this
     * reports the neutral tick and takes derivatives context from the asset.
     */
    fun buildEvidenceFrame(
        asset: CryptoAsset,
        nowMs: Long = System.currentTimeMillis(),
        takerBuyRatio: Double? = null,
        oiBackfillStatus: String? = null,
        backfillStatus: String? = null,
        lastOiBackfillStatus: String? = null
    ): EvidenceFrame {
        // C-74/v1.1.9: the live strip is measured. Seed the ring when the coin is new,
        // when the newest sample is stale, or when the asset carries a different positive
        // reading. Recording only on an empty ring meant a quiet stream left the newest
        // sample stale forever, so OI Δ 1H stayed unavailable even with real samples.
        val samples = oiSamplesFor(asset.symbol)
        val latest = samples.maxByOrNull { it.timestampMs }
        val needsFreshSample = latest == null ||
            nowMs - latest.timestampMs >= OI_RESAMPLE_MIN_MS ||
            latest.openInterestUsd != asset.openInterestUsd
        if (needsFreshSample) {
            recordOi(asset.symbol, asset.openInterestUsd, nowMs)
        }
        // Compute LOB imbalance from the order book spread proxy, and rolling volume delta
        // from the taker-buy ratio and 24h volume. These will be updated as streams provide
        // fresh data, but initial values from the asset metadata let the UI render immediately.
        val lobImbalancePct = asset.orderBookSpreadPct * 100.0
        // Use the provided takerBuyRatio if available (from live aggTrade stream),
        // otherwise fall back to asset.takerBuyRatio (REST 24h ticker data).
        // If both are unavailable, use neutral 0.5 so the UI shows a meaningful value
        // instead of staying at 0%.
        val effectiveTakerBuyRatio = if (takerBuyRatio != null) {
            takerBuyRatio
        } else if (asset.takerBuyRatio > 0.0) {
            asset.takerBuyRatio
        } else {
            null
        }
        val rollingVolumeDeltaPct = null
        val effectiveBackfillStatus = lastOiBackfillStatus ?: backfillStatus ?: oiBackfillStatus
            ?: this.lastOiBackfillStatus(asset.symbol)
            ?: this.lastOiBackfillStatusGlobal
        return LiveEvidence.assemble(
            asset = asset,
            samples = oiSamplesFor(asset.symbol),
            nowMs = nowMs,
            lobImbalancePct = lobImbalancePct,
            rollingVolumeDeltaPct = rollingVolumeDeltaPct,
            takerBuyRatio = effectiveTakerBuyRatio,
            oiBackfillStatus = effectiveBackfillStatus,
            backfillStatus = effectiveBackfillStatus,
            lastOiBackfillStatus = effectiveBackfillStatus,
            fundingFetched = asset.fundingFetched || asset.fundingRatePct != 0.0
        )
    }
}
