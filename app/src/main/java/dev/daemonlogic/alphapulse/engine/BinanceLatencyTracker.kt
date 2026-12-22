package dev.daemonlogic.alphapulse.engine

import java.util.ArrayDeque
import dev.daemonlogic.alphapulse.engine.HardwareDiagnosticsProvider.Companion.LatencyState

/**
 * Rolling/EWMA classifier for Binance ping latency.
 *
 * Replaces single-sample spike flapping with a smoothed value over a small
 * window, producing distinct OK / ELEVATED / SPIKE / UNREACHABLE states.
 */
class BinanceLatencyTracker(
    private val windowSize: Int = 5,
    private val alpha: Double = 0.3,
    private val okMs: Long = HardwareDiagnosticsProvider.BINANCE_LATENCY_OK_MS,
    private val spikeMs: Long = SessionSecurityManager.LATENCY_SPIKE_BINANCE_MS
) {
    private val samples = ArrayDeque<Long>(windowSize)
    private var ewma: Double? = null

    val smoothedMs: Long get() = (ewma ?: 0.0).toLong()

    fun record(sampleMs: Long): LatencyState {
        if (sampleMs >= HardwareDiagnosticsProvider.RATE_LIMITED_LATENCY_MS) {
            samples.clear()
            ewma = null
            return LatencyState.UNREACHABLE
        }
        samples.addLast(sampleMs)
        if (samples.size > windowSize) samples.removeFirst()
        ewma = if (ewma == null) sampleMs.toDouble() else alpha * sampleMs + (1.0 - alpha) * ewma!!
        val smoothed = ewma!!
        return when {
            smoothed > spikeMs -> LatencyState.SPIKE
            smoothed > okMs -> LatencyState.ELEVATED
            else -> LatencyState.OK
        }
    }

    fun reset() {
        samples.clear()
        ewma = null
    }
}