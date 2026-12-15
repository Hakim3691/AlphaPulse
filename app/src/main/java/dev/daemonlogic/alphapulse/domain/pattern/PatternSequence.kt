package dev.daemonlogic.alphapulse.domain.pattern

/**
 * Slot-aligned formation memory (C-72).
 *
 * Why this exists
 * ---------------
 * [PatternClassifier] answers one question — "is a complete formation visible in these
 * bars?" — which made "the formation is developing" unrepresentable: candle 1 of 3 and the
 * confirmation candle produced the same (absent) answer, and the ledger could only ever
 * react to a pattern that had already finished.
 *
 * This object holds the other half: for every taxable candle sequence, the slots it is made
 * of, the direction each remaining candle must print, and the rule a real candle in that
 * slot must satisfy. [align] then reports how much of a formation has actually occurred —
 * which pattern, how many of its candles, which slot is current — so a row can be issued
 * *while* the sequence is incomplete.
 *
 * Rules
 * -----
 * - A slot rule returns a strength in `[0, 1]`, or null when the bar does not fit. A prefix
 *   is only a candidate when every one of its bars fits, so a contradictory prior candle
 *   rejects the prefix instead of being force-fitted.
 * - Structures that are a break of a level rather than a candle sequence (double top,
 *   head-and-shoulders, wedges, triangles) keep a single slot: they stay completion-only.
 * - The classifier still owns the *identity and confidence* of a completed formation; this
 *   table only says where the sequence currently stands.
 *
 * Spec Ref: Directive §2 Validity Framework, §3 Taxonomy, C-72
 */

/** What the next candle of the sequence must print for the formation to continue. */
enum class SlotDirection { UP, DOWN, NEUTRAL }

/**
 * One candle of a formation.
 *
 * @param index position in the sequence, 0-based
 * @param direction what a *predicted* candle in this slot must print
 * @param rule strength in [0, 1] when the real candle in this slot fits, null when it does not
 */
class SlotSpec(
    val index: Int,
    val direction: SlotDirection,
    val rule: (List<PatternCandle>) -> Double?
)

/** The slot layout of one formation. */
class PatternTemplate(val id: String, val slots: List<SlotSpec>)

/**
 * Where a formation currently stands.
 *
 * @param completedSlots how many of the sequence's candles have already occurred and fit
 * @param fitScore mean structural strength of those candles, in [0, 1]
 */
data class PatternStage(
    val template: PatternTemplate,
    val completedSlots: Int,
    val fitScore: Double
) {
    val patternId: String get() = template.id
    val name: String get() = PatternTaxonomy.byId.getValue(patternId).name
    val category: PatternCategory get() = PatternTaxonomy.byId.getValue(patternId).category
    val totalSlots: Int get() = template.slots.size

    /** The slot index the newest candle occupies (0-based). */
    val currentIndex: Int get() = (completedSlots - 1).coerceAtLeast(0)

    val remainingSlots: Int get() = (totalSlots - completedSlots).coerceAtLeast(0)
    val complete: Boolean get() = remainingSlots == 0

    /** The next slot the formation must print. */
    val nextSlot: Int get() = completedSlots.coerceAtMost((totalSlots - 1).coerceAtLeast(0))

    /** e.g. `2/3`. */
    val slotLabel: String get() = "$completedSlots/$totalSlots"

    fun expectationAt(index: Int): SlotDirection = template.slots[index].direction
}

object PatternSequence {

    private const val EPS = 1e-9

    /** Strengths are reported, not invented: a slot that does not fit returns null. */
    private fun ratio(value: Double, full: Double): Double =
        if (full <= EPS) 1.0 else (value / full).coerceIn(0.0, 1.0)

    private fun bodyShare(candle: PatternCandle): Double = candle.body / candle.range

    private fun isUp(candle: PatternCandle): Boolean = candle.isBullish

    // ------------------------------------------------------------- templates

