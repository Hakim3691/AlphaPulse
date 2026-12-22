package dev.daemonlogic.alphapulse.domain.adaptive

/**
 * v1.1.0 adaptive layer configuration.
 *
 * One typed object owns every threshold, learning rate, lookback window, model id
 * and RAM cap used by the adaptive engines, so no consumer keeps a live hardcoded
 * copy. Values are chosen for the ~4 GB Android budget: the in-app engines
 * (regime, liquidity, meta-labeler) stay in a few MB; only the optional external
 * DeBERTa checkpoint is user-downloaded and has its own ~90 MB ceiling.
 *
 * Spec Ref: v1.1.0 adaptive architecture
 */
object AdaptiveConfig {

    // ---- AI Decision Engine / two-stage meta-labeling -----------------------
    /** Base probability that a proposed direction must clear to act. */
    const val ACT_THRESHOLD: Double = 0.70

    /** Added to [ACT_THRESHOLD] while the Market Regime Engine reads high_vol_chop. */
    const val HIGH_VOL_CHOP_PENALTY: Double = 0.05

    /** Online logistic step for the meta-labeler. */
    const val META_LABELER_LEARNING_RATE: Double = 0.30

    /** L2 decay applied to the meta-labeler weights on every update. */
    const val META_LABELER_WEIGHT_DECAY: Double = 0.0005

    /** Strict cap on the meta-labeler outcome window (ADWIN drift detector). */
    const val META_LABELER_MEMORY_CAP: Int = 512

    /** Error-rate shift across the window halves that declares drift. */
    const val META_LABELER_DRIFT_TOLERANCE: Double = 0.20

    /** Minimum outcomes before a drift check is trusted. */
    const val META_LABELER_DRIFT_MIN_SAMPLES: Int = 32

    /** Outcomes needed before the calibrator leaves its cold-start passthrough. */
    const val META_LABELER_COLD_START_SAMPLES: Int = 16

    /** Feature width of the meta-labeler: sign, raw confidence and eight context terms. */
    const val META_LABELER_FEATURE_COUNT: Int = 10

    /** Numerical guards for the online meta-labeler standardiser and weights. */
    const val META_MIN_VARIANCE: Double = 1e-6
    const val META_WEIGHT_CLAMP: Double = 4.0
    const val META_STANDARDIZED_CLAMP: Double = 6.0
    const val META_DRIFT_DECAY: Double = 0.5

    // ---- Dynamic ensemble weighter (Multiplicative Weights Update) ----------
    /** Floor every active ensemble member keeps after an MWU step. */
    const val ENSEMBLE_MIN_WEIGHT: Double = 0.05

    /** Learning rate of the multiplicative weights update. */
    const val ENSEMBLE_LEARNING_RATE: Double = 0.25

    // ---- Market Regime Engine (hmmlearn GaussianHMM equivalent) -------------
    const val REGIME_LOOKBACK_BARS: Int = 60
    const val REGIME_STATES: Int = 3
    const val REGIME_REFIT_EVERY_BARS: Int = 15
    const val REGIME_REFINEMENT_PASSES: Int = 5

    // ---- News Catalyst Engine (optional DeBERTa-v3-xsmall checkpoint) -------
    const val NEWS_CATALYST_MODEL_ID: String = "news_catalyst"
    const val NEWS_NEUTRAL_SENTIMENT: Double = 0.0
    const val NEWS_MACRO_SEVERITY_THRESHOLD: Double = 0.70
    const val NEWS_SENTIMENT_VETO_THRESHOLD: Double = -0.60
    const val NEWS_KEYWORD_WEIGHT: Double = 0.85

    // ---- Active-coin news ticker (v1.1.3) -----------------------------------
    /** Notional in USD above which one aggTrade prints as a whale. */
    const val WHALE_TRADE_USD_THRESHOLD: Double = 250_000.0
    /** Number of headlines shown on the header ticker. */
    const val NEWS_TICKER_MAX_ITEMS: Int = 5
    /** How often the ticker refreshes while the screen is visible. */
    const val NEWS_TICKER_REFRESH_MS: Long = 60_000L

    // ---- Liquidity Execution Engine (DeepLOB packaged module) ---------------
    const val LIQUIDITY_MODEL_ID: String = "liquidity_execution"
    const val REGIME_MODEL_ID: String = "market_regime"
    const val L2_IMBALANCE_THRESHOLD: Double = 0.20
    const val L2_SWEEP_RISK_THRESHOLD: Double = 0.65
    const val L2_MIN_BOOK_LEVELS: Int = 10
    const val L2_SWEEP_IMBALANCE_WEIGHT: Double = 0.70
    const val L2_SWEEP_THINNESS_WEIGHT: Double = 0.30

    /** A book snapshot older than this cannot choose an execution mode. */
    const val LIQUIDITY_SNAPSHOT_MAX_AGE_MS: Long = 5_000L

    /** How long a DELAY_ENTRY decision holds before it is re-validated. */
    const val DELAY_ENTRY_WAIT_MS: Long = 15_000L

    /** A deferred entry older than this is dropped even if the coroutine wakes late. */
    const val DELAY_ENTRY_TTL_MS: Long = 45_000L

    /** Maximum reference-price move tolerated during a DELAY_ENTRY hold. */
    const val DELAY_ENTRY_MAX_PRICE_DRIFT_PCT: Double = 0.50

    /** Maximum spread tolerated when a deferred entry is released. */
    const val DELAY_ENTRY_MAX_SPREAD_PCT: Double = 0.25

    /** Minimum quoted depth per side required to release a deferred entry. */
    const val DELAY_ENTRY_MIN_DEPTH_USD: Double = 5_000.0

    /** Extreme funding magnitude that aborts a deferred entry. */
    const val DELAY_ENTRY_MAX_ABS_FUNDING_PCT: Double = 0.02

    // ---- RAM ceilings (MiB) within the ~4 GB device budget ------------------
    const val REGIME_RAM_CAP_MB: Int = 2
    const val LIQUIDITY_RAM_CAP_MB: Int = 2
    const val META_LABELER_RAM_CAP_MB: Int = 3
    const val NEWS_RAM_CAP_MB: Int = 90
}
