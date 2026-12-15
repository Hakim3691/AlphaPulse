package dev.daemonlogic.alphapulse.engine

/**
 * C-78 — the header states where the universe came from, and why.
 *
 * Why this exists
 * ---------------
 * The header rendered `OFFLINE SEED` from `isLiveUniverse` alone, which was also the
 * trading-admission gate (C-70). The two questions are different:
 *  - "may I stage a board for this coin?" is the gate, and stays exactly as C-70 defined it;
 *  - "what is the universe on screen?" is provenance, and needs to say *how many* screened
 *    coins proved themselves, because a screen that admits 3 of 12 is neither live nor
 *    offline — the operator saw `OFFLINE SEED` beside `Ready` and 3/9 active strategies and
 *    reasonably concluded the app was broken.
 *
 * This object is the second question only. `isLiveUniverse` is not repurposed: admission
 * still asks `TradingAdmission`, and this label never admits anything.
 *
 * Spec Ref: §4 Honesty, §22 Readiness, C-57/C-58, C-70, C-78
 */
enum class UniverseProvenance {
    /** No screen has produced anything yet. */
    EMPTY,

    /** Every screened coin failed its proof filter: the app is showing the seed. */
    SEED,

    /** Some screened coins proved themselves; the rest are withheld. */
    PARTIAL,

    /** Every screened coin proved itself against its own settlements. */
    LIVE
}

data class UniverseStatus(
    val provenance: UniverseProvenance,
    val provenCount: Int,
    val screenedCount: Int,
    val label: String,
    val reason: String
) {
    /**
     * Whether any coin can be traded at all. This mirrors the admission gate's outcome
     * for display only; `TradingAdmission` remains the authority.
     */
    val admitsTrading: Boolean get() = provenCount > 0
}

object UniverseProvenancePolicy {

    fun assess(
        screenedCount: Int,
        provenCount: Int,
        universeIsLive: Boolean
    ): UniverseStatus {
        val screened = screenedCount.coerceAtLeast(0)
        val proven = provenCount.coerceIn(0, screened)
        return when {
            screened == 0 -> UniverseStatus(
                provenance = UniverseProvenance.EMPTY,
                provenCount = 0,
                screenedCount = 0,
                label = "NO UNIVERSE",
                reason = "No coin has been screened yet."
            )

            !universeIsLive || proven == 0 -> UniverseStatus(
                provenance = UniverseProvenance.SEED,
                provenCount = proven,
                screenedCount = screened,
                label = "OFFLINE SEED $proven/$screened",
                reason = "$proven of $screened screened coins proved their forecasts; " +
                    "the seed universe is on screen and nothing is tradable."
            )

            proven < screened -> UniverseStatus(
                provenance = UniverseProvenance.PARTIAL,
                provenCount = proven,
                screenedCount = screened,
                label = "PARTIAL LIVE $proven/$screened",
                reason = "$proven of $screened screened coins proved their forecasts; " +
                    "the other ${screened - proven} are withheld."
            )

            else -> UniverseStatus(
                provenance = UniverseProvenance.LIVE,
                provenCount = proven,
                screenedCount = screened,
                label = "LIVE DATA $proven/$screened",
                reason = "All $screened screened coins proved their forecasts."
            )
        }
    }
}
