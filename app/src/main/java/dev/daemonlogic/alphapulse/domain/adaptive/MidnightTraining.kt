package dev.daemonlogic.alphapulse.domain.adaptive

import dev.daemonlogic.alphapulse.domain.ensemble.EnsembleWeighting
import dev.daemonlogic.alphapulse.domain.quant.ModelState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs

/** Lifecycle phase of the midnight background training pass. */
enum class TrainingPhase { IDLE, RUNNING, UPDATED, FAILED }

/** User-facing status of the midnight training job. */
data class BackgroundTrainingStatus(
    val phase: TrainingPhase = TrainingPhase.IDLE,
    val lastUpdatedAt: Long? = null,
    val message: String = "Idle"
) {
    /** Badge text: `Training (00:00 BG)...` while running, otherwise the last update time. */
    fun label(): String = when (phase) {
        TrainingPhase.RUNNING -> "Training (00:00 BG)..."
        TrainingPhase.UPDATED -> {
            val time = lastUpdatedAt?.let { millis ->
                val cal = Calendar.getInstance().apply { timeInMillis = millis }
                String.format(Locale.US, "%02d:%02d", cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE))
            } ?: "--:--"
            "Models Updated $time"
        }
        TrainingPhase.FAILED -> "Update Failed (kept live)"
        TrainingPhase.IDLE -> "Idle"
    }
}

/** Snapshot of one live adaptive state, used to train a shadow copy off the hot path. */
data class TrainingSnapshot(
    val modelState: ModelState,
    val regimeMeans: DoubleArray,
    val regimeVariances: DoubleArray,
    val meta: MetaLabelerSnapshot
)

/** Result of shadow training: a candidate state that has not touched the live one. */
data class ShadowCandidate(
    val weights: DoubleArray,
    val regimeMeans: DoubleArray,
    val regimeVariances: DoubleArray,
    val meta: MetaLabelerSnapshot,
    val trainedMembers: Int
)

/** Off-path training over a detached copy; failures return null and keep live state intact. */
object ShadowModelTrainer {

    fun train(
        live: ModelState,
        regime: MarketRegimeEngine,
        metaLabeler: DecisionMetaLabeler,
        logReturns: List<Double>,
        squaredErrors: Map<String, Double>
    ): ShadowCandidate? = runCatching {
        val shadowState = live.copy()
        if (squaredErrors.isNotEmpty()) {
            EnsembleWeighting.applyMultiplicativeWeightsUpdate(shadowState, squaredErrors)
        }
        val shadowRegime = MarketRegimeEngine()
        val currentMeans = regime.exportMeans()
        val currentVariances = regime.exportVariances()
        if (logReturns.isNotEmpty()) shadowRegime.fit(logReturns)
        if (!shadowRegime.isReady) {
            shadowRegime.restore(currentMeans, currentVariances)
        }
        ShadowCandidate(
            weights = doubleArrayOf(
                shadowState.weightK,
                shadowState.weightP,
                shadowState.weightAlpha,
                shadowState.weight4,
                shadowState.weight5,
                shadowState.weight6
            ),
            regimeMeans = shadowRegime.exportMeans(),
            regimeVariances = shadowRegime.exportVariances(),
            meta = metaLabeler.exportSnapshot(),
            trainedMembers = squaredErrors.keys.count {
                it in setOf(
                    EnsembleWeighting.MOMENTUM_ID,
                    EnsembleWeighting.TRANSFORMER_ID,
                    EnsembleWeighting.ALPHA_ID,
                    EnsembleWeighting.CHRONOS_ID,
                    EnsembleWeighting.TIMESFM_ID,
                    EnsembleWeighting.KRONOS_ID
                )
            }
        )
    }.getOrNull()
}

/** Validates and atomically swaps a trained shadow candidate into the live adaptive state. */
object ModelHotSwapManager {

    const val WEIGHT_SUM_TOLERANCE: Double = 1e-4

    fun validate(candidate: ShadowCandidate): Boolean {
        if (candidate.weights.size != 6) return false
        if (candidate.weights.any { !it.isFinite() || it < -1e-12 }) return false
        val total = candidate.weights.sum()
        if (!total.isFinite() || abs(total - 1.0) > WEIGHT_SUM_TOLERANCE) return false
        if (candidate.regimeVariances.any { !it.isFinite() || it <= 0.0 }) return false
        if (candidate.meta.weights.any { !it.isFinite() }) return false
        return true
    }

