package dev.daemonlogic.alphapulse.ui

import dev.daemonlogic.alphapulse.engine.ReplayEngine
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * C-69 — replay output is a formatted measurement, and a replay that did not run says so.
 *
 * The tab printed raw doubles (`55.52421719758534%`, `$-3182.79`) and rendered nothing
 * when the history was too short, so a refused replay looked like a broken button. Every
 * number the tab shows goes through here, a non-finite value reads `—`, and the notice
 * names the coin, the sample it has and the sample it needs.
 *
 * Spec Ref: §37, §72, C-69
 */
object ReplayPresentation {

    private const val UNAVAILABLE = "—"

    fun percent(value: Double): String = decimal(value, "%")

    fun seconds(value: Double): String = decimal(value, " sec")

    fun usd(value: Double): String {
        if (!value.isFinite()) return UNAVAILABLE
        val magnitude = DecimalFormat(
            "#,##0.00",
            DecimalFormatSymbols(Locale.US)
        ).format(Math.abs(value))
        val sign = if (value < 0) "-" else ""
        return "$sign$$magnitude"
    }

    /**
     * Why a replay cannot produce numbers, or null when it can.
     *
     * An unadmitted coin is refused before its history is even read, because replaying a
     * coin the screen never admitted was how the seed's numbers reached the audit tab.
     */
    fun notice(
        symbol: String,
        insufficientHistory: Boolean,
        candleCount: Int,
        minimumCandles: Int,
        symbolAdmitted: Boolean
    ): String? = when {
        !symbolAdmitted ->
            "$symbol is not in the admitted universe; the replay is held until the screen admits it."
        insufficientHistory ->
            "$symbol has only $candleCount persisted 1h candles; a replay needs at least $minimumCandles."
        else -> null
    }

    /** A replay's headline line, used where the tab needs one sentence rather than a row. */
    fun headline(result: ReplayEngine.ReplayResult): String =
        "${result.metrics.replayedCampaigns} boards · " +
            "${result.metrics.filledSliceCount} fills · " +
            "${usd(result.metrics.totalPnlUsd)}"

    /** True when [result] carries no measurement worth displaying. */
    fun isEmpty(result: ReplayEngine.ReplayResult?): Boolean =
        result == null || result.insufficientHistory

    private fun decimal(value: Double, suffix: String): String {
        if (!value.isFinite()) return UNAVAILABLE
        return String.format(Locale.US, "%.2f%s", value, suffix)
    }
}
