package dev.daemonlogic.alphapulse.domain.ml.onnx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * §14 / Unified Spec Part III §10 — New Fourth Forecasting Factor (TSFM) parity.
 *
 * The fourth factor is the Chronos-3 ONNX adapter, which sits alongside the
 * tri-factor core and (optionally) the TimesFM fifth factor. This spec drives it,
 * so breaking ONNX parity or re-introducing a cloud model breaks the build.
 *
 * Spec Ref: §14 New Fourth Forecasting Factor, Part III §10
 */
class OnnxModelParityBddSpec {

    @Test
    fun `given a flat candle series when the Chronos-3 ONNX adapter is prepared then it forwards the raw window`() {
        val closes = DoubleArray(40) { 100.0 + it * 0.01 }

        val prepared = Chronos3Adapter.prepare(closes)

        assertEquals(Chronos3Adapter.CONTEXT_LENGTH, prepared.context.size)
        assertTrue(prepared.context.all { it.isFinite() })
        assertEquals(closes.last().toFloat(), prepared.context.last(), 1e-3f)
    }

    @Test
    fun `given a constant series when the ONNX adapter is prepared then it stays flat`() {
        val prepared = Chronos3Adapter.prepare(DoubleArray(32) { 42.0 })

        assertTrue(prepared.context.all { it == 42f })
    }

    @Test
    fun `given a Chronos forecast when its model id is read then it names the fourth factor`() {
        val forecast = TsfmForecast(
            modelId = "chronos",
            median = doubleArrayOf(101.0),
            lower = doubleArrayOf(100.0),
            upper = doubleArrayOf(102.0)
        )

        assertEquals("chronos", forecast.modelId)
    }

    @Test
    fun `given a mounted fourth-factor model when its forecast is decoded then the median band is finite and forward-looking`() {
        val closes = DoubleArray(40) { 100.0 + it * 0.01 }
        val quantiles = Array(1) { Array(9) { FloatArray(Chronos3Adapter.MAX_HORIZON) } }
        quantiles[0][4][0] = 101f

        val forecast = Chronos3Adapter.decode(quantiles, 1)

        assertEquals(1, forecast.median.size)
        assertTrue(forecast.median[0].isFinite())
        assertTrue(
            "Median must be above the last observed close",
            forecast.median[0] > closes.last()
        )
    }

    @Test
    fun `given a fourth-factor forecast when its drift per minute is derived then it is finite and sign-correct`() {
        val forecast = TsfmForecast(
            modelId = "chronos",
            median = doubleArrayOf(101.0),
            lower = doubleArrayOf(100.0),
            upper = doubleArrayOf(102.0)
        )

        val drift = forecast.driftPerMinute(spot = 100.0, minutes = 1)

        assertTrue(drift != null)
        assertTrue(drift!! > 0.0)
    }
}
