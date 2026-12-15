package dev.daemonlogic.alphapulse.domain.pattern

import dev.daemonlogic.alphapulse.domain.ml.onnx.TsfmForecast
import dev.daemonlogic.alphapulse.domain.quant.ModelState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * §16 / C-73 — the mounted TSFMs score the candles that have *not* printed yet.
 *
 * The pattern ledger used to read one number off the ensemble: the median drift at the
 * horizon's last minute. That cannot answer "will the confirmation candle close above the
 * first candle's midpoint", which is what a forming formation needs. These scenarios pin
 * the per-slot reading of the forecast path — the median array as predicted candles, the
 * P10-P90 band as that model's dispersion — and the agreement and weight-health terms the
 * composite confidence is built on.
 *
 * Spec Ref: §16 Model Strategy, C-73
 */
class PatternTrajectoryBddSpec {

    private companion object {
        const val SPOT = 101.2
        const val MINUTES = 15
    }

    private fun bar(o: Double, h: Double, l: Double, c: Double, openTime: Long = 0L) =
        PatternCandle(openTime = openTime, open = o, high = h, low = l, close = c, volume = 10.0)

    /** One bearish candle of a downtrend, opened as slot 1 of 3 of a Morning Star. */
    private fun stage(): PatternStage = PatternSequence.stage(
        listOf(
            bar(106.0, 106.4, 105.2, 105.4),
            bar(105.4, 105.8, 104.4, 104.6),
            bar(104.6, 105.0, 103.6, 103.8),
            bar(103.8, 104.2, 102.8, 103.0),
            bar(103.0, 103.2, 101.0, 101.2)
        ),
        PatternHorizon.M15,
        "morning-star"
    ) ?: throw AssertionError("the fixture must produce a forming Morning Star")

    /**
     * A forecast whose path closes each 15-minute bar at [barCloses], repeated per minute so
     * the array covers the whole horizon the way the ONNX models emit it.
     */
    private fun forecast(
        id: String,
        barCloses: List<Double>,
        band: Double,
        generatedAt: Long
    ): TsfmForecast {
        val medians = barCloses.flatMap { close -> List(MINUTES) { close } }.toDoubleArray()
        return TsfmForecast(
            modelId = id,
            median = medians,
            lower = DoubleArray(medians.size) { medians[it] * (1.0 - band) },
            upper = DoubleArray(medians.size) { medians[it] * (1.0 + band) },
            generatedAt = generatedAt
        )
    }

    private fun shares(chronos: Double, timesfm: Double): ModelState =
        ModelState(weight4 = chronos, weight5 = timesfm)

    @Test
    fun `given both mounted models forecast the confirming path when the remainder is scored then the probability and agreement are high`() {
        // Bar 2 is the hesitation slot; bar 3 must close up to confirm the formation.
        val confirming = listOf(101.3, 101.35, 102.0)
        val result = PatternTrajectory.assess(
            forecasts = mapOf(
                "chronos" to forecast("chronos", confirming, 0.002, 1_000L),
                "timesfm" to forecast("timesfm", confirming, 0.002, 1_000L)
            ),
            state = shares(0.10, 0.10),
            horizon = PatternHorizon.M15,
            stage = stage(),
            nowMs = 1_500L,
            spot = SPOT
        )

        assertTrue("both models answered: ${result.probability}", result.probability != null)
        assertTrue(
            "a path that completes the formation must score high: ${result.probability}",
            result.probability!! > 0.5
        )
        assertTrue(
            "two agreeing models must report high agreement: ${result.agreement}",
            (result.agreement ?: 0.0) > 0.8
        )
        assertEquals("both providers are recorded", "chronos+timesfm", result.provider)
        assertEquals("the weights are nominal, so health is full", 1.0, result.weightHealth!!, 1e-9)
    }

