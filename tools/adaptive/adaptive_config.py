"""Single typed configuration for the v1.1.0 adaptive layer.

Every threshold, learning rate, lookback and RAM cap used by the Python
counterparts of the on-device adaptive engines lives here, so no script keeps
a live hardcoded copy. The Kotlin twin is
`app/src/main/java/dev/daemonlogic/alphapulse/domain/adaptive/AdaptiveConfig.kt`.
"""

from __future__ import annotations

from dataclasses import dataclass, field


@dataclass(frozen=True)
class AdaptiveConfig:
    """Typed configuration shared by the adaptive tools."""

    # AI Decision Engine / two-stage meta-labeling
    act_threshold: float = 0.70
    high_vol_chop_penalty: float = 0.05
    meta_learning_rate: float = 0.30
    meta_weight_decay: float = 0.0005
    meta_memory_cap: int = 512
    meta_drift_tolerance: float = 0.20
    meta_drift_min_samples: int = 32
    meta_cold_start_samples: int = 16
    meta_feature_count: int = 10

    # Dynamic ensemble weighter (Multiplicative Weights Update)
    ensemble_min_weight: float = 0.05
    ensemble_learning_rate: float = 0.25

    # Market Regime Engine (hmmlearn GaussianHMM)
    regime_lookback_bars: int = 60
    regime_states: int = 3
    regime_refit_every_bars: int = 15

    # News Catalyst Engine (DeBERTa-v3-xsmall)
    news_model_id: str = "news_catalyst"
    news_model_repo: str = "agentlans/deberta-v3-xsmall-tweet-sentiment"
    news_neutral_sentiment: float = 0.0
    news_macro_severity_threshold: float = 0.70
    news_sentiment_veto_threshold: float = -0.60

    # Liquidity Execution Engine (DeepLOB)
    liquidity_model_id: str = "liquidity_execution"
    l2_imbalance_threshold: float = 0.20
    l2_sweep_risk_threshold: float = 0.65
    l2_min_book_levels: int = 10

    # RAM ceilings (MiB) within the ~4 GB device budget
    ram_caps_mb: dict[str, int] = field(
        default_factory=lambda: {
            "market_regime": 2,
            "liquidity_execution": 2,
            "meta_labeler": 3,
            "news_catalyst": 90,
        }
    )

    def threshold_for(self, regime_state: str) -> float:
        """Effective act threshold for a regime."""
        penalty = self.high_vol_chop_penalty if regime_state == "high_vol_chop" else 0.0
        return self.act_threshold + penalty


DEFAULT_CONFIG = AdaptiveConfig()