    private fun engulfing(id: String, bullish: Boolean): PatternTemplate {
        val firstDirection = if (bullish) SlotDirection.DOWN else SlotDirection.UP
        val secondDirection = if (bullish) SlotDirection.UP else SlotDirection.DOWN
        return PatternTemplate(
            id,
            listOf(
                SlotSpec(0, firstDirection) { window ->
                    val first = window[0]
                    val wrongColour = if (bullish) isUp(first) else !isUp(first)
                    if (wrongColour || bodyShare(first) < 0.10) null else ratio(bodyShare(first), 0.20)
                },
                SlotSpec(1, secondDirection) { window ->
                    val first = window[0]
                    val second = window[1]
                    val engulfs = if (bullish) {
                        isUp(second) && second.open <= first.close && second.close >= first.open
                    } else {
                        !isUp(second) && second.open >= first.close && second.close <= first.open
                    }
                    if (!engulfs || second.body < first.body * 0.9) null
                    else ratio(second.body, first.body * 1.2)
                }
            )
        )
    }

    private fun piercing(id: String, bullish: Boolean): PatternTemplate {
        val firstDirection = if (bullish) SlotDirection.DOWN else SlotDirection.UP
        val secondDirection = if (bullish) SlotDirection.UP else SlotDirection.DOWN
        return PatternTemplate(
            id,
            listOf(
                SlotSpec(0, firstDirection) { window ->
                    val first = window[0]
                    val wrongColour = if (bullish) isUp(first) else !isUp(first)
                    if (wrongColour || bodyShare(first) < 0.10) null else ratio(bodyShare(first), 0.20)
                },
                SlotSpec(1, secondDirection) { window ->
                    val first = window[0]
                    val second = window[1]
                    if (bullish) {
                        val fits = isUp(second) &&
                            second.open < first.close &&
                            second.close > first.midpoint &&
                            second.close < first.open
                        if (!fits) null else ratio(second.close - first.midpoint, first.body * 0.5)
                    } else {
                        val fits = !isUp(second) &&
                            second.open > first.close &&
                            second.close < first.midpoint &&
                            second.close > first.open
                        if (!fits) null else ratio(first.midpoint - second.close, first.body * 0.5)
                    }
                }
            )
        )
    }

    private fun star(id: String, bullish: Boolean): PatternTemplate {
        val firstDirection = if (bullish) SlotDirection.DOWN else SlotDirection.UP
        val lastDirection = if (bullish) SlotDirection.UP else SlotDirection.DOWN
        return PatternTemplate(
            id,
            listOf(
                SlotSpec(0, firstDirection) { window ->
                    val first = window[0]
                    val wrongColour = if (bullish) isUp(first) else !isUp(first)
                    if (wrongColour || bodyShare(first) < 0.30) null else ratio(bodyShare(first), 0.50)
                },
                SlotSpec(1, SlotDirection.NEUTRAL) { window ->
                    val first = window[0]
                    val second = window[1]
                    val limit = first.body * 0.5
                    if (second.body > limit) null else 1.0 - ratio(second.body, limit)
                },
                SlotSpec(2, lastDirection) { window ->
                    val first = window[0]
                    val third = window[2]
                    if (bullish) {
                        val fits = isUp(third) && third.close > first.midpoint
                        if (!fits) null else ratio(third.close - first.midpoint, first.body * 0.5)
                    } else {
                        val fits = !isUp(third) && third.close < first.midpoint
                        if (!fits) null else ratio(first.midpoint - third.close, first.body * 0.5)
                    }
                }
            )
        )
    }

    private fun threeOutside(id: String, bullish: Boolean): PatternTemplate {
        val engulf = engulfing(id, bullish)
        val continuation = if (bullish) SlotDirection.UP else SlotDirection.DOWN
        return PatternTemplate(
            id,
            engulf.slots + SlotSpec(2, continuation) { window ->
                val second = window[1]
                val third = window[2]
                if (bullish) {
                    val fits = isUp(third) && third.close > second.close
                    if (!fits) null else ratio(third.close - second.close, second.body * 0.5)
                } else {
                    val fits = !isUp(third) && third.close < second.close
                    if (!fits) null else ratio(second.close - third.close, second.body * 0.5)
                }
            }
        )
    }