    @Test
    fun `given the two models forecast opposite paths when the remainder is scored then agreement collapses`() {
        val up = listOf(101.3, 101.35, 102.0)
        val down = listOf(101.3, 101.2, 100.6)

        val result = PatternTrajectory.assess(
            forecasts = mapOf(
                "chronos" to forecast("chronos", up, 0.002, 1_000L),
                "timesfm" to forecast("timesfm", down, 0.002, 1_000L)
            ),
            state = shares(0.10, 0.10),
            horizon = PatternHorizon.M15,
            stage = stage(),
            nowMs = 1_500L,
            spot = SPOT
        )

        assertTrue(
            "opposed models cannot agree: ${result.agreement}",
            (result.agreement ?: 1.0) < 0.5
        )
        assertTrue(
            "the blended probability must sit between the two models: ${result.probability}",
            result.probability!! in 0.2..0.8
        )
    }

    @Test
    fun `given a model whose forecast does not cover the remaining slots when the remainder is scored then that model is absent rather than zero`() {
        // One 15-minute step: it cannot reach the formation's last slot.
        val short = forecast("chronos", listOf(101.3), 0.002, 1_000L)
        val result = PatternTrajectory.assess(
            forecasts = mapOf(
                "chronos" to short,
                "timesfm" to forecast("timesfm", listOf(101.3, 101.35, 102.0), 0.002, 1_000L)
            ),
            state = shares(0.10, 0.10),
            horizon = PatternHorizon.M15,
            stage = stage(),
            nowMs = 1_500L,
            spot = SPOT
        )

        assertEquals("only the covering model may be claimed", "timesfm", result.provider)
        assertNull("a single model cannot report agreement", result.agreement)
        assertTrue("the covering model still scores", result.probability != null)
    }

    @Test
    fun `given no mounted model answered when the remainder is scored then no probability is invented`() {
        val result = PatternTrajectory.assess(
            forecasts = emptyMap(),
            state = shares(0.10, 0.10),
            horizon = PatternHorizon.M15,
            stage = stage(),
            nowMs = 1_500L,
            spot = SPOT
        )

        assertNull(result.probability)
        assertNull(result.agreement)
        assertNull(result.weightHealth)
        assertEquals("", result.provider)
    }

    @Test
    fun `given a stale forecast when the remainder is scored then its age is reported for damping`() {
        val result = PatternTrajectory.assess(
            forecasts = mapOf(
                "chronos" to forecast("chronos", listOf(101.3, 101.35, 102.0), 0.002, 0L)
            ),
            state = shares(0.10, 0.0),
            horizon = PatternHorizon.M15,
            stage = stage(),
            nowMs = PatternHorizon.M15.durationMs * 4,
            spot = SPOT
        )

        assertEquals(PatternHorizon.M15.durationMs * 4, result.stalenessMs)
    }

    @Test
    fun `given uncalibrated ensemble shares when the remainder is scored then the answering models are averaged and health is reported as zero`() {
        val path = listOf(101.3, 101.35, 102.0)
        val result = PatternTrajectory.assess(
            forecasts = mapOf(
                "chronos" to forecast("chronos", path, 0.002, 1_000L),
                "timesfm" to forecast("timesfm", path, 0.002, 1_000L)
            ),
            state = shares(0.0, 0.0),
            horizon = PatternHorizon.M15,
            stage = stage(),
            nowMs = 1_500L,
            spot = SPOT
        )

        assertTrue("an uncalibrated ensemble must still score the path", result.probability != null)
        assertEquals("no share means no health", 0.0, result.weightHealth!!, 1e-9)
    }

    @Test
    fun `given a completed formation when the remainder is scored then there is nothing left to predict`() {
        val complete = PatternSequence.completedStage("morning-star", 0.90)

        val result = PatternTrajectory.assess(
            forecasts = mapOf(
                "chronos" to forecast("chronos", listOf(101.3, 101.35, 102.0), 0.002, 1_000L)
            ),
            state = shares(0.10, 0.0),
            horizon = PatternHorizon.M15,
            stage = complete,
            nowMs = 1_500L,
            spot = SPOT
        )

        assertNull("a completed formation has no slot left to score", result.probability)
    }
}
