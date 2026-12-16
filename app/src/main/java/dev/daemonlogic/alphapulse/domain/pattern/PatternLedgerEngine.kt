package dev.daemonlogic.alphapulse.domain.pattern

import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

/**
 * One row of the secondary Pattern Prediction & Learning Ledger.
 *
 * Field names follow the directive's `PatternLedgerEntry`, flattened: the nested
 * `predictedPattern { id, name, category, confidence }` is four columns so the row is
 * queryable and exportable without parsing a blob.
 *
 * Spec Ref: Directive §4 State Schema
 */
data class PatternLedgerEntry(
    /** Stable key: asset + horizon + phase-locked target boundary. */
    val id: String,
    /** Base asset, e.g. `VVV`. */
    val asset: String,
    /** `1m` | `5m` | `15m` | `30m` | `1h`. */
    val horizon: String,
    /** Expiration timestamp in epoch millis; rendered `HH:mm:ss`. */
    val targetTime: Long,
    val issuedTimestamp: Long,
    val predictedPatternId: String,
    val predictedPatternName: String,
    /** `Bullish Reversal` | `Bearish Reversal` | `Continuation`. */
    val predictedCategory: String,
    /** Normalized probability in [0.00, 1.00]. */
    val confidence: Double,
    /** Audited formation at the boundary, or null while unsettled. */
    val realizedPattern: String? = null,
    /** Categorical cross-entropy at settlement, or null. */
    val fitLoss: Double? = null,
    /** `Pending` | `Evaluating` | `Settled`. */
    val status: String,
    /** The SGD callback state, e.g. `SGD Step: +w_reinforce (Loss: 0.41)`. */
    val sgdAction: String,
    val settled: Boolean = false,
    /** Mounted TSFMs that contributed to this prediction: `chronos+timesfm`, `chronos`, `timesfm`, or empty. */
    val tsfmProvider: String = "",
    /** The ensemble's weighted median move over this horizon, in percent of spot. */
    val tsfmDriftPct: Double = 0.0,
    /** True when the ensemble confirmed the formation, false when it contradicted it, null when undecidable. */
    val tsfmAligned: Boolean? = null,
    /** True when the prediction is within the confidence cone. */
    val inCone: Boolean = false,
    /**
     * C-72: where the sequence stood when the row was issued, e.g. `2/3`; `1/1` means the
     * formation was complete. Issue-time evidence only — the v9 table has no column for it, so
     * a row re-read from Room reports null (unknown) instead of claiming a completed `1/1`.
     */
    val slotLabel: String? = null,
    /**
     * C-72: structural fit of the candles that had printed (the geometry part). Null when the
     * row was re-read from Room: it is not persisted, and 0.00 would read as a measured fit.
     */
    val slotFit: Double? = null,
    /** C-73: the models' probability for the remaining candles, null when none scored. */
    val mlProbability: Double? = null,
    /** C-73: one minus the gap between the two models' probabilities, null when one model. */
    val mlAgreement: Double? = null,
    /** C-73: age of the oldest contributing forecast, in millis. */
    val mlStalenessMs: Long? = null,
    /** C-73: contributing shares against the nominal mounted share. */
    val weightHealth: Double? = null
)

/** Result of settling one entry. */
data class PatternSettlement(
    val entry: PatternLedgerEntry,
    val realized: PatternMatch?,
    val fitLoss: Double?,
    val step: PatternSgdStep?
)

/**
 * Issues, settles and grades pattern predictions.
 *
 * Why this exists
 * ---------------
 * The price ledger already settles a forecast against a realized price. Patterns need the
 * same discipline against realized *geometry*: freeze the prediction at the horizon
 * boundary, re-run the deterministic classifier on the closed bars, score the miss with
 * categorical cross-entropy and take one SGD step. Keeping that in one pure object means
 * the ledger can be exercised over synthetic candles, with no clock, network or database.
 *
 * Target times use the price ledger's phase-locked formula
 * (`floor(now/60s) + horizon minutes`), so both tables count down to the same boundary for
 * the same asset — the directive's "synchronized horizon clocks".
 *
 * Spec Ref: Directive §1 Dual Ledger, §2 Horizon Mapping, §4 SGD Pipeline
 */
object PatternLedgerEngine {

    const val STATUS_PENDING = "Pending"
    const val STATUS_EVALUATING = "Evaluating"
    const val STATUS_SETTLED = "Settled"
    const val STATUS_SUPERSEDED = "Superseded"

    /** Recorded when the boundary produced no auditable formation. */
    const val NO_PATTERN = "None"

    /** Recorded on a row whose settlement produced no usable ground truth. */
    const val SGD_SKIPPED = "SGD Skip: no realized pattern"

    /** Recorded in `tsfmProvider` when no mounted model produced a forecast. */
    const val NO_MODEL = ""

