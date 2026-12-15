package dev.daemonlogic.alphapulse.domain.ml.onnx

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Behaviour of the TimesFM 3.0 tensor adapter, specified as Given/When/Then.
 *
 * Unlike the retired TimesFM 2.5 graph, 3.0 takes the raw price window as
 * `target` [1,1,128] and returns price-space `forecast_quantiles`
 * [1,1,64,9]: the export folds normalization into the graph, so the adapter
 * neither normalizes nor rescales. Nine ascending levels q10..q90; the INT8
 * export can cross adjacent bands, which `decode` repairs monotonically.
 */
class TimesFmAdapterBddSpec {

    private fun quantiles(
        steps: Int = TimesFmAdapter.MAX_HORIZON,
        values: FloatArray = FloatArray(9)
    ): Array<Array<Array<FloatArray>>> =
        Array(1) { Array(1) { Array(steps) { values.copyOf() } } }

    @Test
    fun `given a long history when prepared then only the trailing context is kept`() {
        // Given 300 closes for a 128-point graph
        val closes = DoubleArray(300) { 100.0 + it }

        // When prepared
        val prepared = TimesFmAdapter.prepare(closes)

        // Then the window is exactly the graph's context, ending on the last close
        assertEquals(TimesFmAdapter.CONTEXT_LENGTH, prepared.target.size)
        assertEquals(closes.last().toFloat(), prepared.target.last(), 1e-3f)
        assertEquals(closes[300 - TimesFmAdapter.CONTEXT_LENGTH].toFloat(), prepared.target.first(), 1e-3f)
    }

    @Test
    fun `given a short history when prepared then it is right aligned against a flat prefix`() {
        // Given 100 closes for a 128-point graph
        val closes = DoubleArray(100) { 100.0 + it }
        val padding = TimesFmAdapter.CONTEXT_LENGTH - closes.size

        // When prepared
        val prepared = TimesFmAdapter.prepare(closes)

        // Then the tail is right-aligned and the prefix repeats the first close,
        // because the graph has no mask input and a zero prefix would move its scale
        assertEquals(TimesFmAdapter.CONTEXT_LENGTH, prepared.target.size)
        assertTrue(prepared.target.take(padding).all { it == closes.first().toFloat() })
        assertEquals(closes.last().toFloat(), prepared.target.last(), 1e-3f)
    }

    @Test
    fun `given interior gaps when interpolated then values follow the surrounding trend`() {
        val values = doubleArrayOf(10.0, Double.NaN, Double.NaN, 40.0)

        val filled = TimesFmAdapter.interpolate(values)

        assertArrayEquals(doubleArrayOf(10.0, 20.0, 30.0, 40.0), filled, 1e-9)
    }

    @Test
    fun `given leading and trailing gaps when interpolated then they are stripped or carried`() {
        val values = doubleArrayOf(Double.NaN, 5.0, 6.0, Double.NaN)

        val filled = TimesFmAdapter.interpolate(values)

        assertArrayEquals(doubleArrayOf(5.0, 6.0, 6.0), filled, 1e-9)
    }

    @Test
    fun `given a fully missing window when interpolated then nothing is returned`() {
        assertEquals(0, TimesFmAdapter.interpolate(doubleArrayOf(Double.NaN, Double.NaN)).size)
    }

    @Test
    fun `given a price-space quantile tensor when decoded then q10 median and q90 map straight through`() {
        // Given the graph's [1,1,64,9] price-space output
        val band = FloatArray(9) { 0f }
        band[0] = 95f
        band[4] = 100f
        band[8] = 105f
        val output = quantiles(values = band)

        // When decoded
        val forecast = TimesFmAdapter.decode(output, 3)

        // Then no rescaling happens: the values are already prices
        assertEquals(3, forecast.median.size)
        assertEquals(100.0, forecast.median[0], 1e-6)
        assertEquals(95.0, forecast.lower[0], 1e-6)
        assertEquals(105.0, forecast.upper[0], 1e-6)
        assertEquals("timesfm", forecast.modelId)
    }

    @Test
    fun `given crossed bands from the INT8 export when decoded then the band is repaired`() {
        // Given quantiles that fall out of order, as INT8 noise can produce
        val band = floatArrayOf(100f, 101f, 99.5f, 100.5f, 98f, 102f, 101.5f, 103f, 99f)
        val output = quantiles(values = band)

        // When decoded
        val forecast = TimesFmAdapter.decode(output, 1)

        // Then the published band is non-decreasing
        assertTrue(forecast.lower[0] <= forecast.median[0])
        assertTrue(forecast.median[0] <= forecast.upper[0])
        assertEquals(100.0, forecast.lower[0], 1e-6)
        assertEquals(103.0, forecast.upper[0], 1e-6)
    }

    @Test
    fun `given a horizon beyond the graph when decoded then it is clamped`() {
        val output = quantiles()

        assertEquals(TimesFmAdapter.MAX_HORIZON, TimesFmAdapter.decode(output, 500).median.size)
    }

    @Test
    fun `given a non-finite quantile when decoded then the model is refused rather than published`() {
        val output = quantiles().also { it[0][0][0][4] = Float.NaN }

        try {
            TimesFmAdapter.decode(output, 1)
            assertFalse("decode must refuse NaN quantiles", true)
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("not finite"))
        }
    }
}
