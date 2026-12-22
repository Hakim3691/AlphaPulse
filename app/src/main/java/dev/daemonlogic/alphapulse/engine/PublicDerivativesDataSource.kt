package dev.daemonlogic.alphapulse.engine

import dev.daemonlogic.alphapulse.data.remote.BinanceFuturesClient
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Provenance of a single derivatives field. */
enum class DerivativesSource { BINANCE_REST, CRYPTO_JARGON_SHADOW, CACHE, UNAVAILABLE }

data class FieldProvenance(
    val source: DerivativesSource,
    val isShadowFallback: Boolean,
    val ageMs: Long
)

data class DerivativesField<T>(
    val value: T?,
    val provenance: FieldProvenance
)

data class DerivativesSnapshot(
    val symbol: String,
    val fundingRate: DerivativesField<Double>,
    val openInterest: DerivativesField<Double>,
    val historicalOi: DerivativesField<List<Double>>,
    val takerBuyRatio: DerivativesField<Double>
)

/** Recorded when a shadow probe returns a value that diverges from the primary. */
data class ShadowDivergence(
    val symbol: String,
    val field: String,
    val primary: Double?,
    val shadow: Double,
    val atMs: Long
)

/**
 * Unified market-data provider/router.
 *
 * Binance Futures public REST is the primary source (no API key). Crypto Jargon is
 * consulted only as a non-blocking shadow when Binance degrades. Per-field
 * provenance is recorded so callers can see which source served each value.
 */
object PublicDerivativesDataSource {

    /** Per-symbol historical-OI cache (value + fetch time). */
    private val historicalOiCache = mutableMapOf<String, Pair<Long, List<Double>>>()
    private val cacheMutex = Mutex()

    /** Shadow health: endpoint -> last probe latency (or sentinel). */
    private val shadowHealth = mutableMapOf<String, Long>()

    /** Recorded shadow divergences (newest last). Bounded to avoid unbounded growth. */
    private val _shadowDivergences = mutableListOf<ShadowDivergence>()
    val shadowDivergences: List<ShadowDivergence> get() = _shadowDivergences.toList()

    // ---------------------------------------------------------------- test seams (default to real clients)

    /** Seam for Binance funding fetch; tests may override to simulate success/degradation. */
    var binanceFundingFetcher: suspend (String) -> Double? = { symbol ->
        runCatching { BinanceFuturesClient.fetchPremiumIndexes().firstOrNull { it.symbol == symbol }?.lastFundingRate }.getOrNull()
    }

    var binanceOpenInterestFetcher: suspend (String) -> Double? = { symbol ->
        runCatching { BinanceFuturesClient.fetchOpenInterest(symbol) }.getOrNull()
    }

    var binanceHistoricalOiFetcher: suspend (String) -> List<Double>? = { symbol ->
        runCatching { BinanceFuturesClient.fetchOpenInterestHist(symbol) }.getOrNull()
    }

    var shadowFundingFetcher: suspend (String) -> Double? = { symbol -> CryptoJargonShadowAdapter.shadowFunding(symbol) }
    var shadowOpenInterestFetcher: suspend (String) -> Double? = { symbol -> CryptoJargonShadowAdapter.shadowOpenInterest(symbol) }
    var shadowHistoricalOiFetcher: suspend (String) -> List<Double>? = { symbol -> CryptoJargonShadowAdapter.shadowHistoricalOi(symbol) }

    fun resetSeams() {
        binanceFundingFetcher = { symbol ->
            runCatching { BinanceFuturesClient.fetchPremiumIndexes().firstOrNull { it.symbol == symbol }?.lastFundingRate }.getOrNull()
        }
        binanceOpenInterestFetcher = { symbol -> runCatching { BinanceFuturesClient.fetchOpenInterest(symbol) }.getOrNull() }
        binanceHistoricalOiFetcher = { symbol -> runCatching { BinanceFuturesClient.fetchOpenInterestHist(symbol) }.getOrNull() }
        shadowFundingFetcher = { symbol -> CryptoJargonShadowAdapter.shadowFunding(symbol) }
        shadowOpenInterestFetcher = { symbol -> CryptoJargonShadowAdapter.shadowOpenInterest(symbol) }
        shadowHistoricalOiFetcher = { symbol -> CryptoJargonShadowAdapter.shadowHistoricalOi(symbol) }
        _shadowDivergences.clear()
        DerivativesTelemetry.reset()
    }

    fun clearShadowDivergences() = _shadowDivergences.clear()

    private fun recordDivergence(symbol: String, field: String, primary: Double?, shadow: Double) {
        if (primary != null && primary != shadow) {
            _shadowDivergences += ShadowDivergence(symbol, field, primary, shadow, System.currentTimeMillis())
            if (_shadowDivergences.size > 200) _shadowDivergences.removeAt(0)
        }
    }

