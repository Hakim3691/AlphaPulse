package dev.daemonlogic.alphapulse.domain.campaign

/**
 * §68 / Contract C-19 — the gate a campaign must pass before it may arm orders.
 *
 * Why this exists
 * ---------------
 * A campaign that is planned is only a *shape*: a bias, a ladder, a defensive board.
 * Whether it may actually place those orders depends on data that is still arriving
 * when the campaign is built — the short timeframes settle second, the ensemble models
 * mount asynchronously, and the cone hit rate is a rolling measurement that can spend
 * an afternoon below its floor. Without one gate that answers "may this campaign arm
 * right now", each of those checks ends up re-implemented at the call site, and a
 * campaign arms on a partially-warm pipeline the first time one of them is forgotten.
 *
 * The gate is deliberately a pure function of telemetry: it reads no clock, no
 * database and no network, so the dashboard can evaluate it on every tick and the
 * BDD scenarios can pin every boundary without a fixture.
 *
 * The hit-rate floor is the configured floor of [SignalEvidence] (85.0% as shipped, C-60),
 * compared inclusively: a horizon whose cone hit rate is exactly the floor is ready and one
 * basis point below it is not. The helper used to carry its own strict `> 90%` default,
 * which meant the same coin could be judged ready by one gate and unready by the other; it
 * now reads the one configuration the layered gate reads (C-57/C-58/C-60), so the two can
 * never disagree, and the refusal names whichever floor is actually in force.
 *
 * The helper stays a pure pre-check: production staging runs through
 * `ExecutionEngine.gateStaging` with the layered verdict, which holds a board whose PRICE
 * layer has not proven itself.
 *
 * Spec Ref: §68 Readiness Gate, C-19, C-57, C-58
 */

/** Where a campaign sits in its lifecycle. */
enum class CampaignLifecycleState {
    /** Built but not permitted to arm orders yet. */
    PLANNED,

    /** Every readiness condition holds; orders may be armed. */
    STAGED,

    /** Held back on purpose, independent of readiness. */
    SUPPRESSED
}

/**
 * The readiness telemetry the dashboard already has, in one immutable snapshot.
 *
 * @param settled1mCount settled 1m candles the LTF structure has consumed
 * @param settled5mCount settled 5m candles
 * @param settled15mCount settled 15m candles
 * @param settled30mCount settled 30m candles
 * @param settled1hCount settled 1h candles
 * @param readyEnsembleModels mounted ensemble members
 * @param totalEnsembleModels members the mounted tier requires
 * @param readyTsfmDockModels TSFM models whose weights are loaded
 * @param requiredTsfmDockModels TSFM models required for the current tier
 * @param horizonConeHitRatePct rolling cone hit rate per horizon id, in percent
 * @param componentAvailability §22's four readiness components as actually observed; an
 *   absent entry is unobserved and blocks staging (see [StagingPrecondition])
 */
data class AlphaPulseReadinessTelemetry(
    val settled1mCount: Int,
    val settled5mCount: Int,
    val settled15mCount: Int,
    val settled30mCount: Int,
    val settled1hCount: Int,
    val readyEnsembleModels: Int,
    val totalEnsembleModels: Int,
    val readyTsfmDockModels: Int,
    val requiredTsfmDockModels: Int = 2,
    val horizonConeHitRatePct: Map<String, Double>,
    val componentAvailability: Map<StagingComponent, ComponentAvailability> = emptyMap(),
    /** When each governing horizon's cone rate was measured, epoch millis (C-61). */
    val horizonConeMeasuredAt: Map<String, Long> = emptyMap()
) {
    /** The fast structure needs two 1m closes and one 5m close before it is stable. */
    val isLtfReady: Boolean
        get() = settled1mCount >= 2 && settled5mCount >= 1

    /** Mid timeframes: two 15m closes and one 30m close. */
    val isMtfReady: Boolean
        get() = settled15mCount >= 2 && settled30mCount >= 1

    /** High timeframes: two 30m closes and one 1h close. */
    val isHtfReady: Boolean
        get() = settled30mCount >= 2 && settled1hCount >= 1

    /** Every member of the mounted tier is mounted, and a tier is at least a tri-factor. */
    val isEnsembleReady: Boolean
        get() = readyEnsembleModels == totalEnsembleModels && totalEnsembleModels >= 3

    /** The TSFM dock holds exactly what the tier requires — no partial mounts. */
    val isTsfmDockReady: Boolean
        get() = readyTsfmDockModels == requiredTsfmDockModels

    /** §22's four-component precondition, evaluated from the observed evidence. */
    val stagingPrecondition: StagingPreconditionVerdict
        get() = StagingPrecondition.evaluate(componentAvailability)
}

