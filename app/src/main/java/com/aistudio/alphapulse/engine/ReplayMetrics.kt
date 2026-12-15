package dev.daemonlogic.alphapulse.engine

import kotlin.math.abs

/**
 * C-69 — the replay's edge metric is measured, not assumed.
 *
 * The harness used to divide the candle's full excursion by itself, so "captured move
 * before confirmation" was exactly 100.0% on every run that staged a board. The metric is
 * the share of the impulse leg the candle actually retained at its close: an impulse that
 * ran 100→110 and closed at 105 captured 50%, and a candle with no excursion captured
 * nothing.
 *
 * Spec Ref: §37, C-69
 */
object ReplayMetrics {

    /** Percentage of the [open]→[extreme] excursion that [close] retained, clamped 0..100. */
    fun capturedMovePct(open: Double, close: Double, extreme: Double): Double {
        if (!open.isFinite() || !close.isFinite() || !extreme.isFinite()) return 0.0
        val excursion = abs(extreme - open)
        if (excursion <= 1e-12) return 0.0
        val retained = abs(close - open) / excursion
        if (!retained.isFinite()) return 0.0
        return Math.round(retained.coerceIn(0.0, 1.0) * 10_000.0) / 100.0
    }
}
