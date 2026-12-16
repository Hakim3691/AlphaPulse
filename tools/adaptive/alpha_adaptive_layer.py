"""Adaptive layer — Market Regime Engine, MWU ensemble weighter, meta-labeler.

Optional-dependency design: the module imports `hmmlearn` (3-state GaussianHMM)
and `river` (online HA-T classifier + ADWIN drift detector) when they are
installed. Without them, deterministic fallbacks with the same public
interface keep the replay and bootstrap scripts runnable on a plain Python
environment. The mobile runtime implements the same behaviour in Kotlin.
"""

from __future__ import annotations

import base64
import json
import math
import pickle
from dataclasses import asdict, dataclass, field
from pathlib import Path
from typing import Iterable, Sequence

try:  # optional
    import numpy as np
    from hmmlearn.hmm import GaussianHMM  # type: ignore
except Exception:  # pragma: no cover - optional dependency
    np = None  # type: ignore
    GaussianHMM = None  # type: ignore

try:  # optional
    from river import drift as river_drift  # type: ignore
    from river import preprocessing as river_preprocessing  # type: ignore
    from river import tree as river_tree  # type: ignore
except Exception:  # pragma: no cover - optional dependency
    river_drift = None  # type: ignore
    river_preprocessing = None  # type: ignore
    river_tree = None  # type: ignore

try:
    from adaptive_config import AdaptiveConfig, DEFAULT_CONFIG
except ImportError:  # pragma: no cover - package import
    from .adaptive_config import AdaptiveConfig, DEFAULT_CONFIG

REGIME_LABELS = ("mean_reverting", "trending", "high_vol_chop")
MEMBER_IDS = ("momentum", "transformer", "alpha-residual", "chronos", "timesfm")


def log_returns(closes: Sequence[float]) -> list[float]:
    """Log returns of positive closes; non-positive or NaN values are skipped."""
    returns: list[float] = []
    for previous, current in zip(closes, closes[1:]):
        if previous > 0 and current > 0 and math.isfinite(previous) and math.isfinite(current):
            returns.append(math.log(current / previous))
    return returns


