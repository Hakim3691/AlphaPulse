package dev.daemonlogic.alphapulse.domain.adaptive

import dev.daemonlogic.alphapulse.domain.quant.DepthTier
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Short-term order-book micro-pressure read by the Liquidity Execution Engine. */
enum class MicroPressure(val label: String) {
    BID_ABSORPTION("bid_absorption"),
    ASK_PRESSURE("ask_pressure"),
    NEUTRAL("neutral")
}

/** Recommended execution mode for the next order. */
enum class ExecutionMode(val label: String) {
    PASSIVE_MAKER("PASSIVE_MAKER"),
    CROSS_SPREAD("CROSS_SPREAD"),
    DELAY_ENTRY("DELAY_ENTRY")
}

data class LiquidityAssessment(
    val pressure: MicroPressure,
    /** Signed order-book imbalance in [-1.0, +1.0]; positive is bid-side absorption. */
    val pressureScore: Double,
    /** Adverse sweep risk in [0.0, 1.0]. */
    val sweepRisk: Double,
    val executionMode: ExecutionMode
)

/** The order-placement decision derived from one live L2 snapshot. */
enum class LiquidityPlacementMode {
    PASSIVE_MAKER,
    CROSS_SPREAD,
    DELAY_ENTRY
}

/**
 * One explicit execution policy for live order placement.
 *
 * It carries the book context the order router needs to choose a resting post-only
 * order, a marketable spread-crossing order, or a re-validated delay. [bookValid]
 * is false when the book is missing, stale, crossed or non-finite, so no consumer
 * can mistake an absent book for a CROSS_SPREAD decision.
 */
data class LiquidityExecutionPolicy(
    val symbol: String,
    val mode: LiquidityPlacementMode,
    val assessedAtMs: Long,
    val referencePrice: Double?,
    val bestBid: Double?,
    val bestAsk: Double?,
    val spreadPct: Double?,
    val bidDepthUsd: Double,
    val askDepthUsd: Double,
    val pressure: MicroPressure,
    val fundingRatePct: Double?,
    val bookValid: Boolean,
    val reason: String? = null
) {
    val isLive: Boolean get() = bookValid && mode != LiquidityPlacementMode.DELAY_ENTRY

    companion object {
        fun unavailable(symbol: String, atMs: Long, reason: String): LiquidityExecutionPolicy =
            LiquidityExecutionPolicy(
                symbol = symbol,
                mode = LiquidityPlacementMode.DELAY_ENTRY,
                assessedAtMs = atMs,
                referencePrice = null,
                bestBid = null,
                bestAsk = null,
                spreadPct = null,
                bidDepthUsd = 0.0,
                askDepthUsd = 0.0,
                pressure = MicroPressure.NEUTRAL,
                fundingRatePct = null,
                bookValid = false,
                reason = reason
            )
    }
}

/**
 * Liquidity Execution Engine — the on-device DeepLOB consumer.
 *
 * It reads the same Level-2 depth snapshot the rest of the evaluation cycle
 * reads (`DepthTier` bids and asks) and returns a micro-pressure state and an
 * execution-mode recommendation. The heavy DeepLOB CNN-LSTM graph lives in the
 * packaged Python module (`liquidity_execution_engine.py`); this path is the
 * deterministic, always-available reader so the execution mode is present even
 * when only the APK is installed.
 *
 *  - BID_ABSORPTION / ASK_PRESSURE: one side carries most of the quoted notional.
 *  - PASSIVE_MAKER: clear resting absorption and low sweep risk, so join the book.
 *  - CROSS_SPREAD: balanced, deep book with no directional edge, so take the spread.
 *  - DELAY_ENTRY: shallow book or high adverse sweep risk, so wait for liquidity.
 */
object LiquidityExecutionEngine {

    const val MODEL_ID: String = AdaptiveConfig.LIQUIDITY_MODEL_ID

