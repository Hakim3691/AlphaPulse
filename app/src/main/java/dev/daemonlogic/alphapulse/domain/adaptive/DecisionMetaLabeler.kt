package dev.daemonlogic.alphapulse.domain.adaptive

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Input features for the Stage 2 meta-labeler.
 *
 * Stage 1 is Needle 3's directional proposal (sign + raw confidence). Stage 2
 * predicts the true probability that the proposal succeeds from those two terms
 * plus the ensemble alignment, cone width, book pain, model dispersion, DeepLOB
 * micro-pressure, News Catalyst sentiment and the binary regime flags.
 */
data class MetaFeatures(
    val needleActionSign: Double,
    val needleRawConf: Double,
    val ensembleAlignment: Double,
    val coneWidthPct: Double,
    val lobPain: Double,
    val dispersion: Double,
    val microPressureScore: Double,
    val newsSentiment: Double,
    val isTrending: Double,
    val isChop: Double
) {
    fun toVector(): DoubleArray = doubleArrayOf(
        needleActionSign,
        needleRawConf,
        ensembleAlignment,
        coneWidthPct,
        lobPain,
        dispersion,
        microPressureScore,
        newsSentiment,
        isTrending,
        isChop
    )
}

/** Exportable state of [DecisionMetaLabeler], so the warmed model survives a restart. */
data class MetaLabelerSnapshot(
    val weights: DoubleArray,
    val bias: Double,
    val means: DoubleArray,
    val m2: DoubleArray,
    val featureCounts: LongArray,
    val sampleCount: Long,
    val driftEvents: Int
)

/**
 * Stage 2 calibrator — a bounded online adaptive classifier.
 *
 * It is the Android-compatible equivalent of the `river` pipeline
 * (`StandardScaler` + `HoeffdingAdaptiveTreeClassifier` with ADWIN drift
 * detection): per-feature online standardisation, a logistic decision head
 * updated after every settled trade, a strictly capped outcome ring buffer and
 * a drift check that compares the success rates of the two window halves.
 * [stopMemManagement] semantics are enforced by fixed-size arrays only: the
 * model never grows past [memoryCap] outcomes and ten weights.
 *
 * Before [AdaptiveConfig.META_LABELER_COLD_START_SAMPLES] outcomes exist the
 * calibrator is a passthrough (`isColdStart`): the engine keeps the Stage 1
 * confidence instead of inventing a calibrated probability from nothing.
 */
