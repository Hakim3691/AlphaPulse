package dev.daemonlogic.alphapulse.engine

import dev.daemonlogic.alphapulse.data.model.CryptoAsset
import dev.daemonlogic.alphapulse.data.model.EvidenceFrame
import dev.daemonlogic.alphapulse.data.model.LiquidationContext
import kotlin.math.abs

/**
 * One measured open-interest reading for a coin.
 *
 * Spec Ref: §25 Monitoring Loop, §27 Invalidation, C-74
 */
data class OiSample(val timestampMs: Long, val openInterestUsd: Double)

/**
 * C-74 — the LIVE evidence strip is measured, never sampled from a generator.
 *
 * Why this exists
 * ---------------
 * The released build reported `OI Δ 1H 63351016.51%`, a `TAKER BUY 54%` and a funding
 * delta that nobody had measured. `FeatureEngine.buildEvidenceFrame` filled those fields
 * from `Random` (and multiplied the corpus open interest, an absolute USD value, by a
 * random factor between 0.9 and 1.1 before printing it as a percentage). The strip is
 * not decoration: `SideAgnosticInvalidation` and `BoardSurvivalMonitor` cancel boards on
 * those numbers, so a fabricated 63,351,016% open-interest delta could cancel a sound
 * board and a fabricated 54% taker share could confirm a false one.
 *
 * This object is the live-only path. It never draws a random number:
 *  - OI Δ 1H is the measured change between the sample taken about an hour ago and the
 *    newest sample, and it is *withheld* (not guessed) until a full hour of samples
 *    exists, when the newest sample is stale, or when the change is not plausible.
 *  - Basis and taker share are marked unavailable because the screen does not measure
 *    them; the frame keeps neutral placeholders that every consumer must skip.
 *  - Funding is the asset's measured funding rate, and the trap/acceptance readings are
 *    deterministic functions of it, as they always were.
 *
 * The seeded RNG in `FeatureEngine` stays for replay (C-69): a replay must be
 * reproducible, and it is labelled REPLAY, not live.
 *
 * Spec Ref: §25 Monitoring Loop, §27 Invalidation, §4 Honesty, C-74
 */
object LiveEvidence {

    /** The window the delta is measured over. */
    const val OI_WINDOW_MS = 3_600_000L

    /** A baseline sample may be this far from exactly one hour old. */
    const val OI_BASELINE_TOLERANCE_MS = 5 * 60_000L

    /** A newest sample older than this cannot describe the live book. */
    const val OI_MAX_SAMPLE_AGE_MS = 5 * 60_000L

    /**
     * Open interest moving more than this in an hour is a data fault, not a market
     * event: the feed reports a bad unit or a partial corpus, so the reading is withheld
     * rather than cancelling a board on it.
     */
    const val MAX_PLAUSIBLE_OI_DELTA_PCT = 25.0

    const val FIELD_OI_1H = "OI_DELTA_1H"
    const val FIELD_FUNDING = "FUNDING"
    const val FIELD_TAKER = "TAKER_BUY_RATIO"
    const val FIELD_BASIS = "BASIS_DELTA_BPS"
    const val FIELD_LOB_IMPBALANCE = "LOB_IMBALANCE_PCT"
    const val FIELD_ROLLING_VOLUME_DELTA = "ROLLING_VOLUME_DELTA_PCT"

    /** Neutral placeholder used where the frame's type is not nullable. */
    const val NEUTRAL_TAKER_RATIO = 0.5

