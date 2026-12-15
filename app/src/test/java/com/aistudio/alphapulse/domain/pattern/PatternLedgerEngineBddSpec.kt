package dev.daemonlogic.alphapulse.domain.pattern

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * §1-§4 — the dual ledger's second table: synchronized target clock, issuing, settlement
 * and the SGD callback.
 *
 * The price ledger already has a settlement contract; this engine must mirror it without
 * touching it. These scenarios pin the alignment (same phase-locked boundary as the price
 * ledger), the honesty rules (no pattern issued when there is none, no grading on an
 * unfinished bar) and the learning callback.
 *
 * Spec Ref: Directive §1 Dual Ledger, §4 SGD Pipeline
 */
class PatternLedgerEngineBddSpec {

    private fun bar(o: Double, h: Double, l: Double, c: Double, openTime: Long) =
        PatternCandle(openTime = openTime, open = o, high = h, low = l, close = c, volume = 10.0)

    /** Five falling 1-minute bars, then a hammer that closes the move. */
    private fun seriesWithHammer(): List<PatternCandle> = listOf(
        bar(106.0, 106.4, 105.2, 105.4, 0L),
        bar(105.4, 105.8, 104.4, 104.6, 60_000L),
        bar(104.6, 105.0, 103.6, 103.8, 120_000L),
        bar(103.8, 104.2, 102.8, 103.0, 180_000L),
        bar(103.0, 103.4, 102.0, 102.2, 240_000L),
        bar(102.2, 102.6, 99.8, 102.6, 300_000L)
    )

    @Test
    fun `given the price ledger's clock when a pattern target is computed then it lands on the same phase-locked boundary`() {
        val now = 341_000L // 00:05:41 into the epoch's minute grid

        assertEquals(
            "The 1-minute pattern must expire at the price prediction's boundary",
            360_000L,
            PatternLedgerEngine.targetTimestamp(now, PatternHorizon.M1)
        )
        assertEquals(600_000L, PatternLedgerEngine.targetTimestamp(now, PatternHorizon.M5))
        assertEquals(1_200_000L, PatternLedgerEngine.targetTimestamp(now, PatternHorizon.M15))
        assertEquals(2_100_000L, PatternLedgerEngine.targetTimestamp(now, PatternHorizon.M30))
        assertEquals(3_900_000L, PatternLedgerEngine.targetTimestamp(now, PatternHorizon.H1))

        val priceLedgerFormula = ((now / 60_000L) + 15) * 60_000L
        assertEquals(
            "Both ledgers must derive the boundary from the same formula",
            priceLedgerFormula,
            PatternLedgerEngine.targetTimestamp(now, PatternHorizon.M15)
        )
    }

    @Test
    fun `given one-minute candles when rolled up then the horizon bar keeps open high low close and volume`() {
        val candles = listOf(
            bar(100.0, 101.0, 99.0, 100.5, 0L),
            bar(100.5, 103.0, 100.0, 102.5, 60_000L),
            bar(102.5, 102.8, 101.0, 101.4, 120_000L),
            bar(101.4, 101.9, 100.2, 100.8, 180_000L),
            bar(100.8, 102.4, 100.6, 102.2, 240_000L),
            bar(102.2, 102.6, 101.8, 102.0, 300_000L)
        )

        val fiveMinute = PatternLedgerEngine.aggregate(candles, PatternHorizon.M5)

        assertEquals("six 1m bars are two 5m bars", 2, fiveMinute.size)
        assertEquals(0L, fiveMinute.first().openTime)
        assertEquals(100.0, fiveMinute.first().open, 0.0)
        assertEquals(103.0, fiveMinute.first().high, 0.0)
        assertEquals(99.0, fiveMinute.first().low, 0.0)
        assertEquals(102.2, fiveMinute.first().close, 0.0)
        assertEquals(50.0, fiveMinute.first().volume, 1e-9)
        assertEquals(300_000L, fiveMinute.last().openTime)
    }