    suspend fun fetchFunding(symbol: String, nowMs: Long = System.currentTimeMillis()): DerivativesField<Double> {
        // Primary: Binance. A legitimate 0.0 is non-null and must be preserved.
        val binance = binanceFundingFetcher(symbol)
        if (binance != null) {
            // Non-blocking shadow probe for divergence logging.
            runCatching { shadowFundingFetcher(symbol) }.getOrNull()?.let { sh ->
                recordDivergence(symbol, "FUNDING", binance, sh)
            }
            DerivativesTelemetry.reportFunding(DerivativesSource.BINANCE_REST.name)
            return DerivativesField(binance, FieldProvenance(DerivativesSource.BINANCE_REST, false, 0L))
        }
        // Binance degraded or symbol missing -> try shadow (non-blocking, rate-limited).
        val shadow = shadowFundingFetcher(symbol)
        return if (shadow != null) {
            DerivativesTelemetry.reportFunding(DerivativesSource.CRYPTO_JARGON_SHADOW.name)
            DerivativesField(shadow, FieldProvenance(DerivativesSource.CRYPTO_JARGON_SHADOW, true, 0L))
        } else {
            DerivativesTelemetry.reportFunding(DerivativesSource.UNAVAILABLE.name)
            DerivativesField(null, FieldProvenance(DerivativesSource.UNAVAILABLE, false, 0L))
        }
    }

    suspend fun fetchOpenInterest(symbol: String, nowMs: Long = System.currentTimeMillis()): DerivativesField<Double> {
        val binance = binanceOpenInterestFetcher(symbol)
        if (binance != null) {
            runCatching { shadowOpenInterestFetcher(symbol) }.getOrNull()?.let { sh ->
                recordDivergence(symbol, "OPEN_INTEREST", binance, sh)
            }
            DerivativesTelemetry.reportOpenInterest(DerivativesSource.BINANCE_REST.name)
            return DerivativesField(binance, FieldProvenance(DerivativesSource.BINANCE_REST, false, 0L))
        }
        val shadow = shadowOpenInterestFetcher(symbol)
        return if (shadow != null) {
            DerivativesTelemetry.reportOpenInterest(DerivativesSource.CRYPTO_JARGON_SHADOW.name)
            DerivativesField(shadow, FieldProvenance(DerivativesSource.CRYPTO_JARGON_SHADOW, true, 0L))
        } else {
            DerivativesTelemetry.reportOpenInterest(DerivativesSource.UNAVAILABLE.name)
            DerivativesField(null, FieldProvenance(DerivativesSource.UNAVAILABLE, false, 0L))
        }
    }

    suspend fun fetchHistoricalOi(symbol: String, nowMs: Long = System.currentTimeMillis()): DerivativesField<List<Double>> {
        // Cache first.
        cacheMutex.withLock {
            val cached = historicalOiCache[symbol]
            if (cached != null && nowMs - cached.first < 60_000L) {
                DerivativesTelemetry.reportHistoricalOi(DerivativesSource.CACHE.name)
                return DerivativesField(cached.second, FieldProvenance(DerivativesSource.CACHE, false, nowMs - cached.first))
            }
        }
        val binance = binanceHistoricalOiFetcher(symbol)
        if (!binance.isNullOrEmpty()) {
            cacheMutex.withLock { historicalOiCache[symbol] = nowMs to binance }
            DerivativesTelemetry.reportHistoricalOi(DerivativesSource.BINANCE_REST.name)
            return DerivativesField(binance, FieldProvenance(DerivativesSource.BINANCE_REST, false, 0L))
        }
        val shadow = shadowHistoricalOiFetcher(symbol)
        return if (!shadow.isNullOrEmpty()) {
            DerivativesTelemetry.reportHistoricalOi(DerivativesSource.CRYPTO_JARGON_SHADOW.name)
            DerivativesField(shadow, FieldProvenance(DerivativesSource.CRYPTO_JARGON_SHADOW, true, 0L))
        } else {
            DerivativesTelemetry.reportHistoricalOi(DerivativesSource.UNAVAILABLE.name)
            DerivativesField(emptyList(), FieldProvenance(DerivativesSource.UNAVAILABLE, false, 0L))
        }
    }

    /** Taker-buy ratio is Binance-derived (from klines) and has no shadow equivalent. */
    fun takerBuyUnavailableProvenance(): FieldProvenance =
        FieldProvenance(DerivativesSource.UNAVAILABLE, false, 0L)

    suspend fun fetchAndRecordHistoricalOi(symbol: String, force: Boolean = false) {
        if (symbol.isBlank()) return
        val field = fetchHistoricalOi(symbol)
        if (field.value != null) {
            cacheMutex.withLock { historicalOiCache[symbol] = System.currentTimeMillis() to (field.value ?: emptyList()) }
        }
    }

    fun shadowHealthSnapshot(): Map<String, Long> = shadowHealth.toMap()

    fun recordShadowHealth(endpoint: String, latencyMs: Long) {
        shadowHealth[endpoint] = latencyMs
    }
}