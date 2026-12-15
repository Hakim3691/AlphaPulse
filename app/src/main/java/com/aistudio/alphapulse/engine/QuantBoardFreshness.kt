package dev.daemonlogic.alphapulse.engine

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * C-81 — the §3 quant board says how old its bars are.
 *
 * Why this exists
 * ---------------
 * The board evaluates a 500-bar series at `CycleNetworkBudget.STRATEGY_INTERVAL`, which is
 * one hour. That is deliberate — MACD, Triple Screen and the 60-bar breakout need 1h
 * structure — but the card printed nothing about it, so an operator watching a 10-second
 * evaluation cycle read the unchanged signals as a stalled engine. The board now labels
 * the bar it is standing on and when the next one closes.
 *
 * Spec Ref: §74 Strategy Library, C-24, C-81
 */
data class QuantBoardFreshness(
    val asOfLabel: String,
    val nextRefreshLabel: String,
    val isStale: Boolean,
    val ageMs: Long
) {
    companion object {

        /** One hour, matching `CycleNetworkBudget.STRATEGY_INTERVAL`. */
        const val DEFAULT_INTERVAL_MS = 60L * 60L * 1000L

        private fun clock(utcMs: Long): String {
            val format = SimpleDateFormat("HH:mm", Locale.US)
            format.timeZone = TimeZone.getTimeZone("UTC")
            return format.format(Date(utcMs))
        }

        /**
         * Given: the open time of the bar the rules read, the bar interval and now.
         * When:  the board is rendered.
         * Then:  it names the bar, the next close, and whether the series is overdue.
         */
        fun of(
            lastBarOpenMs: Long,
            nowMs: Long,
            intervalMs: Long = DEFAULT_INTERVAL_MS
        ): QuantBoardFreshness {
            val interval = if (intervalMs > 0L) intervalMs else DEFAULT_INTERVAL_MS
            val nextClose = lastBarOpenMs + interval
            val age = (nowMs - lastBarOpenMs).coerceAtLeast(0L)
            val overdue = nowMs >= nextClose + interval
            return QuantBoardFreshness(
                asOfLabel = "AS OF ${clock(lastBarOpenMs)} UTC (1h bar)",
                nextRefreshLabel = if (overdue) {
                    "NEXT BAR OVERDUE"
                } else {
                    "NEXT CLOSE ${clock(nextClose)} UTC"
                },
                isStale = overdue,
                ageMs = age
            )
        }
    }
}