    /** The phase-locked expiry the price ledger uses for the same horizon. */
    fun targetTimestamp(nowMs: Long, horizon: PatternHorizon): Long =
        ((nowMs / 60_000L) + horizon.minutes) * 60_000L

    /** Deterministic key; a re-issue inside the same candle replaces rather than duplicates. */
    fun idOf(symbol: String, horizon: PatternHorizon, targetTime: Long): String =
        "$symbol-${horizon.id}-$targetTime"

    /**
     * Roll [candles] into [horizon] bars.
     *
     * Buckets are aligned to the epoch, which is how exchanges align their own bars, so a
     * series already at the horizon's interval passes through unchanged.
     */
    fun aggregate(candles: List<PatternCandle>, horizon: PatternHorizon): List<PatternCandle> {
        if (candles.isEmpty()) return emptyList()
        val bucketMs = horizon.durationMs
        val buckets = LinkedHashMap<Long, MutableList<PatternCandle>>()
        for (candle in candles) {
            val bucket = candle.openTime / bucketMs
            buckets.getOrPut(bucket) { mutableListOf() }.add(candle)
        }
        return buckets.map { (bucket, bars) ->
            PatternCandle(
                openTime = bucket * bucketMs,
                open = bars.first().open,
                high = bars.maxOf { it.high },
                low = bars.minOf { it.low },
                close = bars.last().close,
                volume = bars.sumOf { it.volume }
            )
        }
    }

    /** Fewer than two bars: there is no sequence to align at all. */
    const val SKIP_TOO_SHORT = "fewer than two bars"

    /**
     * Two or more bars, but no taxonomy sequence is developing in them. The 1h structures
     * (double top, wedges, triangles, head-and-shoulders) are break-of-level patterns with no
     * slot template, so on that horizon this is the only outcome a forming row can have.
     */
    const val SKIP_NO_FORMATION = "no aligned formation"

    /**
     * One run of the issuing path.
     *
     * [entry] is the row that was written, or null. When it is null, [skip] says why and —
     * where a sequence existed — [stage] and [composite] carry what was considered. That is
     * what makes "the floor refused this sequence" separable from "nothing was forming" in
     * the audit log, instead of both looking like an absent row.
     */
    data class PatternIssueAttempt(
        val entry: PatternLedgerEntry?,
        val stage: PatternStage?,
        val composite: PatternComposite.Result?,
        val skip: String?
    ) {
        val issued: Boolean get() = entry != null
    }

    /**
     * Issue a prediction for [horizon], or null when no row is claimed.
     *
     * Returning null is deliberate: the ledger must not invent a pattern to fill a row — and a
     * forming sequence whose composite confidence cannot clear [PatternClassifier.MIN_CONFIDENCE]
     * is refused for the same reason. [attempt] is the same decision with the evidence behind it.
     */
    fun issue(
        symbol: String,
        candles: List<PatternCandle>,
        horizon: PatternHorizon,
        nowMs: Long,
        forecast: PatternForecastEvidence = PatternForecastEvidence.NONE,
        /** C-72: a sequence already aligned by the caller; recomputed when omitted. */
        stage: PatternStage? = null
    ): PatternLedgerEntry? = attempt(symbol, candles, horizon, nowMs, forecast, stage).entry

