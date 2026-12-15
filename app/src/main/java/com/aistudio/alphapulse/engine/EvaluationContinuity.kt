package dev.daemonlogic.alphapulse.engine

import java.util.Locale
import kotlin.math.max

/**
 * C-92 — the session clock and the evaluation clock are different measurements.
 *
 * The header read `SESSION: 47:59:04` while the prediction ledger had a nine-hour hole
 * (13:17 to 22:35). Uptime was honest; the implication that analysis had been continuous
 * was not. [BackgroundEvaluationEngine] records the gap between consecutive cycles, and
 * this object turns it into one line: the length of the interruption and when work resumed.
 *
 * Spec Ref: §24 Persistent Background Engine, C-71, C-77, C-92
 */
object EvaluationContinuity {

    /** A silence shorter than this is a normal scheduling pause, not an interruption. */
    const val GAP_THRESHOLD_MS: Long = 60_000L

    /** One line about the last interruption, or null when the loop has been continuous. */
    fun label(heartbeat: BackgroundEvaluationEngine.Heartbeat, nowMs: Long): String? {
        if (!heartbeat.hasRun) return null
        if (heartbeat.lastGapMs < GAP_THRESHOLD_MS) return null
        val resumedAt = when {
            heartbeat.lastGapEndedAtMs > 0L -> heartbeat.lastGapEndedAtMs
            heartbeat.lastCycleAtMs > 0L -> heartbeat.lastCycleAtMs
            else -> nowMs
        }
        return "EVAL GAP ${formatDuration(heartbeat.lastGapMs)} · RESUMED ${formatClock(resumedAt)} UTC"
    }

    /** `9h00m`, `12m`, `1h05m` — never a decimal hour. */
    fun formatDuration(durationMs: Long): String {
        val totalMinutes = max(0L, durationMs) / 60_000L
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return if (hours > 0) String.format(Locale.US, "%dh%02dm", hours, minutes)
        else String.format(Locale.US, "%dm", minutes)
    }

    private fun formatClock(atMs: Long): String {
        val calendar = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"))
        calendar.timeInMillis = atMs
        return String.format(
            Locale.US,
            "%02d:%02d",
            calendar.get(java.util.Calendar.HOUR_OF_DAY),
            calendar.get(java.util.Calendar.MINUTE)
        )
    }
}
