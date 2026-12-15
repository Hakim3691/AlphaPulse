package dev.daemonlogic.alphapulse.domain.ml.onnx

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Behaviour of the Chronos-3 Mini tensor adapter, specified as Given/When/Then.
 *
 * The earlier Chronos-3 contract (normalize with loc/scale yourself, send a
 * mask, unscale the reply) is gone: Chronos-3 normalizes inside the exported
 * graph, so the adapter forwards the raw window as `context` [1,512] and reads
 * price-space `quantiles` [1,9,64] back.
 */
class Chronos3AdapterBddSpec {

    private fun quantiles(steps: Int = Chronos3Adapter.MAX_HORIZON): Array<Array<FloatArray>> =
        Array(1) { Array(9) { FloatArray(steps) } }

    @Test
    fun `given a long history when prepared then the trailing context is forwarded unscaled`() {
        // Given 700 closes for a 512-point graph
        val closes = DoubleArray(700) { 100.0 + it }

        // When the context tensor is prepared
        val prepared = Chronos3Adapter.prepare(closes)

        // Then the window is raw prices, not a normalized series
        assertEquals(Chronos3Adapter.CONTEXT_LENGTH, prepared.context.size)
        assertEquals(closes.last().toFloat(), prepared.context.last(), 1e-3f)
        assertEquals(closes[700 - Chronos3Adapter.CONTEXT_LENGTH].toFloat(), prepared.context.first(), 1e-3f)
    }

    @Test
    fun `given missing observations when prepared then they are interpolated before inference`() {
        // Given a series with a hole
        val closes = doubleArrayOf(100.0, Double.NaN, 104.0)

        // When prepared
        val prepared = Chronos3Adapter.prepare(closes)

        // Then the hole is filled and the prefix repeats the first close
        assertEquals(104f, prepared.context.last(), 1e-3f)
        assertEquals(102f, prepared.context[Chronos3Adapter.CONTEXT_LENGTH - 2], 1e-3f)
        assertEquals(100f, prepared.context[0], 1e-3f)
        assertEquals(100f, prepared.context[Chronos3Adapter.CONTEXT_LENGTH - 3], 1e-3f)
    }

    @Test
    fun `given a constant series when prepared then the window stays flat`() {
        val prepared = Chronos3Adapter.prepare(DoubleArray(32) { 42.0 })

        assertTrue(prepared.context.all { it == 42f })
    }

    @Test
    fun `given price-space quantiles when decoded then the bands pass through unchanged`() {
        // Given a prepared window and q10/q50/q90 tensors for 64 steps
        val prepared = Chronos3Adapter.prepare(DoubleArray(50) { 100.0 + it * 0.5 })
        val quantiles = quantiles()
        quantiles[0][0][0] = 99f
        quantiles[0][4][0] = 101f
        quantiles[0][8][0] = 103f

        // When decoded for five minutes
        val forecast = Chronos3Adapter.decode(quantiles, 5)

        // Then the prices are exactly what the graph returned
        assertEquals(5, forecast.median.size)
        assertEquals(101.0, forecast.median[0], 1e-9)
        assertEquals(99.0, forecast.lower[0], 1e-9)
        assertEquals(103.0, forecast.upper[0], 1e-9)
        assertTrue(forecast.median.all { it.isFinite() })
        assertEquals("chronos", forecast.modelId)
        assertNotNull(prepared.context)
    }

    @Test
    fun `given quantiles the INT8 export crossed when decoded then the band is repaired`() {
        val quantiles = quantiles()
        quantiles[0][0][0] = 100f
        quantiles[0][4][0] = 99f
        quantiles[0][8][0] = 98f

        val forecast = Chronos3Adapter.decode(quantiles, 1)

        assertTrue(forecast.lower[0] <= forecast.median[0])
        assertTrue(forecast.median[0] <= forecast.upper[0])
        assertEquals(100.0, forecast.median[0], 1e-9)
        assertEquals(100.0, forecast.upper[0], 1e-9)
    }

    @Test
    fun `given a horizon request beyond the graph when decoded then it is clamped`() {
        val forecast = Chronos3Adapter.decode(quantiles(), 500)

        assertEquals(Chronos3Adapter.MAX_HORIZON, forecast.median.size)
    }

    @Test
    fun `given a non-finite quantile when decoded then the model is refused rather than published`() {
        val quantiles = quantiles().also { it[0][4][0] = Float.NaN }

        try {
            Chronos3Adapter.decode(quantiles, 1)
            assertFalse("decode must refuse NaN quantiles", true)
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("not finite"))
        }
    }

    @Test
    fun `given a forecast when drift is derived then it is the log return per minute`() {
        val forecast = TsfmForecast(
            modelId = "chronos",
            median = doubleArrayOf(110.0, 105.0),
            lower = doubleArrayOf(100.0, 100.0),
            upper = doubleArrayOf(120.0, 110.0)
        )

        val drift = forecast.driftPerMinute(100.0, 2)

        assertNotNull(drift)
        assertEquals(ln(1.05) / 2, drift!!, 1e-12)
        assertTrue(abs(drift) < 0.05)
    }

    @Test
    fun `given an unusable spot price when drift is derived then no signal is returned`() {
        val forecast = TsfmForecast(
            modelId = "chronos",
            median = doubleArrayOf(110.0),
            lower = doubleArrayOf(100.0),
            upper = doubleArrayOf(120.0)
        )

        assertEquals(null, forecast.driftPerMinute(0.0, 1))
        assertEquals(null, forecast.driftPerMinute(100.0, 0))
    }

    @Test
    fun `given interior gaps when interpolated then they follow the surrounding trend`() {
        assertArrayEquals(
            doubleArrayOf(10.0, 20.0, 30.0, 40.0),
            Chronos3Adapter.interpolate(doubleArrayOf(10.0, Double.NaN, Double.NaN, 40.0)),
            1e-9
        )
        assertEquals(0, Chronos3Adapter.interpolate(doubleArrayOf(Double.NaN)).size)
        assertTrue(Chronos3Adapter.prepare(DoubleArray(0)).context.all { it == 0f })
        assertEquals(sqrt(0.0), 0.0, 0.0)
    }
}
