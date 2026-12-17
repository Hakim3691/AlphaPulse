package dev.daemonlogic.alphapulse.data.model

/** Public Hugging Face artifact host; overridable for mirrors and tests. */
const val HUGGING_FACE_BASE_URL = "https://huggingface.co"

/**
 * A single downloadable model artifact, pinned to an exact revision and
 * checksum so what the device mounts is byte-for-byte what was published.
 */
data class ModelArtifactSource(
    val modelId: String,
    val displayName: String,
    val microcopy: String,
    val repoId: String,
    val filePath: String,
    val sizeBytes: Long,
    val sha256: String,
    /** The upstream checkpoint this artifact was exported from, when it is not [repoId]. */
    val upstreamUrl: String? = null,
    /** Set when the artifact is served by a layout other than `<host>/<repo>/resolve/main`. */
    val explicitDownloadUrl: String? = null,
    val baseUrl: String = HUGGING_FACE_BASE_URL
) {
    /** Direct download URL on the artifact host. */
    val downloadUrl: String
        get() = explicitDownloadUrl ?: "$baseUrl/$repoId/resolve/main/$filePath"

    /** File name written under the model's private directory. */
    val fileName: String
        get() = filePath.substringAfterLast('/')

    val sizeMb: Int
        get() = ((sizeBytes + MEBIBYTE - 1) / MEBIBYTE).toInt()

    private companion object {
        const val MEBIBYTE = 1024L * 1024L
    }
}

/**
 * The published ONNX artifacts the dock installs.
 *
 * Both are ONNX Runtime builds of the upstream TSFMs, quantized to INT8 for
 * on-device inference. Sizes and SHA-256 digests are pinned to the exact bytes
 * that were released, so [ModelArtifactInstaller] verifies what it mounts (see
 * `ModelArtifactSourceContractTest`, run in CI).
 */
object ModelArtifacts {

    /**
     * Chronos-3 Mini (`amazon/chronos-3-mini`), INT8, context 512 / horizon 64.
     *
     * The upstream checkpoint publishes safetensors only, so the graph is built
     * by `tools/export/export_chronos3_onnx.py` and served from this repository's
     * `models-chronos3-mini-onnx-v1` release; [explicitDownloadUrl] is what makes
     * a GitHub release asset resolvable instead of a Hugging Face repo path.
     */
    val CHRONOS = ModelArtifactSource(
        modelId = "chronos",
        displayName = "Chronos-3 Mini",
        microcopy = "Zero-shot forecaster",
        repoId = "Hakim3691/AlphaPulse",
        filePath = "chronos3-mini-c512-h64-int8.onnx",
        sizeBytes = 50_081_177L,
        sha256 = "6f9f2d01d3b11dea5729c497095fddf32a19dd36cdf6d2cfa1f62a5daa4510df",
        upstreamUrl = "https://huggingface.co/amazon/chronos-3-mini",
        explicitDownloadUrl = "https://github.com/Hakim3691/AlphaPulse/releases/download/" +
            "models-chronos3-mini-onnx-v1/chronos3-mini-c512-h64-int8.onnx"
    )

    /**
     * TimesFM 3.0, INT8, context 128 / horizon 64 — the ONNX export published for
     * `google/timesfm-3.0-pytorch` (the upstream checkpoint ships safetensors only).
     * The export folds normalization into the graph, so the adapter hands it raw
     * prices and reads price-space quantiles back. Its licence is the upstream
     * non-commercial TimesFM licence: the app downloads it from the exporter and
     * does not redistribute the weights.
     */
    val TIMESFM = ModelArtifactSource(
        modelId = "timesfm",
        displayName = "TimesFM 3.0",
        microcopy = "Long-context transformer",
        repoId = "yasserrmd/timesfm-3.0-onnx",
        filePath = "timesfm3-int8-full-c128-h64.onnx",
        sizeBytes = 338_353_269L,
        sha256 = "24b41f1e72ca5c980b21ba336e7ee1f8319dd91fbcfda0944ba22784649ffb61",
        upstreamUrl = "https://huggingface.co/google/timesfm-3.0-pytorch"
    )

    /**
     * Cactus Needle 3 - the on-device edge/orchestration model of §30.
     *
     * Unlike the two TSFMs above this is a `.cact` checkpoint: the bytes are
     * downloaded and verified here exactly like any other artifact, while the
     * Cactus static engine (android-arm64/libneedle.a + needle.h, pinned in
     * [dev.daemonlogic.alphapulse.domain.decision.DecisionModelCatalog]) is what will
     * actually execute them. Size and digest were taken from the published file
     * (35,335,380 bytes; sha-256 c9d915ec…70c38), so the installer rejects any
     * truncated or tampered download before it can be mounted.
     *
     * Downloads of this artifact are additionally gated by the HardwareGatekeeper:
     * a device below the mid-tier line (< 3.5 GB RAM or < 4 CPU cores) cannot
     * request it at all.
     */
    val NEEDLE3 = ModelArtifactSource(
        modelId = "needle3",
        displayName = "Cactus Needle 3",
        microcopy = "Edge orchestration model",
        repoId = "Cactus-Compute/needle3",
        filePath = "needle3.cact",
        sizeBytes = 35_335_380L,
        sha256 = "c9d915eca282ed42d1a09b143b592adb4cc6744ffe2d294adf5cfc5548170c38"
    )

    /**
     * News Catalyst Engine (v1.1.0) — the optional Hugging Face DeBERTa-v3-xsmall
     * tweet-sentiment checkpoint. When the user has not downloaded it the engine
     * reports `Not Downloaded` and contributes a neutral 0.0 sentiment with no veto.
     * Size and digest are pinned to the published `model.safetensors` blob.
     */
    val NEWS_CATALYST = ModelArtifactSource(
        modelId = "news_catalyst",
        displayName = "News Catalyst Engine",
        microcopy = "DeBERTa-v3-xsmall news sentiment",
        repoId = "agentlans/deberta-v3-xsmall-tweet-sentiment",
        filePath = "model.safetensors",
        sizeBytes = 283_345_892L,
        sha256 = "6d409f4c47a59f5d02804567f6dd515ad4bf7f73442f253b41e6d1bb795d1243",
        upstreamUrl = "https://huggingface.co/agentlans/deberta-v3-xsmall-tweet-sentiment"
    )

    /**
     * Kronos-small (v1.1.3) — the W6 Candlestick Engine's external weights.
     * Published safetensors checkpoint of `NeoQuasar/Kronos-small` (24.7M
     * parameters), pinned to the exact blob size and SHA-256 reported by the
     * host so the installer rejects a truncated or altered download.
     */
    val KRONOS = ModelArtifactSource(
        modelId = "kronos",
        displayName = "Kronos-small",
        microcopy = "Candlestick K-line forecaster",
        repoId = "NeoQuasar/Kronos-small",
        filePath = "model.safetensors",
        sizeBytes = 98_980_656L,
        sha256 = "b082dfcbd8e8c142a725c8bbb99781802f38fec81210e13479effb32b3c3e020",
        upstreamUrl = "https://huggingface.co/NeoQuasar/Kronos-small"
    )

    val ALL: List<ModelArtifactSource> = listOf(CHRONOS, TIMESFM, KRONOS, NEEDLE3, NEWS_CATALYST)

    fun byId(modelId: String): ModelArtifactSource? =
        ALL.firstOrNull { it.modelId.equals(modelId, ignoreCase = true) }
}
