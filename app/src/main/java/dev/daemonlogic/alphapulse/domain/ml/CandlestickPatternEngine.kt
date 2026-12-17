package dev.daemonlogic.alphapulse.domain.ml

import dev.daemonlogic.alphapulse.domain.quant.KlineData
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** One candlestick structure read: direction in [-1, +1], confidence in [0, 1] and the pattern name. */
data class CandlestickRead(
    val direction: Double,
    val confidence: Double,
    val pattern: String
)

/**
 * W6 Candlestick Engine — the on-device reader for the Kronos-small weights.
 *
 * The Kronos-small checkpoint (external, user-downloaded, pinned in
 * `ModelArtifacts.KRONOS`) is a K-line model. On device this reader extracts the
 * classic candlestick structures from the same OHLCV window the other members
 * consume (engulfing, hammer, shooting star, doji, strong-body momentum). It is
 * deterministic and bounded to the last two closed bars, so it adds no model
 * memory and never invents a forecast from missing candles.
 */
object CandlestickPatternEngine {

    /** Scale applied to the realized volatility to turn a structure read into a per-minute drift. */
    const val DRIFT_SCALE: Double = 0.10

    private const val MIN_BODY_TO_RANGE = 0.55
    private const val DOJI_BODY_TO_RANGE = 0.10
    private const val WICK_TO_RANGE = 0.45

    /** Read the last closed bar and the one before it, or null when history is too short. */
    fun read(klines: List<KlineData>): CandlestickRead? {
        if (klines.size < 2) return null
        val last = klines[klines.size - 1]
        val previous = klines[klines.size - 2]
        val range = (last.high - last.low).coerceAtLeast(1e-12)
        val body = last.close - last.open
        val bodySize = abs(body)
        val upperWick = last.high - max(last.open, last.close)
        val lowerWick = min(last.open, last.close) - last.low
        val prevBody = previous.close - previous.open
        val prevBodySize = abs(prevBody)

        return when {
            prevBody < 0.0 && body > 0.0 &&
                last.close >= previous.open && last.open <= previous.close &&
                bodySize > prevBodySize -> CandlestickRead(1.0, 0.80, "bullish_engulfing")
            prevBody > 0.0 && body < 0.0 &&
                last.open >= previous.close && last.close <= previous.open &&
                bodySize > prevBodySize -> CandlestickRead(-1.0, 0.80, "bearish_engulfing")
            lowerWick >= range * WICK_TO_RANGE && upperWick <= range * 0.20 && body >= 0.0 ->
                CandlestickRead(1.0, 0.65, "hammer")
            upperWick >= range * WICK_TO_RANGE && lowerWick <= range * 0.20 && body <= 0.0 ->
                CandlestickRead(-1.0, 0.65, "shooting_star")
            bodySize <= range * DOJI_BODY_TO_RANGE -> CandlestickRead(0.0, 0.25, "doji")
            bodySize >= range * MIN_BODY_TO_RANGE && body > 0.0 ->
                CandlestickRead(1.0, 0.55, "bullish_momentum")
            bodySize >= range * MIN_BODY_TO_RANGE && body < 0.0 ->
                CandlestickRead(-1.0, 0.55, "bearish_momentum")
            else -> CandlestickRead(0.0, 0.0, "neutral")
        }
    }

    /** Per-minute drift contribution for the W6 ensemble member; 0.0 without a structure. */
    fun driftPerMinute(klines: List<KlineData>, realizedVolatility: Double): Double {
        val read = read(klines) ?: return 0.0
        val vol = if (realizedVolatility.isFinite() && realizedVolatility > 0.0) realizedVolatility else 0.0
        return read.direction * read.confidence * vol * DRIFT_SCALE
    }
}
