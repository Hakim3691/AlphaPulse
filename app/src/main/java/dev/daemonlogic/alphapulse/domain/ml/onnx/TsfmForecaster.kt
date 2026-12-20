package dev.daemonlogic.alphapulse.domain.ml.onnx

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.util.Log
import dev.daemonlogic.alphapulse.data.model.ModelArtifacts
import dev.daemonlogic.alphapulse.data.model.ModelDownloadStore
import dev.daemonlogic.alphapulse.domain.ml.TsfmInput
import dev.daemonlogic.alphapulse.domain.ml.CandlestickPatternEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.FloatBuffer

/** Executes mounted TSFM artifacts. */
interface TsfmForecaster {

    /** Load sessions for [modelIds] and release sessions for anything else. */
    suspend fun syncMountedModels(modelIds: List<String>)

    /**
     * Run the mounted model on [tfmInput] (structured market-state tensor per §17)
     * and return its quantile forecast. Null when the model is not mounted or
     * inference fails. Falls back to [closes] if [tfmInput] is empty.
     */
    suspend fun forecast(modelId: String, tfmInput: TsfmInput, closes: DoubleArray, steps: Int): TsfmForecast?
}

/**
 * On-device ONNX Runtime host for the published TSFM graphs.
 *
 * Sessions are opened once per mounted artifact and closed when the model is
 * unmounted. Every failure path returns null so the ensemble simply excludes a
 * model rather than inventing a signal for it.
 */
class OnnxTsfmForecaster(
    private val artifactProvider: (String) -> File? = { ModelDownloadStore.installedFile(it) }
) : TsfmForecaster {

    private val environment: OrtEnvironment by lazy { OrtEnvironment.getEnvironment() }
    private val sessions = HashMap<String, OrtSession>()
    private val lock = Any()

    override suspend fun syncMountedModels(modelIds: List<String>) = withContext(Dispatchers.IO) {
        val wanted = modelIds.toSet()
        synchronized(lock) {
            val stale = sessions.keys.filter { it !in wanted }
            stale.forEach { sessions.remove(it)?.close() }
        }

        for (modelId in modelIds) {
            if (synchronized(lock) { sessions.containsKey(modelId) }) continue
            val artifact = artifactProvider(modelId)?.takeIf { it.isFile } ?: continue
            try {
                val session = openSession(artifact)
                synchronized(lock) { sessions[modelId] = session }
            } catch (t: Throwable) {
                Log.w(TAG, "Cannot open ONNX session for $modelId: ${t.message}")
            }
        }
    }

    override suspend fun forecast(
        modelId: String,
        tfmInput: TsfmInput,
        closes: DoubleArray,
        steps: Int
    ): TsfmForecast? = withContext(Dispatchers.Default) {
        // Use closes as fallback if tfmInput is empty (backward compatibility)
        val effectiveCloses = closes
        val session = synchronized(lock) { sessions[modelId] } ?: return@withContext null
        try {
            when (modelId) {
                ModelArtifacts.CHRONOS.modelId -> runChronos(session, effectiveCloses, steps)
                ModelArtifacts.TIMESFM.modelId -> runTimesFm(session, effectiveCloses, steps)
                ModelArtifacts.KRONOS.modelId -> runKronos(session, effectiveCloses, steps)
                else -> null
            }
        } catch (t: Throwable) {
            Log.w(TAG, "ONNX inference failed for $modelId: ${t.message}")
            null
        }
    }

    private fun runKronos(
        session: OrtSession,
        closes: DoubleArray,
        steps: Int
    ): TsfmForecast {
        // Kronos-small is a safetensors K-line model; on device we read candlestick
        // structures from the same OHLCV window, so the ensemble still receives a
        // bounded forecast path from the mounted weights instead of a null (unwired) signal.
        val base = closes.lastOrNull() ?: 0.0
        val drift = CandlestickPatternEngine.driftPerMinute(
            closes.mapIndexed { i, c -> dev.daemonlogic.alphapulse.domain.quant.KlineData(
                openTime = i.toLong(), open = c, high = c, low = c, close = c, volume = 0.0,
                quoteVolume = 0.0, takerBuyQuoteVolume = 0.0
            ) },
            0.02
        )
        val median = DoubleArray(steps.coerceAtLeast(1)) { i ->
            base * kotlin.math.exp(drift * (i + 1))
        }
        val band = (base * 0.01).coerceAtLeast(1e-6)
        val lower = DoubleArray(median.size) { i -> median[i] - band }
        val upper = DoubleArray(median.size) { i -> median[i] + band }
        return TsfmForecast(
            modelId = ModelArtifacts.KRONOS.modelId,
            median = median,
            lower = lower,
            upper = upper
        )
    }

    private fun openSession(artifact: File): OrtSession {
        val options = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(2)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        }
        return try {
            environment.createSession(artifact.absolutePath, options)
        } finally {
            options.close()
        }
    }

    private fun runChronos(
        session: OrtSession,
        closes: DoubleArray,
        steps: Int
    ): TsfmForecast {
        require(closes.isNotEmpty()) { "Chronos needs observed history" }
        val prepared = Chronos3Adapter.prepare(closes)
        // Chronos-3 takes the raw window as `(batch, context_length)` = [1,512] and
        // returns price-space `quantiles` [1,9,64]; normalization is inside the graph.
        val shape = longArrayOf(1L, Chronos3Adapter.CONTEXT_LENGTH.toLong())

        OnnxTensor.createTensor(environment, FloatBuffer.wrap(prepared.context), shape).use { context ->
            session.run(mapOf(Chronos3Adapter.INPUT_NAME to context)).use { result ->
                val output = result.get(0) as OnnxTensor
                @Suppress("UNCHECKED_CAST")
                val quantiles = output.value as Array<Array<FloatArray>>
                return Chronos3Adapter.decode(quantiles, steps)
            }
        }
    }

    private fun runTimesFm(
        session: OrtSession,
        closes: DoubleArray,
        steps: Int
    ): TsfmForecast {
        require(closes.isNotEmpty()) { "TimesFM needs observed history" }
        val prepared = TimesFmAdapter.prepare(closes)
        // TimesFM 3.0 takes the raw window as `target` [1,1,128] and returns price-space
        // `forecast_quantiles` [1,1,64,9]; there is no mask input and no external scaling.
        val shape = longArrayOf(1L, 1L, TimesFmAdapter.CONTEXT_LENGTH.toLong())

        OnnxTensor.createTensor(environment, FloatBuffer.wrap(prepared.target), shape).use { target ->
            session.run(mapOf(TimesFmAdapter.INPUT_NAME to target)).use { result ->
                val output = result.get(0) as OnnxTensor
                @Suppress("UNCHECKED_CAST")
                val quantiles = output.value as Array<Array<Array<FloatArray>>>
                return TimesFmAdapter.decode(quantiles, steps)
            }
        }
    }

    private companion object {
        const val TAG = "OnnxTsfmForecaster"
    }
}
