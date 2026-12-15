"""News Catalyst Engine (DeBERTa-v3-xsmall sentiment + macro-risk veto).

The model is an optional user download (`agentlans/deberta-v3-xsmall-tweet-sentiment`,
~283 MB safetensors). When the checkpoint or the ML runtime is absent the engine
reports `Not Downloaded` and returns a neutral 0.0 sentiment, zero severity, no
veto and never raises: the trading path continues untouched.

The on-device Kotlin consumer is
`app/src/main/java/dev/daemonlogic/alphapulse/domain/adaptive/NewsCatalystEngine.kt`.
"""

from __future__ import annotations

import math
from dataclasses import dataclass
from pathlib import Path

from adaptive_config import AdaptiveConfig, DEFAULT_CONFIG

try:  # optional
    import torch  # type: ignore
    from transformers import AutoModelForSequenceClassification, AutoTokenizer  # type: ignore
except Exception:  # pragma: no cover - optional dependency
    torch = None  # type: ignore
    AutoModelForSequenceClassification = None  # type: ignore
    AutoTokenizer = None  # type: ignore

STATUS_READY = "Ready"
STATUS_NOT_DOWNLOADED = "Not Downloaded"

MACRO_KEYWORDS = (
    "fomc", "cpi", "hack", "exploit", "liquidation cascade", "rate hike",
    "emergency", "bankruptcy", "black swan", "sec lawsuit", "war", "default",
)
NEGATIVE_KEYWORDS = (
    "crash", "plunge", "dump", "collapse", "ban", "fraud", "lawsuit", "fear",
    "selloff", "sell-off", "panic", "recession", "downgrade", "breach", "stolen",
)
POSITIVE_KEYWORDS = (
    "rally", "surge", "soar", "adoption", "approval", "inflow", "breakout",
    "record high", "bullish", "institutional inflow", "upgrade", "buyback",
)


@dataclass(frozen=True)
class NewsAssessment:
    sentiment: float
    severity: float
    macro_risk_veto: bool
    model_ready: bool
    status: str


class NewsCatalystEngine:
    """Sentiment + macro-risk veto consumer with a graceful missing-model state."""

    def __init__(
        self,
        model_dir: str | Path | None = None,
        config: AdaptiveConfig = DEFAULT_CONFIG,
    ) -> None:
        self.config = config
        self.model_dir = Path(model_dir) if model_dir is not None else None
        self._tokenizer = None
        self._model = None
        self._ready = False
        if self.model_dir is not None and self.model_dir.is_dir():
            self._load_checkpoint()

    def _load_checkpoint(self) -> None:
        if torch is None or AutoTokenizer is None or AutoModelForSequenceClassification is None:
            return
        if not self.model_dir or not self.model_dir.is_dir():
            return
        weights = self.model_dir / "model.safetensors"
        if not weights.is_file():
            return
        try:
            self._tokenizer = AutoTokenizer.from_pretrained(str(self.model_dir), local_files_only=True)
            self._model = AutoModelForSequenceClassification.from_pretrained(
                str(self.model_dir), local_files_only=True
            )
            self._model.eval()
            self._ready = True
        except Exception:
            self._tokenizer = None
            self._model = None
            self._ready = False

    @property
    def status(self) -> str:
        return STATUS_READY if self._ready else STATUS_NOT_DOWNLOADED

    @property
    def model_ready(self) -> bool:
        return self._ready

    def _model_sentiment(self, headline: str) -> float:
        if not self._ready or self._tokenizer is None or self._model is None or torch is None:
            return 0.0
        try:
            encoded = self._tokenizer(
                headline,
                return_tensors="pt",
                truncation=True,
                max_length=128,
            )
            with torch.no_grad():
                logits = self._model(**encoded).logits[0]
            # The tweet-sentiment checkpoint exposes negative / neutral / positive
            # (or two-way negative / positive) logits; fold to polarity [-1, 1].
            probabilities = torch.softmax(logits, dim=-1).tolist()
            if len(probabilities) >= 3:
                return float(probabilities[2] - probabilities[0])
            return float(probabilities[-1] - probabilities[0])
        except Exception:
            return 0.0

    def evaluate(self, headlines: list[str]) -> NewsAssessment:
        """Score a batch of headlines; never raises and never vetoes when not ready."""
        if not self._ready:
            return NewsAssessment(
                sentiment=self.config.news_neutral_sentiment,
                severity=0.0,
                macro_risk_veto=False,
                model_ready=False,
                status=STATUS_NOT_DOWNLOADED,
            )

        cleaned = [h.strip().lower() for h in headlines if h and h.strip()]
        if not cleaned:
            return NewsAssessment(
                sentiment=self.config.news_neutral_sentiment,
                severity=0.0,
                macro_risk_veto=False,
                model_ready=True,
                status=STATUS_READY,
            )

        polarity: list[float] = []
        macro_hits = 0
        for headline in cleaned:
            model_score = self._model_sentiment(headline)
            positive = sum(1 for word in POSITIVE_KEYWORDS if word in headline)
            is_macro = any(word in headline for word in MACRO_KEYWORDS)
            negative = sum(1 for word in NEGATIVE_KEYWORDS if word in headline) + (1 if is_macro else 0)
            keyword_score = max(-1.0, min(1.0, float(positive - negative)))
            polarity.append(max(-1.0, min(1.0, 0.6 * model_score + 0.4 * keyword_score)))
            if is_macro:
                macro_hits += 1

        sentiment = max(-1.0, min(1.0, sum(polarity) / len(polarity)))
        macro_share = macro_hits / len(cleaned)
        severity = max(0.0, min(1.0, macro_share * 0.85 + abs(min(sentiment, 0.0)) * 0.5))
        veto = (
            severity >= self.config.news_macro_severity_threshold
            or sentiment <= self.config.news_sentiment_veto_threshold
        )
        return NewsAssessment(
            sentiment=sentiment if math.isfinite(sentiment) else 0.0,
            severity=severity,
            macro_risk_veto=veto,
            model_ready=True,
            status=STATUS_READY,
        )