    /**
     * Checkpoint first, then swap the live objects. A failed checkpoint write leaves
     * the live pointers untouched; the previous state file stays on disk for rollback.
     */
    fun swap(
        candidate: ShadowCandidate,
        liveState: ModelState,
        regime: MarketRegimeEngine,
        metaLabeler: DecisionMetaLabeler,
        stateFile: File?
    ): Boolean {
        if (!validate(candidate)) return false
        val weights = candidate.weights
        val candidateState = liveState.copy().apply {
            weightK = weights[0]
            weightP = weights[1]
            weightAlpha = weights[2]
            weight4 = weights[3]
            weight5 = weights[4]
            weight6 = weights[5]
            mode = "Nightly Trained"
        }
        val probeRegime = MarketRegimeEngine()
        probeRegime.restore(candidate.regimeMeans, candidate.regimeVariances)
        val probeMeta = DecisionMetaLabeler()
        probeMeta.restore(candidate.meta)

        if (stateFile != null) {
            val wrote = runCatching {
                AdaptiveStateStore.save(stateFile, candidateState, probeRegime, probeMeta)
                stateFile.isFile
            }.getOrDefault(false)
            if (!wrote) return false
        }

        liveState.weightK = candidateState.weightK
        liveState.weightP = candidateState.weightP
        liveState.weightAlpha = candidateState.weightAlpha
        liveState.weight4 = candidateState.weight4
        liveState.weight5 = candidateState.weight5
        liveState.weight6 = candidateState.weight6
        liveState.mode = candidateState.mode
        regime.restore(candidate.regimeMeans, candidate.regimeVariances)
        metaLabeler.restore(candidate.meta)
        return true
    }
}

/**
 * Runtime bridge between the live adaptive engines and the midnight training worker.
 *
 * The repository registers the live objects it evaluates with; the worker and the
 * manual trigger call [runNightlyTraining], which trains a shadow copy, validates it
 * and hot-swaps it only when every invariant holds. On any failure the live state is
 * kept and the badge reports `Update Failed (kept live)`.
 */
object AdaptiveRuntime {

    private val _status = MutableStateFlow(BackgroundTrainingStatus())
    val status: StateFlow<BackgroundTrainingStatus> = _status.asStateFlow()

    private var liveModelState: ModelState? = null
    private var liveRegime: MarketRegimeEngine? = null
    private var liveMeta: DecisionMetaLabeler? = null
    private var stateFile: File? = null
    private var recentReturns: List<Double> = emptyList()
    private var recentErrors: Map<String, Double> = emptyMap()

    fun registerLive(
        modelState: ModelState,
        regime: MarketRegimeEngine,
        metaLabeler: DecisionMetaLabeler,
        stateFile: File?,
        logReturns: List<Double> = emptyList(),
        squaredErrors: Map<String, Double> = emptyMap()
    ) {
        liveModelState = modelState
        liveRegime = regime
        liveMeta = metaLabeler
        this.stateFile = stateFile
        if (logReturns.isNotEmpty()) recentReturns = logReturns
        if (squaredErrors.isNotEmpty()) recentErrors = squaredErrors
    }

    /** Run the full shadow-train → validate → hot-swap pass. Returns true when swapped. */
    fun runNightlyTraining(nowMs: Long = System.currentTimeMillis()): Boolean {
        val state = liveModelState
        val regime = liveRegime
        val meta = liveMeta
        if (state == null || regime == null || meta == null) {
            _status.value = BackgroundTrainingStatus(
                TrainingPhase.FAILED,
                nowMs,
                "No live adaptive state registered"
            )
            return false
        }
        _status.value = BackgroundTrainingStatus(TrainingPhase.RUNNING, nowMs, "Training shadow copy")
        val candidate = ShadowModelTrainer.train(state, regime, meta, recentReturns, recentErrors)
        if (candidate == null || !ModelHotSwapManager.validate(candidate)) {
            _status.value = BackgroundTrainingStatus(
                TrainingPhase.FAILED,
                nowMs,
                "Shadow candidate failed validation"
            )
            return false
        }
        val swapped = ModelHotSwapManager.swap(candidate, state, regime, meta, stateFile)
        _status.value = if (swapped) {
            BackgroundTrainingStatus(TrainingPhase.UPDATED, nowMs, "Models updated")
        } else {
            BackgroundTrainingStatus(TrainingPhase.FAILED, nowMs, "Checkpoint write failed")
        }
        return swapped
    }

    /** Test seam: clear registration and reset the badge. */
    fun resetForTest() {
        liveModelState = null
        liveRegime = null
        liveMeta = null
        stateFile = null
        recentReturns = emptyList()
        recentErrors = emptyMap()
        _status.value = BackgroundTrainingStatus()
    }
}