    /** Build the live placement policy, rejecting missing/crossed/stale books explicitly. */
    fun policy(
        symbol: String,
        bids: List<DepthTier>,
        asks: List<DepthTier>,
        nowMs: Long,
        observedAtMs: Long,
        referencePrice: Double?,
        fundingRatePct: Double? = null
    ): LiquidityExecutionPolicy {
        val cleanBids = bids.filter { it.price.isFinite() && it.price > 0.0 && it.quantity.isFinite() && it.quantity > 0.0 }
        val cleanAsks = asks.filter { it.price.isFinite() && it.price > 0.0 && it.quantity.isFinite() && it.quantity > 0.0 }
        val bestBid = cleanBids.maxOfOrNull { it.price }
        val bestAsk = cleanAsks.minOfOrNull { it.price }
        val reference = referencePrice?.takeIf { it.isFinite() && it > 0.0 }
            ?: listOfNotNull(bestBid, bestAsk).average().takeIf { it.isFinite() && it > 0.0 }
        val reason = when {
            symbol.isBlank() -> "Missing symbol"
            nowMs - observedAtMs > AdaptiveConfig.LIQUIDITY_SNAPSHOT_MAX_AGE_MS -> "L2 snapshot is stale"
            observedAtMs > nowMs + AdaptiveConfig.LIQUIDITY_SNAPSHOT_MAX_AGE_MS -> "L2 snapshot timestamp is in the future"
            cleanBids.size < AdaptiveConfig.L2_MIN_BOOK_LEVELS || cleanAsks.size < AdaptiveConfig.L2_MIN_BOOK_LEVELS ->
                "L2 book is thin"
            bestBid == null || bestAsk == null -> "L2 book is missing"
            bestBid >= bestAsk -> "L2 book is crossed or locked"
            reference == null -> "Reference price is missing"
            else -> null
        }
        val bidDepth = cleanBids.sumOf { it.price * it.quantity }
        val askDepth = cleanAsks.sumOf { it.price * it.quantity }
        if (reason != null) {
            return LiquidityExecutionPolicy(
                symbol = symbol,
                mode = LiquidityPlacementMode.DELAY_ENTRY,
                assessedAtMs = nowMs,
                referencePrice = reference,
                bestBid = bestBid,
                bestAsk = bestAsk,
                spreadPct = null,
                bidDepthUsd = bidDepth,
                askDepthUsd = askDepth,
                pressure = MicroPressure.NEUTRAL,
                fundingRatePct = fundingRatePct?.takeIf { it.isFinite() },
                bookValid = false,
                reason = reason
            )
        }
        val assessment = assess(cleanBids, cleanAsks)
        val mid = (bestBid!! + bestAsk!!) / 2.0
        val spreadPct = (bestAsk - bestBid) / mid * 100.0
        val mode = when (assessment.executionMode) {
            ExecutionMode.PASSIVE_MAKER -> LiquidityPlacementMode.PASSIVE_MAKER
            ExecutionMode.CROSS_SPREAD -> LiquidityPlacementMode.CROSS_SPREAD
            ExecutionMode.DELAY_ENTRY -> LiquidityPlacementMode.DELAY_ENTRY
        }
        return LiquidityExecutionPolicy(
            symbol = symbol,
            mode = mode,
            assessedAtMs = nowMs,
            referencePrice = reference ?: mid,
            bestBid = bestBid,
            bestAsk = bestAsk,
            spreadPct = spreadPct,
            bidDepthUsd = bidDepth,
            askDepthUsd = askDepth,
            pressure = assessment.pressure,
            fundingRatePct = fundingRatePct?.takeIf { it.isFinite() },
            bookValid = true,
            reason = if (mode == LiquidityPlacementMode.DELAY_ENTRY) {
                "L2 pressure requires delayed entry (${assessment.executionMode.label})"
            } else null
        )
    }

    fun assess(bids: List<DepthTier>, asks: List<DepthTier>): LiquidityAssessment {
        val bidNotional = bids.filter { it.price > 0.0 && it.quantity > 0.0 }.sumOf { it.price * it.quantity }
        val askNotional = asks.filter { it.price > 0.0 && it.quantity > 0.0 }.sumOf { it.price * it.quantity }
        val total = bidNotional + askNotional

        if (total <= 0.0 ||
            bids.size < AdaptiveConfig.L2_MIN_BOOK_LEVELS ||
            asks.size < AdaptiveConfig.L2_MIN_BOOK_LEVELS
        ) {
            return LiquidityAssessment(
                pressure = MicroPressure.NEUTRAL,
                pressureScore = 0.0,
                sweepRisk = 1.0,
                executionMode = ExecutionMode.DELAY_ENTRY
            )
        }

        val imbalance = ((bidNotional - askNotional) / total).coerceIn(-1.0, 1.0)
        val pressure = when {
            imbalance >= AdaptiveConfig.L2_IMBALANCE_THRESHOLD -> MicroPressure.BID_ABSORPTION
            imbalance <= -AdaptiveConfig.L2_IMBALANCE_THRESHOLD -> MicroPressure.ASK_PRESSURE
            else -> MicroPressure.NEUTRAL
        }

        val depthScore = min(1.0, (bids.size + asks.size) / (2.0 * AdaptiveConfig.L2_MIN_BOOK_LEVELS))
        val thinness = (1.0 - depthScore).coerceIn(0.0, 1.0)
        val sweepRisk = (abs(imbalance) * AdaptiveConfig.L2_SWEEP_IMBALANCE_WEIGHT +
            thinness * AdaptiveConfig.L2_SWEEP_THINNESS_WEIGHT).coerceIn(0.0, 1.0)

        val mode = when {
            sweepRisk >= AdaptiveConfig.L2_SWEEP_RISK_THRESHOLD -> ExecutionMode.DELAY_ENTRY
            pressure == MicroPressure.BID_ABSORPTION || pressure == MicroPressure.ASK_PRESSURE ->
                ExecutionMode.PASSIVE_MAKER
            else -> ExecutionMode.CROSS_SPREAD
        }

        return LiquidityAssessment(
            pressure = pressure,
            pressureScore = imbalance,
            sweepRisk = sweepRisk,
            executionMode = mode
        )
    }
}