    @Test
    fun `given a recognised formation when a prediction is issued then the row carries the taxonomy name confidence and a pending status`() {
        val entry = PatternLedgerEngine.issue(
            symbol = "VVVUSDT",
            candles = seriesWithHammer(),
            horizon = PatternHorizon.M1,
            nowMs = 341_000L
        ) ?: throw AssertionError("A hammer series must produce a 1m pattern prediction")

        assertEquals("VVV", entry.asset)
        assertEquals("1m", entry.horizon)
        assertEquals(360_000L, entry.targetTime)
        assertEquals("hammer", entry.predictedPatternId)
        assertEquals("Hammer", entry.predictedPatternName)
        assertEquals("Bullish Reversal", entry.predictedCategory)
        assertTrue(entry.confidence in 0.5..1.0)
        assertEquals(PatternLedgerEngine.STATUS_PENDING, entry.status)
        assertEquals("Pending Settlement", entry.sgdAction)
        assertTrue(!entry.settled)
    }

    @Test
    fun `given a flat tape when a prediction is requested then no row is fabricated`() {
        val flat = (0 until 8).map { bar(100.0, 100.1, 99.9, 100.0, it * 60_000L) }

        assertNull(
            "An empty ledger row is honest; a made-up pattern is not",
            PatternLedgerEngine.issue("VVVUSDT", flat, PatternHorizon.M1, 341_000L)
        )
    }

    @Test
    fun `given a boundary that has not closed when the prediction settles then it stays evaluating with no loss`() {
        val entry = PatternLedgerEngine.issue("VVVUSDT", seriesWithHammer(), PatternHorizon.M1, 341_000L)!!
        val model = PatternSgdModel(PatternTaxonomy.idsFor(PatternHorizon.M1))

        val settlement = PatternLedgerEngine.settle(
            entry = entry,
            candles = seriesWithHammer().dropLast(1), // the boundary bar is still forming
            horizon = PatternHorizon.M1,
            model = model
        )

        assertEquals(PatternLedgerEngine.STATUS_EVALUATING, settlement.entry.status)
        assertNull("An unfinished bar cannot produce a ground truth", settlement.fitLoss)
        assertNull(settlement.step)
        assertTrue(!settlement.entry.settled)
    }

    @Test
    fun `given a closed boundary when the prediction settles then the realized pattern is audited and one SGD step is recorded`() {
        val entry = PatternLedgerEngine.issue("VVVUSDT", seriesWithHammer(), PatternHorizon.M1, 341_000L)!!
        val model = PatternSgdModel(PatternTaxonomy.idsFor(PatternHorizon.M1))

        val settlement = PatternLedgerEngine.settle(
            entry = entry,
            candles = seriesWithHammer(),
            horizon = PatternHorizon.M1,
            model = model
        )

        assertEquals(PatternLedgerEngine.STATUS_SETTLED, settlement.entry.status)
        assertTrue("The realized geometry must be audited", settlement.entry.settled)
        assertTrue(
            "The realized formation must come from the closed window: ${settlement.entry.realizedPattern}",
            settlement.entry.realizedPattern != null
        )
        assertTrue(
            "Categorical cross-entropy must be recorded: ${settlement.fitLoss}",
            (settlement.fitLoss ?: -1.0) >= 0.0
        )
        assertEquals(1, model.steps)
        assertTrue(
            "The ledger's SGD column must report the step: ${settlement.entry.sgdAction}",
            settlement.entry.sgdAction.startsWith("SGD Step:")
        )
        assertEquals(settlement.fitLoss!!, settlement.entry.fitLoss!!, 0.0)
    }

    @Test
    fun `given each horizon when predictions are issued then the rows are keyed by horizon and boundary without collisions`() {
        // A clean one-minute advance: three rising bodies are Three White Soldiers on 1m,
        // and roll up into the same formation on 15m.
        val candles = (0 until 90).map { index ->
            val open = 100.0 + index * 0.5
            bar(open, open + 0.6, open - 0.1, open + 0.5, index * 60_000L)
        }

        val issued = PatternHorizon.entries.mapNotNull { horizon ->
            PatternLedgerEngine.issue("VVVUSDT", candles, horizon, 5_341_000L)
        }

        assertTrue("At least one structural horizon must find a formation", issued.isNotEmpty())
        assertEquals(
            "A prediction is keyed by asset + horizon + boundary, so two horizons can never collide",
            issued.size,
            issued.map { it.id }.toSet().size
        )
        assertEquals(issued.size, issued.map { it.horizon }.toSet().size)
        issued.forEach { entry ->
            assertNotEquals(0L, entry.targetTime)
            assertTrue(
                "Every horizon must expire after it was issued: ${entry.horizon}",
                entry.targetTime > entry.issuedTimestamp
            )
        }
    }