class MarketRegimeEngine:
    """3-state Gaussian HMM over log returns; states ranked by variance.

    Each hidden state has a zero-mean Gaussian emission whose variance is its
    volatility level. Labels map to variance rank (lowest -> mean_reverting,
    middle -> trending, highest -> high_vol_chop) after every refit, so labels
    never swap.
    """

    def __init__(self, config: AdaptiveConfig = DEFAULT_CONFIG) -> None:
        self.config = config
        self._params: list[tuple[float, float]] = [(0.0, 1.0) for _ in range(config.regime_states)]
        self.current = "trending"
        self.refits = 0

    def fit(self, returns: Sequence[float]) -> str:
        values = [float(v) for v in returns if math.isfinite(v)]
        if not values:
            self.current = "trending"
            return self.current
        window = values[-self.config.regime_lookback_bars :]

        if GaussianHMM is not None and np is not None and len(window) >= self.config.regime_states:
            try:
                model = GaussianHMM(
                    n_components=self.config.regime_states,
                    covariance_type="diag",
                    n_iter=20,
                    random_state=42,
                )
                model.fit(np.asarray(window, dtype=float).reshape(-1, 1))
                pairs = list(zip(model.means_.ravel().tolist(), model.covars_.ravel().tolist()))
                self._params = sorted(pairs, key=lambda pair: pair[1])
            except Exception:
                self._params = self._heuristic_fit(window)
        else:
            self._params = self._heuristic_fit(window)

        self.refits += 1
        self.current = self.classify(window[-1])
        return self.current

    def _heuristic_fit(self, window: Sequence[float]) -> list[tuple[float, float]]:
        ordered = sorted(window, key=abs)
        states = self.config.regime_states
        variances: list[float] = []
        for band in range(states):
            start = band * len(ordered) // states
            end = max(start + 1, (band + 1) * len(ordered) // states)
            chunk = ordered[start:end] or ordered[:1]
            variances.append(max(1e-12, sum(v * v for v in chunk) / len(chunk)))
        for _ in range(5):
            sums = [0.0] * states
            counts = [0] * states
            for value in window:
                x2 = value * value
                best_index = min(
                    range(states),
                    key=lambda s: x2 / max(variances[s], 1e-12) + math.log(max(variances[s], 1e-12)),
                )
                sums[best_index] += x2
                counts[best_index] += 1
            for s in range(states):
                if counts[s] > 0:
                    variances[s] = max(1e-12, sums[s] / counts[s])
        return sorted(((0.0, variance) for variance in variances), key=lambda pair: pair[1])

    def classify(self, value: float) -> str:
        if not math.isfinite(value):
            return "trending"
        best_index = 0
        best_score = float("inf")
        for index, (_mean, variance) in enumerate(self._params):
            variance = max(variance, 1e-12)
            score = value * value / variance + math.log(variance)
            if score < best_score:
                best_score, best_index = score, index
        return REGIME_LABELS[min(best_index, len(REGIME_LABELS) - 1)]

    def to_dict(self) -> dict:
        return {"params": self._params, "current": self.current, "refits": self.refits}

    @classmethod
    def from_dict(cls, payload: dict, config: AdaptiveConfig = DEFAULT_CONFIG) -> "MarketRegimeEngine":
        engine = cls(config)
        engine._params = [tuple(p) for p in payload.get("params", engine._params)]
        engine.current = payload.get("current", "trending")
        engine.refits = int(payload.get("refits", 0))
        return engine


class DynamicEnsembleWeighter:
    """Multiplicative Weights Update with a minimum floor and ΣW = 1.000."""

    def __init__(self, config: AdaptiveConfig = DEFAULT_CONFIG) -> None:
        self.config = config

    def update(
        self,
        weights: dict[str, float],
        squared_errors: dict[str, float],
        active: Iterable[str] = MEMBER_IDS[:3],
    ) -> dict[str, float]:
        members = [m for m in active if weights.get(m, 0.0) > 0.0 or m in squared_errors]
        if not members:
            return weights
        floor = self.config.ensemble_min_weight
        effective_floor = min(max(floor, 0.0), 1.0 / len(members))
        scaled: dict[str, float] = {}
        for member in members:
            share = abs(weights.get(member, 0.0))
            base = share if share > 0.0 else floor
            error = squared_errors.get(member, 0.0)
            error = max(0.0, error) if math.isfinite(error) else 0.0
            scaled[member] = base * math.exp(-self.config.ensemble_learning_rate * error)
        total = sum(scaled.values())
        if total <= 0.0:
            total = 1.0
            scaled = {member: 1.0 for member in members}

        normalised = {member: value / total for member, value in scaled.items()}
        for _ in range(32):
            deficit = 0.0
            for member in members:
                if normalised[member] < effective_floor:
                    deficit += effective_floor - normalised[member]
                    normalised[member] = effective_floor
            if deficit <= 1e-12:
                break
            free = sum(normalised[m] for m in members if normalised[m] > effective_floor + 1e-12)
            if free <= 1e-12:
                break
            for member in members:
                if normalised[member] > effective_floor + 1e-12:
                    normalised[member] -= deficit * (normalised[member] / free)

        updated = dict(weights)
        for member, value in normalised.items():
            updated[member] = value
        # Normalise the final tiny floating-point drift back to exactly 1.000.
        total = sum(updated[m] for m in members)
        if total > 0.0:
            for member in members:
                updated[member] /= total
        return updated


FEATURE_NAMES = (
    "needle_action_sign",
    "needle_raw_conf",
    "ensemble_alignment",
    "cone_width_pct",
    "lob_pain",
    "dispersion",
    "micro_pressure_score",
    "news_sentiment",
    "is_trending",
    "is_chop",
)


@dataclass
class MetaLabelerState:
    weights: list[float] = field(default_factory=lambda: [0.0] * len(FEATURE_NAMES))
    bias: float = 0.0
    sample_count: int = 0
    drift_events: int = 0
    outcomes: list[int] = field(default_factory=list)
    river_model: str = ""


class MetaLabeler:
    """Stage 2 online calibrator: River StandardScaler + HoeffdingAdaptiveTreeClassifier.

    When `river` is installed (`pip install river`) this is the real online
    prequential pipeline: one StandardScaler feeding a
    HoeffdingAdaptiveTreeClassifier, with ADWIN on the loss stream. Without
    river, a bounded online logistic head with the same public interface keeps
    scripts runnable. Either way, fewer than `meta_cold_start_samples` outcomes
    means passthrough (`is_cold_start`). The river model is pickled into the
    saved state so a warm start survives a restart.
    """

    def __init__(self, config: AdaptiveConfig = DEFAULT_CONFIG) -> None:
        self.config = config
        self.state = MetaLabelerState()
        self._model = None
        self._scaler = None
        self._drift_detector = None
        if river_tree is not None and river_preprocessing is not None:  # pragma: no cover - optional
            try:
                self._model = river_tree.HoeffdingAdaptiveTreeClassifier(seed=42)
                self._scaler = river_preprocessing.StandardScaler()
                self._drift_detector = (
                    river_drift.ADWIN() if river_drift is not None else None
                )
            except Exception:
                self._model = None
                self._scaler = None

    @property
    def backend(self) -> str:
        """Which backend is actually executing: `river` or the bounded fallback."""
        return "river" if self._model is not None and self._scaler is not None else "online_logistic_fallback"

    @property
    def is_cold_start(self) -> bool:
        return self.state.sample_count < self.config.meta_cold_start_samples

    def _vector(self, features: dict[str, float] | Sequence[float]) -> list[float]:
        if isinstance(features, dict):
            return [float(features.get(name, 0.0)) for name in FEATURE_NAMES]
        return [float(v) for v in features]

    def _sigmoid(self, value: float) -> float:
        if value >= 0:
            return 1.0 / (1.0 + math.exp(-min(value, 60.0)))
        z = math.exp(max(value, -60.0))
        return z / (1.0 + z)

    def probability(self, features: dict[str, float] | Sequence[float]) -> float:
        vector = self._vector(features)
        if self._model is not None and self._scaler is not None:  # pragma: no cover - optional
            try:
                x = dict(zip(FEATURE_NAMES, vector))
                scaled = self._scaler.transform_one(x) or x
                probability = self._model.predict_proba_one(scaled).get(True)
                if probability is not None and math.isfinite(float(probability)):
                    return max(0.0, min(1.0, float(probability)))
            except Exception:
                pass
        z = self.state.bias
        for weight, value in zip(self.state.weights, vector):
            z += weight * value
        return self._sigmoid(z)

    def learn(self, features: dict[str, float] | Sequence[float], success: bool) -> None:
        vector = self._vector(features)
        prediction = self.probability(features)
        target = 1.0 if success else 0.0
        error = target - prediction
        river_learned = False

        if self._model is not None and self._scaler is not None:  # pragma: no cover - optional
            try:
                x = dict(zip(FEATURE_NAMES, vector))
                self._scaler.learn_one(x)
                scaled = self._scaler.transform_one(x) or x
                self._model.learn_one(scaled, success)
                self._verify_drift(success)
                river_learned = True
            except Exception:
                river_learned = False
        if not river_learned:
            for index, value in enumerate(vector[: len(self.state.weights)]):
                self.state.weights[index] = (
                    self.state.weights[index] * (1.0 - self.config.meta_weight_decay)
                    + self.config.meta_learning_rate * error * value
                )
            self.state.bias += self.config.meta_learning_rate * error

        self.state.outcomes.append(1 if success else 0)
        if len(self.state.outcomes) > self.config.meta_memory_cap:
            self.state.outcomes = self.state.outcomes[-self.config.meta_memory_cap :]
        if not river_learned:
            self._detect_drift()
        self.state.sample_count += 1

    def _verify_drift(self, success: bool) -> None:  # pragma: no cover - optional
        if self._drift_detector is not None:
            try:
                self._drift_detector.update(0 if success else 1)
                if self._drift_detector.drift_detected:
                    self.state.drift_events += 1
                    self.state.outcomes.clear()
            except Exception:
                pass

    def _detect_drift(self) -> None:
        outcomes = self.state.outcomes
        if len(outcomes) < self.config.meta_drift_min_samples:
            return
        half = len(outcomes) // 2
        older = sum(outcomes[: len(outcomes) - half]) / (len(outcomes) - half)
        newer = sum(outcomes[len(outcomes) - half :]) / half
        if abs(older - newer) > self.config.meta_drift_tolerance:
            self.state.drift_events += 1
            self.state.weights = [w * 0.5 for w in self.state.weights]
            self.state.bias *= 0.5
            self.state.outcomes.clear()

    def snapshot(self) -> dict:
        payload = asdict(self.state)
        payload["backend"] = self.backend
        if self._model is not None and self._scaler is not None:  # pragma: no cover - optional
            try:
                blob = pickle.dumps(
                    {"model": self._model, "scaler": self._scaler, "drift": self._drift_detector}
                )
                payload["river_model"] = base64.b64encode(blob).decode("ascii")
            except Exception:
                payload["river_model"] = ""
        return payload

    def restore(self, payload: dict) -> None:
        self.state = MetaLabelerState(
            weights=list(payload.get("weights", [0.0] * len(FEATURE_NAMES))),
            bias=float(payload.get("bias", 0.0)),
            sample_count=int(payload.get("sample_count", 0)),
            drift_events=int(payload.get("drift_events", 0)),
            outcomes=list(payload.get("outcomes", []))[-self.config.meta_memory_cap :],
            river_model=str(payload.get("river_model", "")),
        )
        encoded = self.state.river_model
        if (
            encoded
            and river_tree is not None
            and river_preprocessing is not None
        ):  # pragma: no cover - optional
            try:
                restored = pickle.loads(base64.b64decode(encoded.encode("ascii")))
                self._model = restored.get("model")
                self._scaler = restored.get("scaler")
                self._drift_detector = restored.get("drift")
            except Exception:
                self._model = None
                self._scaler = None


class AdaptiveStateStore:
    """JSON state persistence for the adaptive layer (weights + regime + meta)."""

    def __init__(self, path: str | Path) -> None:
        self.path = Path(path)

    def save(self, weights: dict[str, float], regime: MarketRegimeEngine, meta: MetaLabeler) -> None:
        payload = {
            "version": 1,
            "weights": weights,
            "regime": regime.to_dict(),
            "meta": meta.snapshot(),
        }
        self.path.parent.mkdir(parents=True, exist_ok=True)
        staging = self.path.with_suffix(self.path.suffix + ".part")
        staging.write_text(json.dumps(payload, separators=(",", ":")), encoding="utf-8")
        staging.replace(self.path)

    def load(self) -> dict | None:
        if not self.path.is_file():
            return None
        try:
            payload = json.loads(self.path.read_text(encoding="utf-8"))
        except Exception:
            return None
        return payload if payload.get("version") == 1 else None


@dataclass
class AdaptiveVerdict:
    state: str
    confidence: float
    source: str
    reason: str
    news_veto: bool
    regime_state: str
    execution_mode: str
    calibrated_probability: float
    threshold: float


def learn_on_close(
    *,
    meta: MetaLabeler,
    weighter: DynamicEnsembleWeighter,
    weights: dict[str, float],
    features: dict[str, float] | Sequence[float],
    success: bool,
    squared_errors: dict[str, float],
    active: Iterable[str] = MEMBER_IDS[:3],
) -> dict[str, float]:
    """One online update after a closed trade: River meta-labeler + W1-W5 MWU.

    Returns the updated weight dict; the passed dict is updated in place so the
    caller can persist the same object with `AdaptiveStateStore.save`.
    """
    meta.learn(features, success)
    updated = weighter.update(weights, squared_errors, active)
    weights.clear()
    weights.update(updated)
    return weights


def gate_decision(
    *,
    proposed_state: str,
    proposed_confidence: float,
    proposed_source: str,
    proposed_reason: str,
    deterministic_state: str,
    deterministic_reason: str,
    features: dict[str, float],
    meta: MetaLabeler,
    regime_state: str,
    news_veto: bool,
    execution_mode: str,
    config: AdaptiveConfig = DEFAULT_CONFIG,
) -> AdaptiveVerdict:
    """AI Decision Engine gate: threshold + chop penalty + news veto."""
    threshold = config.threshold_for(regime_state)
    calibrated = proposed_confidence if meta.is_cold_start else meta.probability(features)
    directional = proposed_state in ("STRONG_LONG", "LONG", "SHORT", "STRONG_SHORT")

    if not directional:
        return AdaptiveVerdict(proposed_state, proposed_confidence, proposed_source, proposed_reason,
                               news_veto, regime_state, execution_mode, calibrated, threshold)
    if news_veto:
        return AdaptiveVerdict(
            "NEUTRAL", 0.0, "DETERMINISTIC",
            "Deterministic Fallback: trade vetoed by News Catalyst Engine macro risk veto.",
            True, regime_state, execution_mode, calibrated, threshold,
        )
    if proposed_source != "NEEDLE3":
        return AdaptiveVerdict(proposed_state, proposed_confidence, proposed_source, proposed_reason,
                               news_veto, regime_state, execution_mode, calibrated, threshold)
    if calibrated >= threshold:
        return AdaptiveVerdict(
            proposed_state, calibrated, "NEEDLE3",
            f"{proposed_reason} [AI Decision Engine calibrated {calibrated:.2f} >= {threshold:.2f} act threshold, {regime_state}]",
            news_veto, regime_state, execution_mode, calibrated, threshold,
        )
    return AdaptiveVerdict(
        deterministic_state, 0.0, "DETERMINISTIC",
        f"Deterministic Fallback: AI Decision Engine calibrated {calibrated:.2f} < {threshold:.2f} act threshold ({regime_state}).",
        news_veto, regime_state, execution_mode, calibrated, threshold,
    )