    private fun soldiers(id: String, bullish: Boolean): PatternTemplate {
        val direction = if (bullish) SlotDirection.UP else SlotDirection.DOWN
        return PatternTemplate(
            id,
            listOf(
                SlotSpec(0, direction) { window ->
                    val first = window[0]
                    if (isUp(first) != bullish) null else ratio(bodyShare(first), 0.30)
                },
                SlotSpec(1, direction) { window ->
                    val first = window[0]
                    val second = window[1]
                    val fits = if (bullish) {
                        isUp(second) && second.close > first.close && second.open >= first.open
                    } else {
                        !isUp(second) && second.close < first.close && second.open <= first.open
                    }
                    if (!fits) null else ratio(second.body, first.body)
                },
                SlotSpec(2, direction) { window ->
                    val second = window[1]
                    val third = window[2]
                    val fits = if (bullish) {
                        isUp(third) && third.close > second.close && third.open >= second.open &&
                            bodyShare(third) >= 0.50
                    } else {
                        !isUp(third) && third.close < second.close && third.open <= second.open &&
                            bodyShare(third) >= 0.50
                    }
                    if (!fits) null else ratio(bodyShare(third), 0.50)
                }
            )
        )
    }

    private fun threeMethods(id: String, bullish: Boolean): PatternTemplate {
        val direction = if (bullish) SlotDirection.UP else SlotDirection.DOWN
        val contained = { window: List<PatternCandle>, index: Int ->
            val first = window[0]
            val inner = window[index]
            if (inner.high > first.high || inner.low < first.low) null
            else ratio(first.range - (first.high - inner.high) - (inner.low - first.low), first.range)
        }
        return PatternTemplate(
            id,
            listOf(
                SlotSpec(0, direction) { window ->
                    val first = window[0]
                    if (isUp(first) != bullish || bodyShare(first) < 0.40) null
                    else ratio(bodyShare(first), 0.40)
                },
                SlotSpec(1, SlotDirection.NEUTRAL) { window -> contained(window, 1) },
                SlotSpec(2, SlotDirection.NEUTRAL) { window -> contained(window, 2) },
                SlotSpec(3, SlotDirection.NEUTRAL) { window -> contained(window, 3) },
                SlotSpec(4, direction) { window ->
                    val first = window[0]
                    val last = window[4]
                    if (bullish) {
                        if (!isUp(last) || last.close <= first.close) null
                        else ratio(last.close - first.close, first.body * 0.5)
                    } else {
                        if (isUp(last) || last.close >= first.close) null
                        else ratio(first.close - last.close, first.body * 0.5)
                    }
                }
            )
        )
    }

    private fun flag(id: String, bullish: Boolean): PatternTemplate {
        val pole = if (bullish) SlotDirection.UP else SlotDirection.DOWN
        val poleStrength = { window: List<PatternCandle> ->
            val start = window[0].open
            val end = window[2].close
            val movePct = kotlin.math.abs(end - start) / kotlin.math.max(start, EPS)
            if (movePct < 0.004) null else ratio(movePct, 0.010)
        }
        val retrace = { window: List<PatternCandle>, index: Int ->
            val start = window[0].open
            val poleEnd = window[2].close
            val poleMove = poleEnd - start
            val bar = window[index]
            val drawnBack = if (bullish) (poleEnd - bar.low) / poleMove else (bar.high - poleEnd) / -poleMove
            if (drawnBack > 0.50) null else 1.0 - drawnBack.coerceIn(0.0, 0.5) / 0.5
        }
        return PatternTemplate(
            id,
            listOf(
                SlotSpec(0, pole) { window ->
                    val first = window[0]
                    if (isUp(first) != bullish) null else ratio(bodyShare(first), 0.30)
                },
                SlotSpec(1, pole) { window ->
                    val second = window[1]
                    val advances = if (bullish) second.close > window[0].close else second.close < window[0].close
                    if (isUp(second) != bullish || !advances) null else ratio(second.body, window[0].body)
                },
                SlotSpec(2, pole) { window ->
                    if (isUp(window[2]) != bullish) null else poleStrength(window)
                },
                SlotSpec(3, SlotDirection.NEUTRAL) { window -> retrace(window, 3) },
                SlotSpec(4, SlotDirection.NEUTRAL) { window -> retrace(window, 4) },
                SlotSpec(5, SlotDirection.NEUTRAL) { window -> retrace(window, 5) }
            )
        )
    }

