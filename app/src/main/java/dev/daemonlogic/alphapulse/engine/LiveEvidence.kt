package dev.daemonlogic.alphapulse.engine

import dev.daemonlogic.alphapulse.data.model.CryptoAsset
import dev.daemonlogic.alphapulse.data.model.EvidenceFrame
import dev.daemonlogic.alphapulse.data.model.LiquidationContext
import kotlin.math.abs

data class OiSample(val timestampMs: Long, val openInterestUsd: Double)

object LiveEvidence {

    const val OI_WINDOW_MS = 3_600_000L
    const val OI_BASELINE_TOLERANCE_MS = 5 * 60_000L
    const val OI_MAX_SAMPLE_AGE_MS = 5 * 60_000L
    const val MAX_PLAUSIBLE_OI_DELTA_PCT = 25.0

    const val FIELD_OI_1H = "OI_DELTA_1H"
    const val FIELD_FUNDING = "FUNDING"
    const val FIELD_TAKER = "TAKER_BUY_RATIO"
    const val FIELD_BASIS = "BASIS_DELTA_BPS"
    const val FIELD_LOB_IMPBALANCE = "LOB_IMBALANCE_PCT"
    const val FIELD_ORDER_BOOK_SPREAD = "ORDER_BOOK_SPREAD_PCT"
    const val FIELD_ROLLING_VOLUME_DELTA = "ROLLING_VOLUME_DELTA_PCT"

    const val NEUTRAL_TAKER_RATIO = 0.5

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

    fun oiUnavailableReason(samples: List<OiSample>, nowMs: Long): String {
        val usable = samples.filter { it.openInterestUsd > 0.0 && it.timestampMs <= nowMs }
        if (usable.isEmpty()) return "Missing samples for the selected coin"
        val latest = usable.maxByOrNull { it.timestampMs }
        if (latest == null || nowMs - latest.timestampMs > OI_MAX_SAMPLE_AGE_MS) return "Latest sample stale"
        val windowStart = nowMs - OI_WINDOW_MS
        val baseline = usable.minByOrNull { abs(it.timestampMs - windowStart) }
        val baselineOk = baseline != null && abs(baseline.timestampMs - windowStart) <= OI_BASELINE_TOLERANCE_MS
        if (!baselineOk) {
            val span = latest.timestampMs - (usable.minByOrNull { it.timestampMs }?.timestampMs ?: latest.timestampMs)
            return if (span < OI_WINDOW_MS / 2 || usable.size < 2) {
                "Genuine warmup / insufficient history"
            } else {
                "Daily fallback only (cannot satisfy the ±5 min 1-hour baseline)"
            }
        }
        if (latest.timestampMs <= baseline!!.timestampMs) return "Genuine warmup / insufficient history"
        val deltaPct = (latest.openInterestUsd - baseline.openInterestUsd) / baseline.openInterestUsd * 100.0
        if (!deltaPct.isFinite() || abs(deltaPct) > MAX_PLAUSIBLE_OI_DELTA_PCT) {
            return "Delta outside plausibility bounds (>25% cap)"
        }
        return "Genuine warmup / insufficient history"
    }

