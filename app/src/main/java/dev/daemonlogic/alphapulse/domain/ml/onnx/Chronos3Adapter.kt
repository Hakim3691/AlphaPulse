package dev.daemonlogic.alphapulse.domain.ml.onnx

import dev.daemonlogic.alphapulse.data.model.ModelArtifacts

/**
 * Tensor contract for the Chronos-3 Mini graph that
 * `tools/export/export_chronos3_onnx.py` publishes.
 *
 * `context` [1,512] is the raw close window and `quantiles` [1,9,64] comes
 * back in price space: Chronos-3 normalizes inside the graph (an arcsinh
 * instance norm, inverted before the head), so — unlike the retired Chronos-Bolt
 * graph — there is no caller-side loc/scale and no mask input. The nine channels
 * are the checkpoint's 0.1 … 0.9 levels, gathered at export time from its 103
 * quantile head.
 *
 * INT8 dynamic quantization can nudge two adjacent bands across each other at
 * short horizons, so [decode] repairs monotonicity with a running maximum rather
 * than publishing a crossed band.
 */
object Chronos3Adapter {

    /** Context the published graph was exported with (32 patches of 16). */
    const val CONTEXT_LENGTH = 512

    /** Horizon the published graph was exported with (4 output patches of 16). */
    const val MAX_HORIZON = 64

    /** Graph input name. */
    const val INPUT_NAME = "context"

    /** Graph output name. */
    const val OUTPUT_NAME = "quantiles"

    private const val QUANTILE_COUNT = 9
    private const val Q10_INDEX = 0
    private const val MEDIAN_INDEX = 4
    private const val Q90_INDEX = 8

    /** The trailing [CONTEXT_LENGTH] closes, ready to hand to the graph as-is. */
    data class Prepared(val context: FloatArray)

    /**
     * Take the trailing [CONTEXT_LENGTH] closes, interpolate interior gaps and
     * left-pad a shorter history by repeating its first observation.
     *
     * The graph carries no mask, so padding is read as history; repeating the
     * first close keeps the padded prefix flat instead of injecting a zero.
     */
    fun prepare(closes: DoubleArray): Prepared {
        val clean = interpolate(closes)
        val context = FloatArray(CONTEXT_LENGTH)
        if (clean.isEmpty()) return Prepared(context)

        val tail = if (clean.size > CONTEXT_LENGTH) {
            clean.copyOfRange(clean.size - CONTEXT_LENGTH, clean.size)
        } else {
            clean
        }
        val offset = CONTEXT_LENGTH - tail.size
        for (i in 0 until offset) context[i] = tail[0].toFloat()
        for (i in tail.indices) context[offset + i] = tail[i].toFloat()
        return Prepared(context)
    }

    /**
     * Read the [1,9,64] quantile block back into a price forecast for [steps].
     *
     * Levels are already prices, so no rescaling happens here; only monotonicity
     * is repaired, once per step, across the nine bands.
     */
    fun decode(
        quantiles: Array<Array<FloatArray>>,
        steps: Int
    ): TsfmForecast {
        require(quantiles.isNotEmpty()) { "Chronos output has no batch" }
        val rows = quantiles[0]
        require(rows.size >= QUANTILE_COUNT) {
            "Chronos output has ${rows.size} quantiles, expected $QUANTILE_COUNT"
        }
        val horizon = steps.coerceIn(1, MAX_HORIZON)
        require(rows[MEDIAN_INDEX].size >= horizon) {
            "Chronos output covers ${rows[MEDIAN_INDEX].size} steps, need $horizon"
        }

        val median = DoubleArray(horizon)
        val lower = DoubleArray(horizon)
        val upper = DoubleArray(horizon)
        for (step in 0 until horizon) {
            var running = Double.NEGATIVE_INFINITY
            val band = DoubleArray(QUANTILE_COUNT)
            for (q in 0 until QUANTILE_COUNT) {
                val value = rows[q][step]
                require(value.isFinite()) { "Chronos quantile $q at step $step is not finite" }
                running = maxOf(running, value.toDouble())
                band[q] = running
            }
            lower[step] = band[Q10_INDEX]
            median[step] = band[MEDIAN_INDEX]
            upper[step] = band[Q90_INDEX]
        }

        return TsfmForecast(
            modelId = ModelArtifacts.CHRONOS.modelId,
            median = median,
            lower = lower,
            upper = upper
        )
    }

    /**
     * Drop leading gaps, linearly interpolate interior ones and carry the last
     * observation over trailing gaps. Returns an empty array when fully missing.
     */
    internal fun interpolate(values: DoubleArray): DoubleArray {
        if (values.isEmpty()) return DoubleArray(0)
        val first = values.indexOfFirst { it.isFinite() }
        if (first < 0) return DoubleArray(0)

        val out = values.copyOfRange(first, values.size)
        var lastValid = out[0]
        var lastIndex = 0
        for (i in out.indices) {
            if (out[i].isFinite()) {
                lastValid = out[i]
                lastIndex = i
                continue
            }
            val next = (i + 1 until out.size).firstOrNull { out[it].isFinite() }
            out[i] = if (next != null) {
                lastValid + (out[next] - lastValid) * (i - lastIndex) / (next - lastIndex)
            } else {
                lastValid
            }
        }
        return out
    }
}
