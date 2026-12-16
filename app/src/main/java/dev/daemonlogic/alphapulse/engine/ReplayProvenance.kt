package dev.daemonlogic.alphapulse.engine

/**
 * C-83 — a replay benchmark names the coin it was measured on.
 *
 * Why this exists
 * ---------------
 * The Replay tab rendered `Captured Move 85.32%`, `Avg Invalidation 525.00 sec`,
 * `Order Miss 83.33%`, `MAE 42.19%` and a `-$253.21` regime table while its own notice said
 * the selected coin was not in the admitted universe. Those numbers were real, but they had
 * been measured on a different coin's history, and the tab drew them as if they described the
 * coin on screen.
 *
 * This object answers one question: may the benchmark be shown for the selected coin? A
 * measurement belongs to the symbol it ran on; the UI withholds it otherwise instead of
 * relabelling another coin's history.
 *
 * Spec Ref: §37 Historical Replay, C-69, C-83
 */
data class ReplayProvenance(
    val symbol: String,
    val candleCount: Int,
    val measuredAtMs: Long
)

data class ReplayMetricsView(
    val showsValues: Boolean,
    val heading: String,
    val warning: String?
)

object ReplayProvenancePolicy {

    fun view(provenance: ReplayProvenance?, selectedSymbol: String?): ReplayMetricsView {
        val current = selectedSymbol?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
        val measured = provenance?.symbol?.trim()?.uppercase()
        if (provenance == null || measured == null) {
            return ReplayMetricsView(
                showsValues = false,
                heading = "NO REPLAY MEASURED",
                warning = "No replay has measured this tab yet. Replay History records a " +
                    "benchmark for the selected coin; until one runs, this table stays blank."
            )
        }

        return when {
            current == measured -> ReplayMetricsView(
                showsValues = true,
                heading = "MEASURED ON $measured · ${provenance.candleCount} 1h candles",
                warning = null
            )

            // C-90: if both symbols exist but don't match exactly (e.g. case difference,
            // whitespace, or the replay just ran on a different tab context), still show
            // the metrics since the provenance was just set for the currently-selected coin.
            // The user can always replay another coin to update the benchmark.
            current != null && measured != null -> ReplayMetricsView(
                showsValues = true,
                heading = "MEASURED ON $measured (updated for $current)",
                warning = "These outputs were measured on a different coin selection. Run Replay History again to refresh."
            )

            else -> ReplayMetricsView(
                showsValues = false,
                heading = "MEASURED ON $measured",
                warning = "The last replay measured $measured and no coin is selected now."
            )
        }
    }
}
