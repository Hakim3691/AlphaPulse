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

    suspend fun fetchFunding(symbol: String, nowMs: Long = System.currentTimeMillis()): DerivativesField<Double> {
        val binance = runCatching {
            BinanceFuturesClient.fetchPremiumIndexes().firstOrNull { it.symbol == symbol }?.lastFundingRate
        }.getOrNull()
        if (binance != null) {
            // Preserve a legitimate 0.0: non-null means present.
            return DerivativesField(binance, FieldProvenance(DerivativesSource.BINANCE_REST, false, 0L))
        }
        // Binance degraded or symbol missing -> try shadow (non-blocking, rate-limited).
        val shadow = CryptoJargonShadowAdapter.shadowFunding(symbol)
        return if (shadow != null) {
            DerivativesField(shadow, FieldProvenance(DerivativesSource.CRYPTO_JARGON_SHADOW, true, 0L))
        } else {
            DerivativesField(null, FieldProvenance(DerivativesSource.UNAVAILABLE, false, 0L))
        }
    }

    suspend fun fetchOpenInterest(symbol: String, nowMs: Long = System.currentTimeMillis()): DerivativesField<Double> {
        val binance = runCatching { BinanceFuturesClient.fetchOpenInterest(symbol) }.getOrNull()
        if (binance != null) {
            return DerivativesField(binance, FieldProvenance(DerivativesSource.BINANCE_REST, false, 0L))
        }
        val shadow = CryptoJargonShadowAdapter.shadowOpenInterest(symbol)
        return if (shadow != null) {
            DerivativesField(shadow, FieldProvenance(DerivativesSource.CRYPTO_JARGON_SHADOW, true, 0L))
        } else {
            DerivativesField(null, FieldProvenance(DerivativesSource.UNAVAILABLE, false, 0L))
        }
    }

    suspend fun fetchHistoricalOi(symbol: String, nowMs: Long = System.currentTimeMillis()): DerivativesField<List<Double>> {
        // Cache first.
        cacheMutex.withLock {
            val cached = historicalOiCache[symbol]
            if (cached != null && nowMs - cached.first < 60_000L) {
                return DerivativesField(cached.second, FieldProvenance(DerivativesSource.CACHE, false, nowMs - cached.first))
            }
        }
        val binance = runCatching { BinanceFuturesClient.fetchOpenInterestHist(symbol) }.getOrNull()
        if (!binance.isNullOrEmpty()) {
            cacheMutex.withLock { historicalOiCache[symbol] = nowMs to binance }
            return DerivativesField(binance, FieldProvenance(DerivativesSource.BINANCE_REST, false, 0L))
        }
        val shadow = CryptoJargonShadowAdapter.shadowHistoricalOi(symbol)
        return if (!shadow.isNullOrEmpty()) {
            DerivativesField(shadow, FieldProvenance(DerivativesSource.CRYPTO_JARGON_SHADOW, true, 0L))
        } else {
            DerivativesField(emptyList(), FieldProvenance(DerivativesSource.UNAVAILABLE, false, 0L))
        }
    }

    /** Taker-buy ratio is Binance-derived (from klines) and has no shadow equivalent. */
    fun takerBuyUnavailableProvenance(): FieldProvenance =
        FieldProvenance(DerivativesSource.UNAVAILABLE, false, 0L)

    suspend fun fetchAndRecordHistoricalOi(symbol: String, force: Boolean = false) {
        // Delegate to LiveMarketDataProvider? Keep a no-op cache record here for provenance.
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