class DecisionMetaLabeler(
    private val learningRate: Double = AdaptiveConfig.META_LABELER_LEARNING_RATE,
    private val weightDecay: Double = AdaptiveConfig.META_LABELER_WEIGHT_DECAY,
    private val memoryCap: Int = AdaptiveConfig.META_LABELER_MEMORY_CAP,
    private val driftTolerance: Double = AdaptiveConfig.META_LABELER_DRIFT_TOLERANCE,
    private val driftMinSamples: Int = AdaptiveConfig.META_LABELER_DRIFT_MIN_SAMPLES,
    private val coldStartSamples: Int = AdaptiveConfig.META_LABELER_COLD_START_SAMPLES,
    private val featureCount: Int = AdaptiveConfig.META_LABELER_FEATURE_COUNT
) {

    private val weights = DoubleArray(featureCount)
    private val means = DoubleArray(featureCount)
    private val m2 = DoubleArray(featureCount)
    private val featureCounts = LongArray(featureCount)
    private var bias = 0.0

    private val outcomes = IntArray(memoryCap.coerceAtLeast(1))
    private var outcomeCount = 0
    private var outcomeCursor = 0

    /** Settled trade outcomes the calibrator has learned from. */
    var sampleCount: Long = 0
        private set

    /** Times the ADWIN-style drift check reset the model. */
    var driftEvents: Int = 0
        private set

    /** True while the calibrator has too few outcomes to calibrate. */
    val isColdStart: Boolean
        get() = sampleCount < coldStartSamples

    /** Outcomes currently held in the bounded drift window. */
    val storedOutcomes: Int
        get() = outcomeCount

    /** Width of the feature vector the calibrator reads. */
    val featureWidth: Int
        get() = featureCount

    /** Calibrated probability in [0.0, 1.0] that the proposed direction succeeds. */
    fun probability(features: MetaFeatures): Double {
        val vector = features.toVector()
        var z = bias
        for (index in 0 until minOf(featureCount, vector.size)) {
            z += weights[index] * standardize(index, vector[index])
        }
        return sigmoid(z)
    }

    /**
     * Learn one settled outcome: [success] is true when the proposal's direction
     * was right. Never throws; a non-finite feature contributes nothing.
     */
    fun learn(features: MetaFeatures, success: Boolean) {
        val vector = features.toVector()
        val prediction = probability(features)
        val target = if (success) 1.0 else 0.0
        val error = target - prediction

        for (index in 0 until minOf(featureCount, vector.size)) {
            val scaled = standardize(index, vector[index])
            val updated = weights[index] * (1.0 - weightDecay) + learningRate * error * scaled
            weights[index] = updated.coerceIn(
                -AdaptiveConfig.META_WEIGHT_CLAMP,
                AdaptiveConfig.META_WEIGHT_CLAMP
            )
        }
        bias = (bias + learningRate * error).coerceIn(
            -AdaptiveConfig.META_WEIGHT_CLAMP,
            AdaptiveConfig.META_WEIGHT_CLAMP
        )

        updateStats(vector)
        recordOutcome(if (success) 1 else 0)
        sampleCount += 1
        detectDrift()
    }

    /** Export every parameter for the compact state file. */
    fun exportSnapshot(): MetaLabelerSnapshot = MetaLabelerSnapshot(
        weights = weights.copyOf(),
        bias = bias,
        means = means.copyOf(),
        m2 = m2.copyOf(),
        featureCounts = featureCounts.copyOf(),
        sampleCount = sampleCount,
        driftEvents = driftEvents
    )

    /** Restore parameters saved by [exportSnapshot]. */
    fun restore(snapshot: MetaLabelerSnapshot) {
        val width = minOf(featureCount, snapshot.weights.size)
        for (index in 0 until width) {
            weights[index] = snapshot.weights[index]
            means[index] = snapshot.means.getOrElse(index) { 0.0 }
            m2[index] = snapshot.m2.getOrElse(index) { 0.0 }
            featureCounts[index] = snapshot.featureCounts.getOrElse(index) { 0L }
        }
        bias = snapshot.bias
        sampleCount = snapshot.sampleCount
        driftEvents = snapshot.driftEvents
        outcomeCount = 0
        outcomeCursor = 0
    }

    private fun standardize(index: Int, value: Double): Double {
        if (!value.isFinite()) return 0.0
        if (featureCounts[index] < 2) return value
        val variance = m2[index] / max(1L, featureCounts[index] - 1)
        val deviation = sqrt(max(variance, AdaptiveConfig.META_MIN_VARIANCE))
        return ((value - means[index]) / deviation).coerceIn(
            -AdaptiveConfig.META_STANDARDIZED_CLAMP,
            AdaptiveConfig.META_STANDARDIZED_CLAMP
        )
    }

    private fun updateStats(vector: DoubleArray) {
        for (index in 0 until minOf(featureCount, vector.size)) {
            val value = vector[index]
            if (!value.isFinite()) continue
            featureCounts[index] += 1
            val delta = value - means[index]
            means[index] += delta / featureCounts[index]
            m2[index] += delta * (value - means[index])
        }
    }

    private fun recordOutcome(success: Int) {
        if (memoryCap <= 0) return
        outcomes[outcomeCursor] = success
        outcomeCursor = (outcomeCursor + 1) % outcomes.size
        if (outcomeCount < outcomes.size) outcomeCount += 1
    }

    private fun detectDrift() {
        if (outcomeCount < driftMinSamples) return
        val half = outcomeCount / 2
        if (half < 1) return
        var older = 0
        var newer = 0
        val start = (outcomeCursor - outcomeCount + outcomes.size) % outcomes.size
        for (position in 0 until outcomeCount) {
            val value = outcomes[(start + position) % outcomes.size]
            if (position < outcomeCount - half) older += value else newer += value
        }
        val olderRate = older.toDouble() / (outcomeCount - half)
        val newerRate = newer.toDouble() / half
        if (abs(olderRate - newerRate) > driftTolerance) {
            driftEvents += 1
            for (index in 0 until featureCount) weights[index] *= AdaptiveConfig.META_DRIFT_DECAY
            bias *= AdaptiveConfig.META_DRIFT_DECAY
            outcomeCount = 0
            outcomeCursor = 0
        }
    }

    private fun sigmoid(value: Double): Double = when {
        value >= 0.0 -> {
            val z = exp(-value.coerceAtMost(60.0))
            1.0 / (1.0 + z)
        }
        else -> {
            val z = exp(value.coerceAtLeast(-60.0))
            z / (1.0 + z)
        }
    }

}
