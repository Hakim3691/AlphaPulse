package dev.daemonlogic.alphapulse.domain.adaptive

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Whether a model is executing learned/exported weights or a deterministic fallback. */
enum class SourceType(val label: String) {
    /** Real inference from model weights (ONNX, Cactus, or a fitted online model). */
    MODEL("model"),

    /** Deterministic calculation or hand-coded rules executing as designed. */
    DETERMINISTIC("deterministic"),

    /** Online learner active but below minimum sample count (e.g., River cold start). */
    WARMING_UP("warming_up"),

    /** Expected weights exist or are required, but execution fell back due to exception, missing file, or load refusal. */
    FALLBACK("fallback"),

    /** Required native binary or weights failed to initialize. */
    NOT_LOADED("not_loaded")
}

/**
 * Runtime health of one model / engine on the device.
 *
 * The audit table in the report is a snapshot of this structure on an arm64-v8a
 * device. The repository refreshes it after every evaluation cycle, so the
 * Telemetry tab reads live state instead of a hardcoded claim.
 */
data class ModelHealth(
    val id: String,
    val label: String,
    val engine: String,
    val abi: String,
    val sourceType: SourceType,
    val status: String,
    val fallback: String
)

/** Process-wide runtime health registry for W1–W5 and the auxiliary engines. */
object ModelHealthTelemetry {

    const val ABI: String = "arm64-v8a"

    const val W1_ID = "w1_momentum"
    const val W2_ID = "w2_context"
    const val W3_ID = "w3_anomaly"
    const val W4_ID = "w4_price"
    const val W5_ID = "w5_trajectory"
    const val W6_ID = "w6_candlestick"
    const val NEEDLE3_ID = "needle3_cactus"
    const val RIVER_ID = "river_meta_labeler"
    const val REGIME_ID = "market_regime"
    const val LIQUIDITY_ID = "liquidity_execution"
    const val NEWS_ID = "news_catalyst"

    private val defaults: List<ModelHealth> = listOf(
        ModelHealth(
            W1_ID, "W1 Momentum Engine", "Momentum hand-coded math",
            ABI, SourceType.DETERMINISTIC, "Deterministic momentum score", "Deterministic QuantMath"
        ),
        ModelHealth(
            W2_ID, "W2 Context Engine", "Transformer hand-coded math",
            ABI, SourceType.DETERMINISTIC, "Deterministic context score", "Deterministic QuantMath"
        ),
        ModelHealth(
            W3_ID, "W3 Anomaly Engine", "Alpha hand-coded residual",
            ABI, SourceType.DETERMINISTIC, "Deterministic alpha residual", "Deterministic QuantMath"
        ),
        ModelHealth(
            W4_ID, "W4 Price Engine", "Chronos-3 Mini ONNX (amazon/chronos-3-mini export)",
            ABI, SourceType.MODEL, "ONNX Chronos-3 Mini inference", "None"
        ),
        ModelHealth(
            W5_ID, "W5 Trajectory Engine", "TimesFM-3.0 ONNX (google/timesfm-3.0-pytorch export)",
            ABI, SourceType.MODEL, "ONNX TimesFM-3.0 inference", "None"
        ),
        ModelHealth(
            W6_ID, "W6 Candlestick Engine", "Kronos-small (NeoQuasar/Kronos-small safetensors)",
            ABI, SourceType.MODEL, "Kronos-small ONNX inference", "Kronos load error"
        ),
        ModelHealth(
            NEEDLE3_ID, "AI Decision Engine (Cactus Needle 3)", "Cactus static engine (android-arm64/libneedle.a)",
            ABI, SourceType.MODEL, "Cactus arm64-v8a inference", "Needle3 load error"
        ),
        ModelHealth(
            RIVER_ID, "River Meta-Labeler", "River StandardScaler + Hoeffding Adaptive Tree",
            ABI, SourceType.WARMING_UP, "Cold start (0 outcomes)", "Needle 3 raw confidence"
        ),
        ModelHealth(
            REGIME_ID, "Market Regime Engine", "3-state Gaussian HMM (Kotlin fit)",
            ABI, SourceType.MODEL, "HMM regime active", "Default trending"
        ),
        ModelHealth(
            LIQUIDITY_ID, "Liquidity Execution Engine", "DeepLOB deterministic L2 reader",
            ABI, SourceType.DETERMINISTIC, "L2 depth-imbalance rules", "Deterministic L2 imbalance"
        ),
        ModelHealth(
            NEWS_ID, "News Catalyst Engine", "DeBERTa-v3-xsmall (optional external weights)",
            ABI, SourceType.MODEL, "DeBERTa inference running", "DeBERTa load error"
        )
    )

    private val _entries = MutableStateFlow(defaults.associateBy { it.id })
    val entries: StateFlow<Map<String, ModelHealth>> = _entries.asStateFlow()

    /** All eleven rows in the audit-table order. */
    fun snapshot(): List<ModelHealth> = defaults.map { _entries.value[it.id] ?: it }

    fun entry(id: String): ModelHealth? = _entries.value[id]

    fun report(health: ModelHealth) {
        _entries.update { it + (health.id to health) }
    }

    fun report(
        id: String,
        sourceType: SourceType,
        status: String,
        fallback: String
    ) {
        val base = _entries.value[id] ?: return
        report(
            base.copy(
                sourceType = sourceType,
                status = status,
                fallback = fallback
            )
        )
    }

    /** Test seam: restore the defaults before a scenario reports its own rows. */
    fun reset() {
        _entries.value = defaults.associateBy { it.id }
    }
}
