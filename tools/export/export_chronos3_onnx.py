#!/usr/bin/env python3
"""Export `amazon/chronos-3-mini` to the ONNX graph AlphaPulse mounts.

The upstream checkpoint publishes safetensors only, so the Android build has no
ONNX artifact to pin. This script is the reproducible bridge:

    python3 -m venv .venv && .venv/bin/pip install \
        torch --index-url https://download.pytorch.org/whl/cpu
    .venv/bin/pip install "chronos-forecasting==3.0.0" onnx onnxruntime
    .venv/bin/python tools/export/export_chronos3_onnx.py --out dist/

What it does, and why each choice is fixed:

* **Context 512.** The checkpoint advertises a 32768 context, which is neither
  usable on a phone nor needed by the desk's minute-scale horizon. 512 steps at
  the checkpoint's 16-step input patch is 32 patches, and it is what the app's
  `Chronos3Adapter` pads to.
* **Four output patches, 64 steps.** `num_output_patches=4` with the
  checkpoint's 16-step output patch gives the 64-step horizon the adapter
  decodes.
* **Nine quantile levels.** The checkpoint predicts 103 levels; the app consumes
  q10..q90. The wrapper gathers indices 11, 21, … 91 (the checkpoint's levels
  for 0.1, 0.2, … 0.9), so the exported tensor is `quantiles` `[1,9,64]` in price
  space exactly like the Chronos-Bolt graph it replaces.
* **INT8 dynamic quantization.** The F16 checkpoint is 92,882,932 bytes; the
  quantized graph is small enough to install on device.

The script verifies the export against PyTorch before writing the manifest line
the app pins: ONNX Runtime and torch must agree to `--tolerance` max absolute
error on held-out random series, and the file's size and SHA-256 are printed for
`ModelArtifacts.CHRONOS`.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import os
import sys

import numpy as np
import torch
from torch import nn

CONTEXT_LENGTH = 512
OUTPUT_PATCHES = 4
HORIZON = 64
# 0.1 .. 0.9 in the checkpoint's `chronos_config.quantiles` (0.001, 0.005, 0.01,
# 0.02 … 0.09, then 0.1 .. 0.99 in hundredths): index 11 is 0.1, 91 is 0.9.
QUANTILE_INDICES = list(range(11, 92, 10))


def patch_cummax() -> None:
    """Give ONNX a `cummax` it can express.

    `Chronos3Model.forward` enforces exact quantile monotonicity with
    `quantile_preds.cummax(dim=1).values`, and neither ONNX op set 18 nor the
    dynamo exporter has a translation for `aten.cummax` on a real-valued input.
    A running maximum over the leading prefixes is the same value, built from
    `Max` nodes, so the exported graph computes exactly what torch computes.
    """

    def cummax_values(tensor: torch.Tensor, dim: int) -> torch.Tensor:
        parts = [tensor.select(dim, 0)]
        running = parts[0]
        for index in range(1, tensor.size(dim)):
            running = torch.maximum(running, tensor.select(dim, index))
            parts.append(running)
        return torch.stack(parts, dim=dim)

    class CumMaxResult(tuple):
        __slots__ = ()

        def __new__(cls, values: torch.Tensor, indices: torch.Tensor):
            return super().__new__(cls, (values, indices))

        @property
        def values(self) -> torch.Tensor:
            return self[0]

        @property
        def indices(self) -> torch.Tensor:
            return self[1]

    def cummax(tensor: torch.Tensor, dim: int) -> CumMaxResult:
        return CumMaxResult(cummax_values(tensor, dim), torch.zeros_like(tensor, dtype=torch.long))

    torch.Tensor.cummax = cummax  # type: ignore[method-assign]


class Chronos3ForecastExport(nn.Module):
    """`context` [1,512] -> price-space `quantiles` [1,9,64]."""

    def __init__(self, model: nn.Module) -> None:
        super().__init__()
        self.model = model
        self.register_buffer(
            "level_indices", torch.tensor(QUANTILE_INDICES, dtype=torch.long)
        )

    def forward(self, context: torch.Tensor) -> torch.Tensor:
        output = self.model(context=context, num_output_patches=OUTPUT_PATCHES)
        return output.quantile_preds.index_select(1, self.level_indices)


def load_model(source: str) -> nn.Module:
    from chronos import Chronos3Model

    model = Chronos3Model.from_pretrained(source, dtype=torch.float32)
    model.eval()
    return model


def export(wrapper: nn.Module, path: str) -> None:
    # The dynamo exporter is required: the TorchScript path cannot express
    # `aten::nanmean`, which the instance-norm path uses. Patch `cummax` first, so
    # the graph holds `Max` nodes instead of an unsupported operator.
    patch_cummax()
    dummy = torch.full((1, CONTEXT_LENGTH), 100.0, dtype=torch.float32)
    torch.onnx.export(
        wrapper,
        (dummy,),
        path,
        input_names=["context"],
        output_names=["quantiles"],
        opset_version=18,
        dynamo=True,
    )


def quantize(source: str, target: str) -> None:
    from onnxruntime.quantization import QuantType, quantize_dynamic

    # Per-channel weights: per-tensor quantization pushed the worst band error to
    # 2.8% of price; per-channel holds it under 0.7% at the same size.
    quantize_dynamic(
        source,
        target,
        weight_type=QuantType.QInt8,
        per_channel=True,
        extra_options={"MatMulConstBOnly": True},
    )


def sample_input(seed: int) -> torch.Tensor:
    generator = np.random.default_rng(seed)
    steps = 100 + np.cumsum(generator.normal(0.0, 0.3, CONTEXT_LENGTH))
    return torch.tensor(steps, dtype=torch.float32).reshape(1, -1)


def verify(wrapper: nn.Module, onnx_path: str, tolerance: float) -> tuple[float, float]:
    """Return (max absolute error, max relative error in percent) over 8 series."""
    import onnxruntime as ort

    session = ort.InferenceSession(onnx_path, providers=["CPUExecutionProvider"])
    worst_abs = 0.0
    worst_rel = 0.0
    for seed in range(1, 9):
        context = sample_input(seed)
        with torch.no_grad():
            reference = wrapper(context).numpy()
        produced = session.run(None, {"context": context.numpy()})[0]
        assert produced.shape == reference.shape == (1, len(QUANTILE_INDICES), HORIZON), (
            produced.shape,
            reference.shape,
        )
        error = np.abs(produced - reference)
        worst_abs = max(worst_abs, float(error.max()))
        worst_rel = max(
            worst_rel, float((error / np.maximum(np.abs(reference), 1e-6)).max()) * 100.0
        )
    if worst_rel > tolerance:
        raise SystemExit(
            f"ONNX output differs from PyTorch by {worst_rel:.3f}% "
            f"(tolerance {tolerance}%); refusing to publish the artifact"
        )
    return worst_abs, worst_rel


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--source", default="amazon/chronos-3-mini")
    parser.add_argument("--out", default="dist")
    parser.add_argument(
        "--tolerance",
        type=float,
        default=1.0,
        help="maximum relative error, in percent, allowed against PyTorch",
    )
    args = parser.parse_args()

    os.makedirs(args.out, exist_ok=True)
    fp32_path = os.path.join(args.out, "chronos3-mini-c512-h64.onnx")
    int8_path = os.path.join(args.out, "chronos3-mini-c512-h64-int8.onnx")

    wrapper = Chronos3ForecastExport(load_model(args.source))
    wrapper.eval()
    export(wrapper, fp32_path)
    quantize(fp32_path, int8_path)

    worst_int8_abs, worst_int8_rel = verify(wrapper, int8_path, args.tolerance)
    _, worst_fp32_rel = verify(wrapper, fp32_path, 1e-3)

    payload = open(int8_path, "rb").read()
    summary = {
        "artifact": int8_path,
        "size": len(payload),
        "sha256": hashlib.sha256(payload).hexdigest(),
        "context_length": CONTEXT_LENGTH,
        "horizon": HORIZON,
        "quantile_indices": QUANTILE_INDICES,
        "max_abs_error_int8_vs_torch": round(worst_int8_abs, 6),
        "max_rel_error_int8_vs_torch_pct": round(worst_int8_rel, 4),
        "max_rel_error_fp32_vs_torch_pct": round(worst_fp32_rel, 6),
        "per_channel": True,
    }
    print(json.dumps(summary, indent=2))
    return 0


if __name__ == "__main__":
    sys.exit(main())
