package dev.daemonlogic.alphapulse.domain.adaptive

import dev.daemonlogic.alphapulse.domain.quant.ModelState
import java.io.File
import java.util.Locale

/** Everything the compact adaptive state file carries. */
data class AdaptiveStateSnapshot(
    val weightK: Double,
    val weightP: Double,
    val weightAlpha: Double,
    val weight4: Double,
    val weight5: Double,
    val weight6: Double,
    val mode: String,
    val regimeMeans: DoubleArray,
    val regimeVariances: DoubleArray,
    val meta: MetaLabelerSnapshot
)

/**
 * Compact on-disk state for the adaptive layer.
 *
 * One tiny `key=value` text file (a few hundred bytes) persists the W1–W5
 * weights, the Market Regime Engine's fitted emissions and the River-equivalent
 * meta-labeler parameters plus its sample count. The file is written atomically
 * (staging file then rename) so a killed process cannot leave a half state.
 */
object AdaptiveStateStore {

    const val FILE_NAME: String = "alpha_adaptive_state.txt"

    fun save(
        file: File,
        modelState: ModelState,
        regime: MarketRegimeEngine,
        metaLabeler: DecisionMetaLabeler
    ) {
        val snapshot = metaLabeler.exportSnapshot()
        val payload = buildString {
            appendLine("version=1")
            appendLine("weightK=${num(modelState.weightK)}")
            appendLine("weightP=${num(modelState.weightP)}")
            appendLine("weightAlpha=${num(modelState.weightAlpha)}")
            appendLine("weight4=${num(modelState.weight4)}")
            appendLine("weight5=${num(modelState.weight5)}")
            appendLine("weight6=${num(modelState.weight6)}")
            appendLine("mode=${modelState.mode}")
            appendLine("regimeMeans=${join(regime.exportMeans())}")
            appendLine("regimeVariances=${join(regime.exportVariances())}")
            appendLine("metaWeights=${join(snapshot.weights)}")
            appendLine("metaBias=${num(snapshot.bias)}")
            appendLine("metaMeans=${join(snapshot.means)}")
            appendLine("metaM2=${join(snapshot.m2)}")
            appendLine("metaCounts=${snapshot.featureCounts.joinToString(",")}")
            appendLine("metaSamples=${snapshot.sampleCount}")
            appendLine("metaDrift=${snapshot.driftEvents}")
        }
        val parent = file.parentFile
        if (parent != null && !parent.exists()) parent.mkdirs()
        val staging = File(file.parentFile, "${file.name}.part")
        staging.writeText(payload)
        if (file.exists()) file.delete()
        if (!staging.renameTo(file)) staging.copyTo(file, overwrite = true)
    }

    fun load(file: File): AdaptiveStateSnapshot? {
        if (!file.isFile) return null
        val values = runCatching {
            file.readLines()
                .mapNotNull { line ->
                    val separator = line.indexOf('=')
                    if (separator <= 0) null
                    else line.substring(0, separator).trim() to line.substring(separator + 1).trim()
                }
                .toMap()
        }.getOrNull() ?: return null
        if (values["version"] != "1") return null

        val regimeMeans = doubles(values["regimeMeans"])
        val regimeVariances = doubles(values["regimeVariances"])
        val metaWeights = doubles(values["metaWeights"])
        val metaMeans = doubles(values["metaMeans"])
        val metaM2 = doubles(values["metaM2"])
        val metaCounts = (values["metaCounts"] ?: "")
            .split(',')
            .mapNotNull { it.trim().toLongOrNull() }
            .toLongArray()

        return AdaptiveStateSnapshot(
            weightK = values["weightK"]?.toDoubleOrNull() ?: return null,
            weightP = values["weightP"]?.toDoubleOrNull() ?: return null,
            weightAlpha = values["weightAlpha"]?.toDoubleOrNull() ?: return null,
            weight4 = values["weight4"]?.toDoubleOrNull() ?: return null,
            weight5 = values["weight5"]?.toDoubleOrNull() ?: return null,
            weight6 = values["weight6"]?.toDoubleOrNull() ?: 0.0,
            mode = values["mode"] ?: "Baseline Init",
            regimeMeans = regimeMeans,
            regimeVariances = regimeVariances,
            meta = MetaLabelerSnapshot(
                weights = metaWeights,
                bias = values["metaBias"]?.toDoubleOrNull() ?: 0.0,
                means = metaMeans,
                m2 = metaM2,
                featureCounts = metaCounts,
                sampleCount = values["metaSamples"]?.toLongOrNull() ?: 0L,
                driftEvents = values["metaDrift"]?.toIntOrNull() ?: 0
            )
        )
    }

    /** Apply a loaded snapshot to the live objects. Returns false when nothing was saved. */
    fun restore(
        file: File,
        modelState: ModelState,
        regime: MarketRegimeEngine,
        metaLabeler: DecisionMetaLabeler
    ): Boolean {
        val snapshot = load(file) ?: return false
        modelState.weightK = snapshot.weightK
        modelState.weightP = snapshot.weightP
        modelState.weightAlpha = snapshot.weightAlpha
        modelState.weight4 = snapshot.weight4
        modelState.weight5 = snapshot.weight5
        modelState.weight6 = snapshot.weight6
        modelState.mode = snapshot.mode
        regime.restore(snapshot.regimeMeans, snapshot.regimeVariances)
        metaLabeler.restore(snapshot.meta)
        return true
    }

    private fun num(value: Double): String = String.format(Locale.US, "%.12g", value)

    private fun join(values: DoubleArray): String = values.joinToString(",") { num(it) }

    private fun doubles(raw: String?): DoubleArray =
        (raw ?: "").split(',').mapNotNull { it.trim().toDoubleOrNull() }.toDoubleArray()
}
