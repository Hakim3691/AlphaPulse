package dev.daemonlogic.alphapulse.engine

import kotlin.math.min

/**
 * C-93 — an unearned readiness badge says how many settlements it still needs.
 *
 * The header showed only `LTF Ready` and grey MTF/HTF after 45 hours of uptime. The tiers
 * were not broken: they had fewer than ten settled forecasts, and the badge never said so.
 *
 * Spec Ref: §22 Per-Horizon Readiness, C-93
 */
object ReadinessProgress {

    /** The tier gate's minimum settled forecasts, as `AlphaPulseViewModel` applies it. */
    const val REQUIRED_SAMPLES: Int = 10

    fun badge(
        tier: String,
        ready: Boolean,
        settled: Int,
        required: Int = REQUIRED_SAMPLES
    ): String = if (ready) "$tier Ready" else "$tier ${min(settled, required)}/$required"
}