    fun assemble(
        asset: CryptoAsset,
        samples: List<OiSample>,
        nowMs: Long = System.currentTimeMillis(),
        lobImbalancePct: Double = 0.0,
        rollingVolumeDeltaPct: Double? = null,
        takerBuyRatio: Double? = null,
        oiBackfillStatus: String = "PENDING",
        backfillStatus: String? = null,
        lastOiBackfillStatus: String? = null,
        fundingAvailable: Boolean? = null,
        hasFunding: Boolean? = null,
        fundingFetched: Boolean? = null,
        fundingSampleAvailable: Boolean? = null,
        takerMeasured: Boolean? = null,
        takerAvailable: Boolean? = null,
        hasTakerData: Boolean? = null,
        sourceProvenance: Map<String, String> = emptyMap(),
        fundingSource: String? = null,
        openInterestSource: String? = null
    ): EvidenceFrame {
        val effectiveBackfillStatus = lastOiBackfillStatus ?: backfillStatus ?: oiBackfillStatus
        val oiDelta = oiDelta1hPct(samples, nowMs)
        val unavailable = linkedSetOf<String>()
        if (oiDelta == null) unavailable += FIELD_OI_1H
        val effectiveTaker = takerBuyRatio ?: NEUTRAL_TAKER_RATIO
        val takerIsMeasured = when {
            takerMeasured != null -> takerMeasured
            takerAvailable != null -> takerAvailable
            hasTakerData != null -> hasTakerData
            takerBuyRatio != null -> true
            asset.takerBuyRatio != 0.0 -> true
            else -> asset.takerBuyFetched
        }
        if (!takerIsMeasured) unavailable += FIELD_TAKER
        val fundingFlag = fundingAvailable ?: hasFunding ?: fundingFetched ?: fundingSampleAvailable ?: asset.fundingFetched
        val fundingAvailableResolved = fundingFlag || (asset.fundingRatePct != 0.0 && asset.fundingRatePct.isFinite())
        if (!fundingAvailableResolved) unavailable += FIELD_FUNDING
        unavailable += FIELD_BASIS
        val effectiveRollingVolumeDelta = rollingVolumeDeltaPct ?: 0.0
        if (rollingVolumeDeltaPct == null) unavailable += FIELD_ROLLING_VOLUME_DELTA

        val bias = asset.tacticalBias
        val acceptanceQuality = if (bias > 0) 0.72 else 0.38
        val rejectionQuality = if (bias < 0) 0.68 else 0.41
        val trapIsHeuristic = abs(bias) < 20
        val trapProb = when {
            abs(bias) > 70 && abs(asset.fundingRatePct) > 0.02 -> 68
            abs(bias) < 20 -> 24
            else -> 42
        }
        val trapSource = if (trapIsHeuristic) "RULE_FALLBACK" else "MEASURED"
        val warmupReason = if (oiDelta == null) oiUnavailableReason(samples, nowMs) else ""

        return EvidenceFrame(
            timestamp = nowMs,
            asset = asset.symbol,
            oiDelta1hPct = oiDelta ?: 0.0,
            fundingRateChangePct = Math.round(asset.fundingRatePct * 10000.0) / 10000.0,
            basisDeltaBps = 0.0,
            takerBuyRatio = effectiveTaker,
            lobImbalancePct = lobImbalancePct,
            rollingVolumeDeltaPct = effectiveRollingVolumeDelta,
            acceptanceQuality = acceptanceQuality,
            rejectionQuality = rejectionQuality,
            trapProbabilityPct = trapProb,
            liquidationContext = LiquidationContext.EMPTY,
            recentImpulseQuality = if (oiDelta != null) {
                "Measured from live open interest and funding"
            } else if (effectiveBackfillStatus.startsWith("FAILED") || effectiveBackfillStatus.startsWith("UNAVAILABLE")) {
                "Open interest backfill $effectiveBackfillStatus"
            } else {
                warmupReason
            },
            unavailableFields = unavailable,
            oiBackfillStatus = effectiveBackfillStatus,
            backfillStatus = effectiveBackfillStatus,
            lastOiBackfillStatus = effectiveBackfillStatus,
            oiWarmupReason = warmupReason,
            oiDeltaReason = warmupReason,
            trapProbabilitySource = trapSource,
            trapMeasured = !trapIsHeuristic,
            isTrapMeasured = !trapIsHeuristic,
            trapProbabilityMeasured = !trapIsHeuristic,
            trapSource = trapSource,
            trapProbabilityBasis = trapSource,
            sourceProvenance = sourceProvenance,
            fundingSource = fundingSource ?: if (fundingAvailableResolved) "BINANCE_REST" else "UNAVAILABLE",
            openInterestSource = openInterestSource ?: if (oiDelta != null) "BINANCE_REST" else "UNAVAILABLE"
        )
    }
}
