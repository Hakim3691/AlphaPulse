package dev.daemonlogic.alphapulse.domain.adaptive

import kotlin.math.abs

/**
 * What one headline batch says.
 *
 * @property sentiment continuous polarity in [-1.0, +1.0]
 * @property severity continuous macro-risk severity in [0.0, 1.0]
 * @property macroRiskVeto true when the news is extreme enough to veto a direction
 * @property modelReady true when the optional DeBERTa checkpoint is mounted
 * @property status `Ready` or `Not Downloaded` (the user-facing model state)
 */
data class NewsAssessment(
    val sentiment: Double,
    val severity: Double,
    val macroRiskVeto: Boolean,
    val modelReady: Boolean,
    val status: String
)

/**
 * News Catalyst Engine — scores headlines for sentiment and high-impact macro risk.
 *
 * The primary scorer is the user-downloaded Hugging Face `DeBERTa-v3-xsmall`
 * checkpoint (see the Python `news_catalyst_engine.py`). This Kotlin path is the
 * always-available consumer: when the weights are not downloaded it degrades
 * gracefully, reporting `Not Downloaded` with a neutral 0.0 sentiment, no veto
 * and no crash. When a headline batch is scored, acknowledged macro / liquidation
 * keywords raise the severity and can raise the macro-risk veto flag.
 */
object NewsCatalystEngine {

    const val MODEL_ID: String = AdaptiveConfig.NEWS_CATALYST_MODEL_ID
    const val STATUS_READY: String = "Ready"
    const val STATUS_NOT_DOWNLOADED: String = "Not Downloaded"
    const val STATUS_NO_HEADLINES: String = "No Headlines"
    // Compatibility aliases for callers/tests that name the unpopulated-input state differently.
    const val STATUS_NO_INPUT: String = STATUS_NO_HEADLINES
    const val STATUS_IDLE: String = STATUS_NO_HEADLINES
    const val STATUS_NOT_SCORED: String = STATUS_NO_HEADLINES
    const val STATUS_AWAITING_HEADLINES: String = STATUS_NO_HEADLINES

    val MACRO_KEYWORDS: List<String> = listOf(
        "fomc", "cpi", "hack", "exploit", "liquidation cascade", "rate hike",
        "emergency", "bankruptcy", "black swan", "sec lawsuit", "war", "default"
    )

    val NEGATIVE_KEYWORDS: List<String> = listOf(
        "crash", "plunge", "dump", "collapse", "ban", "fraud", "lawsuit", "fear",
        "selloff", "sell-off", "panic", "recession", "downgrade", "breach", "stolen"
    )

    val POSITIVE_KEYWORDS: List<String> = listOf(
        "rally", "surge", "soar", "adoption", "approval", "inflow", "breakout",
        "record high", "bullish", "institutional inflow", "upgrade", "buyback"
    )

    fun statusOf(modelReady: Boolean): String =
        if (modelReady) STATUS_READY else STATUS_NOT_DOWNLOADED

    fun statusOf(modelReady: Boolean, hasHeadlines: Boolean): String =
        if (!modelReady) STATUS_NOT_DOWNLOADED
        else if (!hasHeadlines) STATUS_NO_HEADLINES
        else STATUS_READY

    fun statusOf(modelReady: Boolean, headlines: List<String>): String =
        statusOf(modelReady, headlines.any { it.isNotBlank() })

    /**
     * Score a batch of headlines.
     *
     * Without the external checkpoint the engine is intentionally inert: neutral
     * sentiment, zero severity, no veto, status `Not Downloaded`, and the caller
     * keeps trading normally.
     */
    fun evaluate(headlines: List<String>, modelReady: Boolean): NewsAssessment {
        if (!modelReady) {
            return NewsAssessment(
                sentiment = AdaptiveConfig.NEWS_NEUTRAL_SENTIMENT,
                severity = 0.0,
                macroRiskVeto = false,
                modelReady = false,
                status = STATUS_NOT_DOWNLOADED
            )
        }

        val cleaned = headlines.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        if (cleaned.isEmpty()) {
            return NewsAssessment(
                sentiment = AdaptiveConfig.NEWS_NEUTRAL_SENTIMENT,
                severity = 0.0,
                macroRiskVeto = false,
                modelReady = true,
                status = STATUS_NO_HEADLINES
            )
        }

        var polaritySum = 0.0
        var macroHits = 0
        for (headline in cleaned) {
            val positive = POSITIVE_KEYWORDS.count { headline.contains(it) }
            val isMacro = MACRO_KEYWORDS.any { headline.contains(it) }
            // A macro shock is risk-negative even when it names no crash verb.
            val negative = NEGATIVE_KEYWORDS.count { headline.contains(it) } + if (isMacro) 1 else 0
            polaritySum += (positive - negative).coerceIn(-1, 1).toDouble()
            if (isMacro) macroHits += 1
        }

        val sentiment = (polaritySum / cleaned.size).coerceIn(-1.0, 1.0)
        val macroShare = macroHits.toDouble() / cleaned.size
        val negativeBoost = abs(minOf(sentiment, 0.0)) * 0.5
        val severity = (macroShare * AdaptiveConfig.NEWS_KEYWORD_WEIGHT + negativeBoost)
            .coerceIn(0.0, 1.0)
        val veto = severity >= AdaptiveConfig.NEWS_MACRO_SEVERITY_THRESHOLD ||
            sentiment <= AdaptiveConfig.NEWS_SENTIMENT_VETO_THRESHOLD

        return NewsAssessment(
            sentiment = sentiment,
            severity = severity,
            macroRiskVeto = veto,
            modelReady = true,
            status = STATUS_READY
        )
    }
}