    /**
     * The measured open-interest change over the last hour, or null when it cannot be
     * measured honestly.
     *
     * Given: a ring of real `(timestamp, openInterestUsd)` samples.
     * When:  a sample about an hour old and a fresh newest sample both exist.
     * Then:  the percent change between them, rounded to two decimals; otherwise null.
     */
    fun oiDelta1hPct(samples: List<OiSample>, nowMs: Long): Double? {
        val usable = samples.filter { it.openInterestUsd > 0.0 && it.timestampMs <= nowMs }
        if (usable.isEmpty()) return null

        val latest = usable.maxByOrNull { it.timestampMs } ?: return null
        if (nowMs - latest.timestampMs > OI_MAX_SAMPLE_AGE_MS) return null

        val windowStart = nowMs - OI_WINDOW_MS
        val baseline = usable.minByOrNull { abs(it.timestampMs - windowStart) } ?: return null
        if (abs(baseline.timestampMs - windowStart) > OI_BASELINE_TOLERANCE_MS) return null
        if (latest.timestampMs <= baseline.timestampMs) return null

        val deltaPct =
            (latest.openInterestUsd - baseline.openInterestUsd) / baseline.openInterestUsd * 100.0
        if (!deltaPct.isFinite()) return null
        if (abs(deltaPct) > MAX_PLAUSIBLE_OI_DELTA_PCT) return null
        return Math.round(deltaPct * 100.0) / 100.0
    }

    /**
     * Builds a live evidence frame from measurements only.
     *
     * Every field this feed cannot measure is listed in `unavailableFields`, so the UI
     * prints an em dash instead of a number and the invalidation engines skip it.
     */
    fun assemble(
        asset: CryptoAsset,
        samples: List<OiSample>,
        nowMs: Long = System.currentTimeMillis(),
        lobImbalancePct: Double = 0.0,
        rollingVolumeDeltaPct: Double = 0.0,
        takerBuyRatio: Double = NEUTRAL_TAKER_RATIO,
        oiBackfillStatus: String = "PENDING",
        backfillStatus: String? = null,
        lastOiBackfillStatus: String? = null
    ): EvidenceFrame {
        val effectiveBackfillStatus = lastOiBackfillStatus ?: backfillStatus ?: oiBackfillStatus
        val oiDelta = oiDelta1hPct(samples, nowMs)
        val unavailable = linkedSetOf<String>()
        if (oiDelta == null) unavailable += FIELD_OI_1H
        if (takerBuyRatio == NEUTRAL_TAKER_RATIO) unavailable += FIELD_TAKER
        if (asset.fundingRatePct == 0.0 || !asset.fundingRatePct.isFinite()) unavailable += FIELD_FUNDING
        unavailable += FIELD_BASIS

        val bias = asset.tacticalBias
        val acceptanceQuality = if (bias > 0) 0.72 else 0.38
        val rejectionQuality = if (bias < 0) 0.68 else 0.41
        val trapProb = when {
            abs(bias) > 70 && abs(asset.fundingRatePct) > 0.02 -> 68
            abs(bias) < 20 -> 24
            else -> 42
        }

        return EvidenceFrame(
            timestamp = nowMs,
            asset = asset.symbol,
            oiDelta1hPct = oiDelta ?: 0.0,
            fundingRateChangePct = Math.round(asset.fundingRatePct * 10000.0) / 10000.0,
            basisDeltaBps = 0.0,
            takerBuyRatio = takerBuyRatio,
            lobImbalancePct = lobImbalancePct,
            rollingVolumeDeltaPct = rollingVolumeDeltaPct,
            acceptanceQuality = acceptanceQuality,
            rejectionQuality = rejectionQuality,
            trapProbabilityPct = trapProb,
            liquidationContext = LiquidationContext.EMPTY,
            recentImpulseQuality = if (oiDelta != null) {
                "Measured from live open interest and funding"
            } else if (effectiveBackfillStatus.startsWith("FAILED") || effectiveBackfillStatus.startsWith("UNAVAILABLE")) {
                "Open interest backfill $effectiveBackfillStatus"
            } else {
                "Open interest warming up (needs a full hour of samples)"
            },
            unavailableFields = unavailable,
            oiBackfillStatus = effectiveBackfillStatus,
            backfillStatus = effectiveBackfillStatus,
            lastOiBackfillStatus = effectiveBackfillStatus
        )
    }
}
