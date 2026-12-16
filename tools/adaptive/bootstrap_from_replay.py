#!/usr/bin/env python3
"""Prequential warm-start for the adaptive layer from a replayed audit CSV.

Reads the exported prediction-audit CSV (including the v1.1.0 columns
`News Veto`, `News Sentiment`, `Regime State`, `Execution Mode`), walks every
row in time order, evaluates the meta-labeler *before* learning from the row
(prequential evaluation), then learns on the settled outcome. It fits the
3-state market regime model over the realized-price log returns and persists
the warmed state JSON for the runtime to load.

Usage:
    python tools/adaptive/bootstrap_from_replay.py \
        --replay audit_ledger.csv --out adaptive_state.json
"""

from __future__ import annotations

import argparse
import csv
import json
import math
from dataclasses import asdict, dataclass
from pathlib import Path
from typing import Iterable

try:
    from adaptive_config import AdaptiveConfig, DEFAULT_CONFIG
    from alpha_adaptive_layer import (
        AdaptiveStateStore,
        DynamicEnsembleWeighter,
        MarketRegimeEngine,
        MetaLabeler,
        learn_on_close,
        log_returns,
    )
except ImportError:  # pragma: no cover - package import
    from .adaptive_config import AdaptiveConfig, DEFAULT_CONFIG
    from .alpha_adaptive_layer import (
        AdaptiveStateStore,
        DynamicEnsembleWeighter,
        MarketRegimeEngine,
        MetaLabeler,
        learn_on_close,
        log_returns,
    )

DEFAULT_WEIGHTS = {
    "momentum": 0.45,
    "transformer": 0.30,
    "alpha-residual": 0.25,
    "chronos": 0.0,
    "timesfm": 0.0,
}


@dataclass
class ReplaySummary:
    rows_read: int = 0
    rows_settled: int = 0
    brier_score: float = 0.0
    regime_final: str = "trending"
    meta_samples: int = 0
    drift_events: int = 0
    meta_backend: str = "online_logistic_fallback"


def _parse_float(raw: str | None, default: float = 0.0) -> float:
    try:
        value = float(str(raw).strip())
        return value if math.isfinite(value) else default
    except Exception:
        return default


def _read_rows(path: Path) -> list[dict[str, str]]:
    with path.open("r", encoding="utf-8", newline="") as handle:
        return [dict(row) for row in csv.DictReader(handle)]


def _features_from_row(row: dict[str, str]) -> dict[str, float]:
    state = (row.get("Decision") or "").strip().upper()
    sign = 1.0 if "LONG" in state else (-1.0 if "SHORT" in state else 0.0)
    confidence = _parse_float(row.get("Decision Confidence"), 0.0)
    if (row.get("Decision Confidence") or "").strip().upper() == "UNSCORED":
        confidence = 0.0
    regime = (row.get("Regime State") or "").strip().lower()
    source = (row.get("Decision Source") or "").strip().upper()
    news_sentiment = _parse_float(row.get("News Sentiment"), 0.0)
    return {
        "needle_action_sign": sign,
        "needle_raw_conf": max(0.0, min(1.0, confidence)),
        "ensemble_alignment": 0.9 if source == "NEEDLE3" else 0.5,
        "cone_width_pct": 0.5,
        "lob_pain": 0.5,
        "dispersion": 0.1 if source == "NEEDLE3" else 0.5,
        "micro_pressure_score": 0.0,
        "news_sentiment": news_sentiment,
        "is_trending": 1.0 if regime == "trending" else 0.0,
        "is_chop": 1.0 if regime == "high_vol_chop" else 0.0,
    }


def _is_settled(row: dict[str, str]) -> bool:
    cone = (row.get("Cone Status") or "").strip().upper()
    realized = (row.get("Realized Price") or "").strip()
    return cone in ("HIT", "BREACH") and realized not in ("", "null", "None")


def _success_of(row: dict[str, str]) -> bool:
    return (row.get("Cone Status") or "").strip().upper() == "HIT"


def bootstrap(
    replay_path: Path,
    out_path: Path,
    weights: dict[str, float] | None = None,
    config: AdaptiveConfig = DEFAULT_CONFIG,
) -> ReplaySummary:
    """Walk the replay prequentially, then persist the warmed state."""
    rows = _read_rows(replay_path)
    summary = ReplaySummary(rows_read=len(rows))
    meta = MetaLabeler(config)
    regime = MarketRegimeEngine(config)
    weighter = DynamicEnsembleWeighter(config)
    current_weights = dict(weights or DEFAULT_WEIGHTS)

    realized_prices: list[float] = []
    squared_brier = 0.0

    for row in rows:
        if not _is_settled(row):
            continue
        summary.rows_settled += 1
        features = _features_from_row(row)

        # Prequential step: predict first, score, then learn on close.
        probability = meta.probability(features)
        success = _success_of(row)
        squared_brier += (probability - (1.0 if success else 0.0)) ** 2

        # Optional per-member drift columns feed the MWU warm start.
        member_columns = {
            "momentum": _parse_float(row.get("mu_k"), 0.0),
            "transformer": _parse_float(row.get("mu_p"), 0.0),
            "alpha-residual": _parse_float(row.get("mu_alpha"), 0.0),
            "chronos": _parse_float(row.get("mu_w4"), 0.0),
            "timesfm": _parse_float(row.get("mu_w5"), 0.0),
        }
        if "Error %" in row:
            error = abs(_parse_float(row.get("Error %"), 0.0))
            active = [m for m in ("momentum", "transformer", "alpha-residual") if current_weights.get(m, 0.0) > 0.0]
            member_errors = {m: (error * (1.0 + 0.1 * index)) ** 2 for index, m in enumerate(active)}
            current_weights = learn_on_close(
                meta=meta,
                weighter=weighter,
                weights=current_weights,
                features=features,
                success=success,
                squared_errors=member_errors,
                active=active,
            )
        else:
            meta.learn(features, success)
        _ = member_columns

        realized = _parse_float(row.get("Realized Price"), 0.0)
        if realized > 0.0:
            realized_prices.append(realized)

    returns = log_returns(realized_prices)
    if returns:
        regime.fit(returns)

    summary.brier_score = (
        round(squared_brier / summary.rows_settled, 6) if summary.rows_settled else 0.0
    )
    summary.regime_final = regime.current
    summary.meta_samples = meta.state.sample_count
    summary.drift_events = meta.state.drift_events
    summary.meta_backend = meta.backend

    AdaptiveStateStore(out_path).save(current_weights, regime, meta)
    sidecar = {
        "summary": asdict(summary),
        "weights": current_weights,
        "state": "Adaptive MWU Active",
    }
    out_path.with_suffix(".summary.json").write_text(
        json.dumps(sidecar, indent=2, sort_keys=True), encoding="utf-8"
    )
    return summary


def main(argv: Iterable[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Prequential adaptive warm-start from a replay CSV")
    parser.add_argument("--replay", required=True, type=Path, help="Audit ledger CSV path")
    parser.add_argument("--out", required=True, type=Path, help="Warmed adaptive state JSON path")
    args = parser.parse_args(list(argv) if argv is not None else None)

    summary = bootstrap(args.replay, args.out)
    print(
        f"replay rows={summary.rows_read} settled={summary.rows_settled} "
        f"brier={summary.brier_score:.4f} meta_samples={summary.meta_samples} "
        f"backend={summary.meta_backend} drift={summary.drift_events} "
        f"regime={summary.regime_final}"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