    @Test
    fun `given a prediction before at and after its boundary when the status is rendered then it counts down then evaluates then settles`() {
        val entry = PatternLedgerEngine.issue("VVVUSDT", seriesWithHammer(), PatternHorizon.M1, 341_000L)!!

        assertEquals("In 00:19", PatternLedgerEngine.statusLabel(entry, 341_000L))
        assertEquals("Evaluating", PatternLedgerEngine.statusLabel(entry, 360_000L))
        assertEquals(
            "Settled",
            PatternLedgerEngine.statusLabel(entry.copy(status = PatternLedgerEngine.STATUS_SETTLED), 400_000L)
        )
    }

    /** A long bearish 15m bar — slot 0 of a morning star. */
    private fun firstStarBar(openTime: Long) = bar(105.0, 105.2, 102.9, 103.1, openTime)

    /** The star itself: a small body inside the first bar's range — slot 1. */
    private fun starSlot(openTime: Long) = bar(103.05, 103.30, 102.95, 103.20, openTime)

    @Test
    fun `given a formation that has not finished when it is issued then the row is the developing sequence not the classifier's`() {
        // Two of a morning star's three candles. The classifier only names a formation that
        // has fully printed — and on 15m it needs a context bar — so a row here can only
        // come from the slot path, which is exactly the path this pins.
        val candles = listOf(firstStarBar(0L), starSlot(900_000L))
        val series = PatternLedgerEngine.aggregate(candles, PatternHorizon.M15)
        assertTrue(
            "the classifier must be silent so the row proves the slot path: " +
                PatternClassifier.classify(series, PatternHorizon.M15),
            PatternClassifier.classify(series, PatternHorizon.M15).isEmpty()
        )

        val entry = PatternLedgerEngine.issue(
            symbol = "VVVUSDT",
            candles = candles,
            horizon = PatternHorizon.M15,
            nowMs = 5_341_000L
        ) ?: throw AssertionError("A morning star two candles in must be issued")

        assertEquals("morning-star", entry.predictedPatternId)
        assertEquals("Morning Star", entry.predictedPatternName)
        assertEquals("Bullish Reversal", entry.predictedCategory)
        assertEquals("the row must carry the slot it was issued at", "2/3", entry.slotLabel)
        assertEquals("2/3 of the mean fit is the realised term", 0.9210526315789473, entry.slotFit!!, 1e-9)
        assertEquals(
            "no model scored the last candle, so the composite is only the realised share",
            0.61,
            entry.confidence,
            1e-9
        )
        assertNull("without a model there is no per-slot probability", entry.mlProbability)
        assertNull(entry.tsfmAligned)
        assertEquals(PatternLedgerEngine.STATUS_PENDING, entry.status)
        assertEquals(
            "the boundary is still the price ledger's phase-locked one",
            PatternLedgerEngine.targetTimestamp(5_341_000L, PatternHorizon.M15),
            entry.targetTime
        )
    }

