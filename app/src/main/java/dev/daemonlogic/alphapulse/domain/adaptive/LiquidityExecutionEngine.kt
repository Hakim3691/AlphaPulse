package dev.daemonlogic.alphapulse.domain.adaptive

import dev.daemonlogic.alphapulse.domain.quant.DepthTier
import kotlin.math.abs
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
    DELAY_ENTRY("DELAY_ENTRY"),
    DETERMINISTIC("DETERMINISTIC")
}

data class LiquidityAssessment(
    val pressure: MicroPressure,
    /** Signed order-book imbalance in [-1.0, +1.0]; positive is bid-side absorption. */
    val pressureScore: Double,
    /** Adverse sweep risk in [0.0, 1.0]. */
    val sweepRisk: Double,
    val executionMode: ExecutionMode
)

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
            else -> ExecutionMode.DETERMINISTIC
        }

        return LiquidityAssessment(
            pressure = pressure,
            pressureScore = imbalance,
            sweepRisk = sweepRisk,
            executionMode = mode
        )
    }
}