    /**
     * The issuing path with its evidence: the row that was written, or why there is none.
     *
     * The row is the same one [issue] returns; nothing here changes what is claimed. The
     * difference is that a refusal keeps the sequence and the composite that failed it, so a
     * caller can audit a decision the ledger correctly refused to persist.
     */
    fun attempt(
        symbol: String,
        candles: List<PatternCandle>,
        horizon: PatternHorizon,
        nowMs: Long,
        forecast: PatternForecastEvidence = PatternForecastEvidence.NONE,
        stage: PatternStage? = null
    ): PatternIssueAttempt {
        val series = aggregate(candles, horizon)
        if (series.size < 2) {
            return PatternIssueAttempt(null, null, null, SKIP_TOO_SHORT)
        }

        // C-72: a completed formation is the classifier's — identity and confidence alike —
        // while a sequence that has not finished is read from its slots. Either way the row
        // is a composite of what has printed and what the models expect for the rest.
        val completed = PatternClassifier.classify(series, horizon).firstOrNull()
        val chosen: Pair<PatternMatch, PatternStage> = if (completed != null) {
            completed to PatternSequence.completedStage(completed.id, completed.confidence)
        } else {
            val active = stage ?: PatternSequence.align(series, horizon)
                ?: return PatternIssueAttempt(null, null, null, SKIP_NO_FORMATION)
            val definition = PatternTaxonomy.byId.getValue(active.patternId)
            PatternMatch(
                id = active.patternId,
                name = definition.name,
                category = definition.category,
                confidence = active.fitScore
            ) to active
        }
        val candidate = chosen.first
        val sequence = chosen.second
        // The formation stays the classifier's; the models may only move the prior.
        val aligned = alignment(candidate, series, forecast)
        val composite = PatternComposite.evaluate(
            fit = candidate.confidence,
            completedSlots = sequence.completedSlots,
            totalSlots = sequence.totalSlots,
            aligned = aligned,
            forecast = forecast,
            barMs = horizon.durationMs
        )
        // A composite under the classifier's own floor is not a formation: no row is
        // issued rather than clamping a weak claim up to the floor. The refusal keeps the
        // sequence and the composite so the caller can log what was turned down.
        if (!composite.issued) {
            return PatternIssueAttempt(
                entry = null,
                stage = sequence,
                composite = composite,
                skip = composite.refusal ?: PatternComposite.REFUSED_BELOW_FLOOR
            )
        }
        val match = candidate.copy(confidence = composite.confidence)
        val target = targetTimestamp(nowMs, horizon)

        val entry = PatternLedgerEntry(
            id = idOf(symbol, horizon, target),
            asset = symbol.removeSuffix("USDT"),
            horizon = horizon.id,
            targetTime = target,
            issuedTimestamp = nowMs,
            predictedPatternId = match.id,
            predictedPatternName = match.name,
            predictedCategory = match.category.label,
            confidence = match.confidence,
            realizedPattern = null,
            fitLoss = null,
            status = STATUS_PENDING,
            sgdAction = "Pending Settlement",
            settled = false,
            tsfmProvider = if (forecast.available) forecast.provider else NO_MODEL,
            tsfmDriftPct = if (forecast.available) forecast.driftPct else 0.0,
            tsfmAligned = aligned,
            // C-72/C-73: the row records the decision it actually made, so the §73 audit
            // line cannot report a different stage than the one that was issued.
            slotLabel = sequence.slotLabel,
            slotFit = composite.geometryFit,
            mlProbability = composite.mlProbability,
            mlAgreement = composite.agreement,
            mlStalenessMs = composite.stalenessMs,
            weightHealth = composite.weightHealth
        )
        return PatternIssueAttempt(entry, sequence, composite, skip = null)
    }

    /**
     * Whether the mounted ensemble points the same way as [match].
     *
     * A reversal is judged by its own direction (a bullish reversal needs positive drift).
     * A continuation is judged against the trend it is continuing, measured on the same
     * bars the classifier saw, so a rising flag is not confirmed by a falling forecast.
     * Null means "no opinion": no model, a flat forecast, or no trend to continue.
     */
    fun alignment(
        match: PatternMatch,
        series: List<PatternCandle>,
        forecast: PatternForecastEvidence
    ): Boolean? {
        if (!forecast.available) return null
        if (abs(forecast.driftPct) < PatternForecastEvidence.MIN_DRIFT_PCT) return null
        val expected = when (match.category) {
            PatternCategory.BULLISH_REVERSAL -> 1
            PatternCategory.BEARISH_REVERSAL -> -1
            PatternCategory.CONTINUATION -> trendSign(series)
        }
        if (expected == 0) return null
        return forecast.driftPct * expected > 0.0
    }

    /**
     * Apply the ensemble's bounded prior to a formation's confidence.
     *
     * A confirmed formation gains [PatternForecastEvidence.AGREEMENT_BONUS]; a contradicted
     * one loses [PatternForecastEvidence.CONTRADICTION_PENALTY]. The result stays inside the
     * classifier's own confidence contract, and an undecided ensemble changes nothing.
     */
    fun applyForecast(match: PatternMatch, aligned: Boolean?): PatternMatch {
        if (aligned == null) return match
        val delta = if (aligned) {
            PatternForecastEvidence.AGREEMENT_BONUS
        } else {
            -PatternForecastEvidence.CONTRADICTION_PENALTY
        }
        val confidence = round(
            min(0.99, max(PatternClassifier.MIN_CONFIDENCE, match.confidence + delta)) * 100.0
        ) / 100.0
        return match.copy(confidence = confidence)
    }

    /** Direction of the move the series has already made: +1 up, -1 down, 0 flat. */
    fun trendSign(series: List<PatternCandle>): Int {
        if (series.size < 2) return 0
        val first = series.first().close
        val last = series.last().close
        return when {
            last > first -> 1
            last < first -> -1
            else -> 0
        }
    }