    private val TEMPLATES: Map<String, PatternTemplate> = listOf(
        engulfing("bullish-engulfing", bullish = true),
        engulfing("bearish-engulfing", bullish = false),
        piercing("piercing-line", bullish = true),
        piercing("dark-cloud-cover", bullish = false),
        star("morning-star", bullish = true),
        star("evening-star", bullish = false),
        threeOutside("three-outside-up", bullish = true),
        threeOutside("three-outside-down", bullish = false),
        soldiers("three-white-soldiers", bullish = true),
        soldiers("three-black-crows", bullish = false),
        threeMethods("rising-three-methods", bullish = true),
        threeMethods("falling-three-methods", bullish = false),
        flag("rising-flag", bullish = true),
        flag("falling-flag", bullish = false)
    ).associateBy { it.id }

    /** The slot layout of [id], or null for a completion-only structure. */
    fun template(id: String): PatternTemplate? = TEMPLATES[id]

    /** How many candles [id] is made of; a structure with no template is one candle. */
    fun slotCount(id: String): Int = TEMPLATES[id]?.slots?.size ?: 1

    /**
     * How far [series] has advanced through [patternId] on [horizon], or null when that
     * formation is not bound to the horizon or its latest candles do not fit its slots.
     *
     * The most advanced hypothesis wins: the window is the last `k` bars, so a failed
     * confirmation candle falls back to the shorter sequence rather than voiding the coin.
     */
    fun stage(series: List<PatternCandle>, horizon: PatternHorizon, patternId: String): PatternStage? {
        val template = TEMPLATES[patternId] ?: return null
        if (template.id !in horizon.targetClasses) return null
        if (series.size < 2) return null
        return stageFor(template, series)
    }

    /** The most advanced forming sequence on [horizon], or null when none is developing. */
    fun align(series: List<PatternCandle>, horizon: PatternHorizon): PatternStage? {
        if (series.size < 2) return null
        var best: PatternStage? = null
        for (template in TEMPLATES.values) {
            if (template.id !in horizon.targetClasses) continue
            val candidate = stageFor(template, series) ?: continue
            val current = best
            if (current == null ||
                candidate.completedSlots > current.completedSlots ||
                (candidate.completedSlots == current.completedSlots &&
                    (candidate.fitScore > current.fitScore ||
                        (candidate.fitScore == current.fitScore && candidate.patternId < current.patternId)))
            ) {
                best = candidate
            }
        }
        return best
    }

    /**
     * A stage for a formation the classifier has already named — including a structure with
     * no slot template, which is one candle. `fit` is the classifier's own confidence.
     */
    fun completedStage(patternId: String, fit: Double): PatternStage {
        val template = TEMPLATES[patternId] ?: PatternTemplate(
            patternId,
            listOf(SlotSpec(0, SlotDirection.NEUTRAL) { 1.0 })
        )
        return PatternStage(template, template.slots.size, fit)
    }

    private fun stageFor(template: PatternTemplate, series: List<PatternCandle>): PatternStage? {
        val maxCompleted = minOf(template.slots.size, series.size)
        for (completed in maxCompleted downTo 1) {
            val window = series.takeLast(completed)
            var total = 0.0
            var fits = true
            for (index in 0 until completed) {
                val strength = template.slots[index].rule(window)
                if (strength == null) {
                    fits = false
                    break
                }
                total += strength
            }
            if (fits) return PatternStage(template, completed, total / completed)
        }
        return null
    }
}