/** The gate's verdict: the state the campaign may enter, and why not when it may not. */
data class GateEvaluationResult(
    val nextState: CampaignLifecycleState,
    val canArmOrders: Boolean,
    val rejectionReasons: List<String>
)

/**
 * Decides whether a planned campaign may be staged.
 *
 * @param minConeHitRateInclusivePct the floor a governing horizon must reach; defaults to
 *   the configured floor the layered gate proves a price horizon against
 */
class CampaignReadinessGate(
    val minConeHitRateInclusivePct: Double = SignalEvidence.MIN_HIT_RATE_PCT
) {

    /** The floor as it is written into a refusal, e.g. `85`. */
    private val floorLabel: String =
        if (minConeHitRateInclusivePct % 1.0 == 0.0) {
            minConeHitRateInclusivePct.toInt().toString()
        } else {
            minConeHitRateInclusivePct.toString()
        }

    /**
     * True when [ratePct] reaches the floor. Compared at basis-point precision so the
     * boundary is decided by the number the ledger measured, not by binary rounding: 85.0%
     * qualifies, 84.99% does not, and a missing measurement never passes.
     */
    private fun reachesFloor(ratePct: Double): Boolean {
        if (ratePct.isNaN()) return false
        return Math.round(ratePct * 100.0) >= Math.round(minConeHitRateInclusivePct * 100.0)
    }

    /**
     * @param telemetry the current readiness snapshot
     * @param governingHorizons the horizon ids whose cone hit rate governs this
     *   campaign — the ones the campaign's bias and ladder were derived from
     */
    fun evaluate(
        telemetry: AlphaPulseReadinessTelemetry,
        governingHorizons: List<String>,
        nowMs: Long = 0L
    ): GateEvaluationResult {
        val reasons = mutableListOf<String>()
        if (!telemetry.isLtfReady) reasons.add("LTF_NOT_READY")
        if (!telemetry.isMtfReady) reasons.add("MTF_NOT_READY")
        if (!telemetry.isHtfReady) reasons.add("HTF_NOT_READY")
        if (!telemetry.isEnsembleReady) reasons.add("ENSEMBLE_NOT_5_OF_5_READY")
        if (!telemetry.isTsfmDockReady) reasons.add("TSFM_DOCK_NOT_2_OF_2_READY")

        // §22's four named components are additional to the framework above: every one
        // must be actually observed, not merely absent from the refusal list.
        reasons.addAll(telemetry.stagingPrecondition.reasons)

        governingHorizons.forEach { horizon ->
            // C-61: the rate is only evidence while it is inside its in-force window. A
            // stale measurement is refused by name rather than compared, so a number that
            // has not been refreshed cannot pass by looking good.
            val inForce = EvidenceInForce.status(
                label = "HORIZON_${horizon}_CONE",
                measuredAt = telemetry.horizonConeMeasuredAt[horizon] ?: 0L,
                nowMs = nowMs,
                windowMinutes = Thresholds.current().inForceWindowMinutes(horizon)
            )
            if (!inForce.inForce) {
                reasons.add(inForce.reason!!)
                return@forEach
            }
            // A governing horizon with no measurement is not ready: silence from the
            // cone tracker must never be read as a passing hit rate.
            val hitRate = telemetry.horizonConeHitRatePct[horizon] ?: 0.0
            if (!reachesFloor(hitRate)) {
                reasons.add("HORIZON_${horizon}_CONE_HIT_RATE_BELOW_${floorLabel}_PCT($hitRate%)")
            }
        }

        return if (reasons.isEmpty()) {
            GateEvaluationResult(
                nextState = CampaignLifecycleState.STAGED,
                canArmOrders = true,
                rejectionReasons = emptyList()
            )
        } else {
            GateEvaluationResult(
                nextState = CampaignLifecycleState.PLANNED,
                canArmOrders = false,
                rejectionReasons = reasons
            )
        }
    }
}