    /**
     * Grade [entry] against the closed bar that ends at its target boundary.
     *
     * Until that bar exists the row stays `Evaluating` — a settlement decided on an
     * unfinished candle would be graded against a geometry that can still change.
     */
    fun settle(
        entry: PatternLedgerEntry,
        candles: List<PatternCandle>,
        horizon: PatternHorizon,
        model: PatternSgdModel,
        nowMs: Long = Long.MAX_VALUE
    ): PatternSettlement {
        val series = aggregate(candles, horizon)
        // C-75: grade on the first horizon bar that CLOSES at or after the boundary.
        //
        // The target clock is the price ledger's phase-locked formula (`floor(now/60s) +
        // horizon_minutes`), so its boundary almost never coincides with a bar boundary: a
        // 22:51 target sits inside the 22:45-23:00 bar. The old test demanded a bar whose
        // openTime equalled `targetTime - duration`, which for 5m/15m/30m/1h attempted to
        // match a minute that a real series cannot have, so every row past 1m stayed
        // `Evaluating` until the two-bar expiry swept it away. The clock is untouched
        // (C-23 parity); only the bar that grades it is chosen honestly.
        val settleIndex = series.indexOfFirst {
            it.openTime + horizon.durationMs >= entry.targetTime
        }
        val settleBarClose = if (settleIndex >= 0) {
            series[settleIndex].openTime + horizon.durationMs
        } else {
            Long.MAX_VALUE
        }
        val boundaryClosed = settleIndex >= 1 && settleBarClose <= nowMs

        if (!boundaryClosed) {
            return PatternSettlement(
                entry = entry.copy(status = STATUS_EVALUATING),
                realized = null,
                fitLoss = null,
                step = null
            )
        }

        val window = series.subList(0, settleIndex + 1)
        val realized = PatternClassifier.classify(window, horizon).firstOrNull()
        if (realized == null) {
            return PatternSettlement(
                entry = entry.copy(
                    status = STATUS_SETTLED,
                    realizedPattern = NO_PATTERN,
                    sgdAction = SGD_SKIPPED,
                    settled = true
                ),
                realized = null,
                fitLoss = null,
                step = null
            )
        }

        val features = featuresFor(entry.predictedPatternId, model.classes)
            ?: return PatternSettlement(
                entry = entry.copy(
                    status = STATUS_SETTLED,
                    realizedPattern = realized.name,
                    sgdAction = SGD_SKIPPED,
                    settled = true
                ),
                realized = realized,
                fitLoss = null,
                step = null
            )

        val step = model.step(features, realized.id)
        return PatternSettlement(
            entry = entry.copy(
                realizedPattern = realized.name,
                fitLoss = step.loss,
                status = STATUS_SETTLED,
                sgdAction = step.action,
                settled = true
            ),
            realized = realized,
            fitLoss = step.loss,
            step = step
        )
    }

    /**
     * Settle a row against the fetched candles, or expire it only when no closed bar exists.
     *
     * The expiry check used to run before settlement, so a phone that resumed after the
     * target had passed discarded the already-fetched candles and marked the row `None`.
     * Settlement now always runs first; a boundary whose bar never arrived is still expired
     * after [EXPIRY_BARS] full bars of silence so it cannot block the horizon clock forever.
     */
    fun settleOrExpire(
        entry: PatternLedgerEntry,
        candles: List<PatternCandle>,
        horizon: PatternHorizon,
        model: PatternSgdModel,
        nowMs: Long = Long.MAX_VALUE
    ): PatternSettlement {
        val settlement = settle(entry, candles, horizon, model, nowMs)
        if (settlement.entry.status == STATUS_SETTLED) return settlement
        if (nowMs - entry.targetTime > horizon.durationMs * EXPIRY_BARS) {
            return PatternSettlement(
                entry = entry.copy(
                    status = STATUS_SETTLED,
                    realizedPattern = NO_PATTERN,
                    sgdAction = SGD_SKIPPED,
                    settled = true
                ),
                realized = null,
                fitLoss = null,
                step = null
            )
        }
        return settlement
    }

    /** Full bars of silence after the target before an unsettled row expires. */
    const val EXPIRY_BARS: Int = 2

    /** `In mm:ss` before the boundary, `Evaluating` at it, `Settled` after a grading. */
    fun statusLabel(entry: PatternLedgerEntry, nowMs: Long): String = when {
        entry.status == STATUS_SETTLED -> STATUS_SETTLED
        nowMs >= entry.targetTime -> STATUS_EVALUATING
        else -> {
            val remaining = max(0L, entry.targetTime - nowMs)
            String.format(
                Locale.US,
                "In %02d:%02d",
                remaining / 60_000L,
                (remaining % 60_000L) / 1000L
            )
        }
    }

    /**
     * The evidence the online step uses: the formation that was predicted, one-hot.
     *
     * That makes `Wpattern` a learned affinity matrix between predicted and realized
     * formations per horizon — directly interpretable as "when I called a flag, what did
     * it actually turn out to be".
     */
    fun featuresFor(predictedPatternId: String, classes: List<String>): DoubleArray? {
        val position = classes.indexOf(predictedPatternId)
        if (position < 0) return null
        return DoubleArray(classes.size).also { it[position] = 1.0 }
    }
}