    @Test
    fun `given a forming sequence whose composite is under the floor when it is issued then no row is claimed`() {
        // A bullish bar, then a long bearish one: only the first candle of a three-candle
        // formation fits, so 1/3 of the geometry is realised — 0.33, under the 0.50 floor.
        val candles = listOf(
            bar(100.0, 101.6, 99.9, 101.5, 0L),
            bar(101.4, 101.5, 100.0, 100.2, 900_000L)
        )
        val series = PatternLedgerEngine.aggregate(candles, PatternHorizon.M15)
        assertTrue(PatternClassifier.classify(series, PatternHorizon.M15).isEmpty())

        val stage = PatternSequence.align(series, PatternHorizon.M15)
            ?: throw AssertionError("one candle of a three-candle formation is still developing")
        assertEquals("morning-star", stage.patternId)
        assertEquals("1/3", stage.slotLabel)

        val composite = PatternComposite.evaluate(
            fit = stage.fitScore,
            completedSlots = stage.completedSlots,
            totalSlots = stage.totalSlots,
            aligned = null,
            forecast = PatternForecastEvidence.NONE,
            barMs = PatternHorizon.M15.durationMs
        )
        assertTrue(
            "the floor, not the absence of a formation, must be what refuses the row: ${composite.confidence}",
            !composite.issued && composite.confidence < PatternClassifier.MIN_CONFIDENCE
        )
        assertEquals(0.33, composite.confidence, 1e-9)

        assertNull(
            "a sub-floor forming sequence must not become a ledger row",
            PatternLedgerEngine.issue("VVVUSDT", candles, PatternHorizon.M15, 5_341_000L)
        )

        // The very same stage is issued once the models can carry the missing candles: the
        // refusal above is the composite's, not a blanket ban on an unfinished formation.
        val lifted = PatternLedgerEngine.issue(
            symbol = "VVVUSDT",
            candles = candles,
            horizon = PatternHorizon.M15,
            nowMs = 5_341_000L,
            forecast = PatternForecastEvidence(
                provider = "timesfm",
                driftPct = 0.40,
                mlProbability = 0.90,
                agreement = 1.0,
                stalenessMs = 0L,
                weightHealth = 1.0
            )
        ) ?: throw AssertionError("the same stage must be issued when the composite clears the floor")

        assertEquals("1/3", lifted.slotLabel)
        assertEquals("morning-star", lifted.predictedPatternId)
        assertEquals("0.90 of the two missing candles lifts 0.33 over the floor", 0.95, lifted.confidence, 1e-9)
        assertEquals(0.90, lifted.mlProbability!!, 1e-9)
        assertEquals(true, lifted.tsfmAligned)
    }

    @Test
    fun `given a developing sequence under the floor when the issue path is asked then it names the sequence and the refusal`() {
        // The same one-of-three fixture the refusal scenario uses, read through the audit path:
        // the row is still refused, but the sequence it refused and the composite that failed it
        // are returned rather than discarded.
        val candles = listOf(
            bar(100.0, 101.6, 99.9, 101.5, 0L),
            bar(101.4, 101.5, 100.0, 100.2, 900_000L)
        )

        val attempt = PatternLedgerEngine.attempt(
            symbol = "VVVUSDT",
            candles = candles,
            horizon = PatternHorizon.M15,
            nowMs = 5_341_000L
        )

        assertNull("a sub-floor composite is still not a row", attempt.entry)
        assertEquals(
            "the refusal must be the floor's, named as such",
            PatternComposite.REFUSED_BELOW_FLOOR,
            attempt.skip
        )
        assertEquals("the sequence the floor turned down must still be named", "1/3", attempt.stage?.slotLabel)
        assertEquals("morning-star", attempt.stage?.patternId)
        val composite = attempt.composite!!
        assertEquals("the displayed composite is the rounded failure", 0.33, composite.confidence, 1e-9)
        assertEquals("one realised candle of three contributes a third of the fit", composite.geometryFit / 3.0, composite.realizedTerm, 1e-9)
    }

    @Test
    fun `given bars with no developing sequence when the issue path is asked then it reports no formation rather than a refusal`() {
        // 1h targets double tops, wedges, triangles and head-and-shoulders — break-of-level
        // structures with no slot template — so on that horizon a forming sequence cannot
        // exist and the audit line must say "no formation", never "the floor refused this".
        val candles = listOf(
            bar(100.0, 101.0, 99.0, 100.5, 0L),
            bar(100.5, 101.5, 99.5, 101.0, 3_600_000L)
        )

        val attempt = PatternLedgerEngine.attempt(
            symbol = "VVVUSDT",
            candles = candles,
            horizon = PatternHorizon.H1,
            nowMs = 7_241_000L
        )

        assertNull(attempt.entry)
        assertEquals(PatternLedgerEngine.SKIP_NO_FORMATION, attempt.skip)
        assertNull("no sequence stood anywhere, so there is nothing to name", attempt.stage)
        assertNull("and no composite was ever computed", attempt.composite)
        assertNull(PatternLedgerEngine.issue("VVVUSDT", candles, PatternHorizon.H1, 7_241_000L))
    }

    @Test
    fun `given a thin series when the issue path is asked then it says there were too few bars`() {
        val attempt = PatternLedgerEngine.attempt(
            symbol = "VVVUSDT",
            candles = listOf(bar(100.0, 101.0, 99.0, 100.5, 0L)),
            horizon = PatternHorizon.M15,
            nowMs = 5_341_000L
        )

        assertNull(attempt.entry)
        assertEquals(PatternLedgerEngine.SKIP_TOO_SHORT, attempt.skip)
    }
}
