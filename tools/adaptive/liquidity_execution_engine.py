"""Liquidity Execution Engine — DeepLOB L2 pressure and execution mode.

The deterministic reader (order-book imbalance + sweep risk -> micro-pressure
and `PASSIVE_MAKER` / `CROSS_SPREAD` / `DELAY_ENTRY`) is always available. A
compact DeepLOB CNN-LSTM graph is defined for the optional PyTorch runtime; the
Kotlin twin is
`app/src/main/java/dev/daemonlogic/alphapulse/domain/adaptive/LiquidityExecutionEngine.kt`.
"""

from __future__ import annotations

from dataclasses import dataclass
from typing import Sequence

from adaptive_config import AdaptiveConfig, DEFAULT_CONFIG

try:  # optional
    import torch  # type: ignore
    import torch.nn as nn  # type: ignore
except Exception:  # pragma: no cover - optional dependency
    torch = None  # type: ignore
    nn = None  # type: ignore


@dataclass(frozen=True)
class LiquidityAssessment:
    pressure: str
    pressure_score: float
    sweep_risk: float
    execution_mode: str


if nn is not None:  # pragma: no cover - optional dependency

    class DeepLOB(nn.Module):
        """Compact DeepLOB-style CNN-LSTM over one L2 price/volume window."""

        def __init__(self, levels: int = 10) -> None:
            super().__init__()
            self.conv = nn.Sequential(
                nn.Conv2d(2, 16, kernel_size=(1, 3), padding=(0, 1)),
                nn.LeakyReLU(),
                nn.Conv2d(16, 32, kernel_size=(levels, 1)),
                nn.LeakyReLU(),
            )
            self.lstm = nn.LSTM(input_size=32, hidden_size=32, batch_first=True)
            self.head = nn.Linear(32, 3)

        def forward(self, window):  # window: [batch, time, 2, levels]
            features = self.conv(window.transpose(1, 2).reshape(-1, 2, window.shape[2], window.shape[3]))
            features = features.reshape(window.shape[0], window.shape[1], -1)
            output, _ = self.lstm(features)
            return self.head(output[:, -1, :])

else:

    class DeepLOB:  # type: ignore[no-redef]
        """Placeholder when PyTorch is absent; use `assess_liquidity` instead."""

        def __init__(self, levels: int = 10) -> None:
            self.levels = levels

        def __call__(self, *args, **kwargs):
            raise RuntimeError("PyTorch is not installed; use assess_liquidity().")


def assess_liquidity(
    bids: Sequence[tuple[float, float]],
    asks: Sequence[tuple[float, float]],
    config: AdaptiveConfig = DEFAULT_CONFIG,
) -> LiquidityAssessment:
    """Evaluate L2 micro-pressure and pick an execution mode.

    `bids` and `asks` are `(price, quantity)` pairs, best level first.
    """
    usable_bids = [(p, q) for p, q in bids if p > 0.0 and q > 0.0]
    usable_asks = [(p, q) for p, q in asks if p > 0.0 and q > 0.0]
    bid_notional = sum(p * q for p, q in usable_bids)
    ask_notional = sum(p * q for p, q in usable_asks)
    total = bid_notional + ask_notional

    if (
        total <= 0.0
        or len(usable_bids) < config.l2_min_book_levels
        or len(usable_asks) < config.l2_min_book_levels
    ):
        return LiquidityAssessment("neutral", 0.0, 1.0, "DELAY_ENTRY")

    imbalance = max(-1.0, min(1.0, (bid_notional - ask_notional) / total))
    if imbalance >= config.l2_imbalance_threshold:
        pressure = "bid_absorption"
    elif imbalance <= -config.l2_imbalance_threshold:
        pressure = "ask_pressure"
    else:
        pressure = "neutral"

    depth_score = min(1.0, (len(usable_bids) + len(usable_asks)) / (2.0 * config.l2_min_book_levels))
    thinness = max(0.0, min(1.0, 1.0 - depth_score))
    sweep_risk = max(0.0, min(1.0, abs(imbalance) * 0.70 + thinness * 0.30))

    if sweep_risk >= config.l2_sweep_risk_threshold:
        mode = "DELAY_ENTRY"
    elif pressure in ("bid_absorption", "ask_pressure"):
        mode = "PASSIVE_MAKER"
    else:
        mode = "CROSS_SPREAD"

    return LiquidityAssessment(pressure, imbalance, sweep_risk, mode)
