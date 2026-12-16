package dev.daemonlogic.alphapulse.domain.adaptive

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Market Regime Engine — a lightweight 3-state Gaussian HMM over log returns
 * (the on-device equivalent of `hmmlearn.hmm.GaussianHMM`, < 2 MB RAM).
 *
 * Each hidden state has a zero-mean Gaussian emission whose variance is its
 * volatility level. Every evaluation bar is classified into
 * [MarketRegimeState.MEAN_REVERTING], [MarketRegimeState.TRENDING] or
 * [MarketRegimeState.HIGH_VOL_CHOP]. States are always re-ranked by their
 * emission variance after a fit, so the low-variance state is mean_reverting,
 * the middle is trending and the high-variance state is high_vol_chop. Labels
 * therefore never swap on a refit.
 */
enum class MarketRegimeState(val label: String) {
    MEAN_REVERTING("mean_reverting"),
    TRENDING("trending"),
    HIGH_VOL_CHOP("high_vol_chop")
}

class MarketRegimeEngine(
    private val stateCount: Int = AdaptiveConfig.REGIME_STATES
) {

    private val means = DoubleArray(stateCount)
    private val variances = DoubleArray(stateCount) { 1.0 }
    private val counts = IntArray(stateCount)

    /** Number of fits performed since construction (or restore). */
    var refits: Int = 0
        private set

    /** True only after the engine has fitted real log-return data at least once. */
    val isReady: Boolean
        get() = refits > 0 && variances.all { it.isFinite() && it > 0.0 }

    /** User-facing state: `Ready` only after a valid fit, otherwise `Not Fitted`. */
    val statusLabel: String
        get() = if (isReady) "Ready" else "Not Fitted"

    /** The regime read for the latest fitted bar. */
    var current: MarketRegimeState = MarketRegimeState.TRENDING
        private set

    /** Emission variances in ascending rank order. */
    val stateVariances: List<Double>
        get() = (0 until stateCount).map { variances[it] }.sorted()

    /** The fixed rank-to-label map; index 0 is the lowest-variance state. */
    val labelByRank: List<MarketRegimeState>
        get() = listOf(MarketRegimeState.MEAN_REVERTING, MarketRegimeState.TRENDING, MarketRegimeState.HIGH_VOL_CHOP)

    /**
     * Fit the states on a rolling log-return window and classify the newest bar.
     *
     * The fit is deterministic: points are split by absolute return into the
     * three volatility bands, refined by a few Gaussian EM steps, then sorted by
     * emission variance. An empty or flat series leaves a safe `trending` read.
     */
    fun fit(logReturns: List<Double>): MarketRegimeState {
        val values = logReturns.filter { it.isFinite() }
        if (values.isEmpty()) {
            current = MarketRegimeState.TRENDING
            return current
        }

        // Seed the three volatility states from the absolute-return bands so the
        // ranking starts meaningful even on the first bar.
        val sortedByMagnitude = values.sortedBy { abs(it) }
        for (state in 0 until stateCount) {
            val start = state * sortedByMagnitude.size / stateCount
            val end = max(start + 1, (state + 1) * sortedByMagnitude.size / stateCount)
            val band = sortedByMagnitude.subList(start, end.coerceAtMost(sortedByMagnitude.size))
                .ifEmpty { listOf(values.first()) }
            means[state] = 0.0
            variances[state] = max(1e-12, band.sumOf { it * it } / max(1, band.size))
            counts[state] = band.size
        }

        // Refine the zero-mean Gaussian emission variances on squared returns.
        repeat(AdaptiveConfig.REGIME_REFINEMENT_PASSES) {
            val sumSquares = DoubleArray(stateCount)
            val nextCounts = IntArray(stateCount)
            for (value in values) {
                val x2 = value * value
                var best = 0
                var bestScore = Double.MAX_VALUE
                for (state in 0 until stateCount) {
                    val variance = max(variances[state], 1e-12)
                    val score = x2 / variance + ln(variance)
                    if (score < bestScore) {
                        bestScore = score
                        best = state
                    }
                }
                sumSquares[best] += x2
                nextCounts[best] += 1
            }
            for (state in 0 until stateCount) {
                if (nextCounts[state] > 0) {
                    variances[state] = max(1e-12, sumSquares[state] / nextCounts[state])
                    counts[state] = nextCounts[state]
                }
            }
        }

        // Rank states by emission variance so labels are stable across refits.
        val order = (0 until stateCount).sortedBy { variances[it] }
        val sortedMeans = DoubleArray(stateCount) { means[order[it]] }
        val sortedVariances = DoubleArray(stateCount) { variances[order[it]] }
        val sortedCounts = IntArray(stateCount) { counts[order[it]] }
        for (i in 0 until stateCount) {
            means[i] = sortedMeans[i]
            variances[i] = sortedVariances[i]
            counts[i] = sortedCounts[i]
        }

        refits += 1
        current = classify(values.last())
        return current
    }

    /** Classify one log return into the ranked regime state. */
    fun classify(logReturn: Double): MarketRegimeState {
        if (!logReturn.isFinite()) return MarketRegimeState.TRENDING
        var best = 0
        var bestScore = Double.MAX_VALUE
        for (state in 0 until stateCount) {
            val variance = max(variances[state], 1e-12)
            val score = (logReturn * logReturn) / variance + ln(variance)
            if (score < bestScore) {
                bestScore = score
                best = state
            }
        }
        return labelByRank.getOrElse(best) { MarketRegimeState.TRENDING }
    }

    /** Rolling log returns from a close series; non-positive or non-finite closes are skipped. */
    fun logReturnsFrom(closes: List<Double>): List<Double> {
        if (closes.size < 2) return emptyList()
        val returns = ArrayList<Double>(closes.size - 1)
        for (index in 1 until closes.size) {
            val previous = closes[index - 1]
            val currentClose = closes[index]
            if (previous > 0.0 && currentClose > 0.0 && previous.isFinite() && currentClose.isFinite()) {
                returns += ln(currentClose / previous)
            }
        }
        return returns
    }

    /** Realized volatility (standard deviation) of a log-return window. */
    fun realizedVolatility(logReturns: List<Double>): Double {
        val values = logReturns.filter { it.isFinite() }
        if (values.size < 2) return 0.0
        val mean = values.average()
        val variance = values.sumOf { (it - mean) * (it - mean) } / (values.size - 1)
        return sqrt(max(0.0, variance))
    }

    /** Export fitted component means/variances for persistence. */
    fun exportMeans(): DoubleArray = means.copyOf()

    /** Export fitted component variances for persistence. */
    fun exportVariances(): DoubleArray = variances.copyOf()

    /** Restore fitted components saved by [exportMeans] / [exportVariances]. */
    fun restore(restoredMeans: DoubleArray, restoredVariances: DoubleArray) {
        if (restoredMeans.size == stateCount && restoredVariances.size == stateCount) {
            for (i in 0 until stateCount) {
                means[i] = restoredMeans[i]
                variances[i] = max(1e-12, restoredVariances[i])
            }
        }
    }

}

