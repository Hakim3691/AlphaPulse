package dev.daemonlogic.alphapulse.domain.ml.onnx

import dev.daemonlogic.alphapulse.data.model.ModelArtifacts

/**
 * Tensor contract for the published TimesFM 3.0 ONNX graph.
 *
 * `target` [1,1,128] is the raw price window — the exact close values, not a
 * normalized series — and `forecast_quantiles` [1,1,64,9] comes back in the same
 * price space, because the export folds the instance normalization into the
 * graph. That is the difference from the retired TimesFM 2.5 graph, which took a
 * normalized `inputs`/`masks` pair and returned a normalized `point` head that
 * had to be rescaled with the window's mean and std.
 *
 * The nine channels are ascending quantile levels q10, q20 … q90. The INT8
 * export's dynamic quantization perturbs the upper layers enough that adjacent
 * bands can cross at short horizons, so [decode] repairs monotonicity with a
 * running maximum rather than publishing a crossed band.
 */
object TimesFmAdapter {

    /** Context the pinned graph was exported with. */
    const val CONTEXT_LENGTH = 128

    /** Horizon the pinned graph was exported with. */
    const val MAX_HORIZON = 64

    /** Graph input name, from the export's `onnx_config.json` (opset 18). */
    const val INPUT_NAME = "target"

    /** Graph output name, from the export's `onnx_config.json`. */
    const val OUTPUT_NAME = "forecast_quantiles"

    private const val QUANTILE_COUNT = 9
    private const val Q10_INDEX = 0
    private const val MEDIAN_INDEX = 4
    private const val Q90_INDEX = 8

    /** The trailing [CONTEXT_LENGTH] closes, ready to hand to the graph as-is. */
    data class Prepared(val target: FloatArray)

    /**
     * Take the trailing [CONTEXT_LENGTH] closes, interpolate interior gaps and
     * left-pad a shorter history by repeating its first observation.
     *
     * The graph carries no mask input, so padding is a value the model reads as
     * history; repeating the first close keeps the padded prefix flat instead of
     * injecting a zero that would change the window's scale.
     */
    fun prepare(closes: DoubleArray): Prepared {
        val clean = interpolate(closes)
        val target = FloatArray(CONTEXT_LENGTH)
        if (clean.isEmpty()) return Prepared(target)

        val tail = if (clean.size > CONTEXT_LENGTH) {
            clean.copyOfRange(clean.size - CONTEXT_LENGTH, clean.size)
        } else {
            clean
        }
        val offset = CONTEXT_LENGTH - tail.size
        for (i in 0 until offset) target[i] = tail[0].toFloat()
        for (i in tail.indices) target[offset + i] = tail[i].toFloat()
        return Prepared(target)
    }

    /**
     * Read the [1,64,9] quantile block back into a price forecast for [steps].
     *
     * Levels are already prices, so no rescaling happens here; only monotonicity
     * is repaired, once per step, across the nine bands.
     */
    fun decode(
        quantiles: Array<Array<Array<FloatArray>>>,
        steps: Int
    ): TsfmForecast {
        require(quantiles.isNotEmpty()) { "TimesFM output has no batch" }
        val variates = quantiles[0]
        require(variates.isNotEmpty()) { "TimesFM output has no variate" }
        val rows = variates[0]
        require(rows.isNotEmpty()) { "TimesFM output has no horizon rows" }
        val horizon = steps.coerceIn(1, MAX_HORIZON)
        require(rows.size >= horizon) {
            "TimesFM output covers ${rows.size} steps, need $horizon"
        }

        val median = DoubleArray(horizon)
        val lower = DoubleArray(horizon)
        val upper = DoubleArray(horizon)
        for (step in 0 until horizon) {
            val channels = rows[step]
            require(channels.size >= QUANTILE_COUNT) {
                "TimesFM output has ${channels.size} quantiles, expected $QUANTILE_COUNT"
            }
            val band = DoubleArray(QUANTILE_COUNT)
            var running = Double.NEGATIVE_INFINITY
            for (q in 0 until QUANTILE_COUNT) {
                require(channels[q].isFinite()) { "TimesFM quantile $q at step $step is not finite" }
                running = maxOf(running, channels[q].toDouble())
                band[q] = running
            }
            lower[step] = band[Q10_INDEX]
            median[step] = band[MEDIAN_INDEX]
            upper[step] = band[Q90_INDEX]
        }

        return TsfmForecast(
            modelId = ModelArtifacts.TIMESFM.modelId,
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
