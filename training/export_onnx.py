"""Exports a fine-tuned mood checkpoint to ONNX with softmax and checks it against torch."""
import argparse
import json
from pathlib import Path

import numpy as np
import onnxruntime as ort
import torch

from common import IMG_SIZE, MEAN, MOODS, STD, mood_model


class WithSoftmax(torch.nn.Module):
    def __init__(self, model):
        super().__init__()
        self.model = model

    def forward(self, x):
        return self.model(x).softmax(1)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("checkpoint", type=Path, help="runs/<run>/mood_b0.pt")
    parser.add_argument("--out", type=Path, help="default: mood_b0.onnx next to the checkpoint")
    parser.add_argument("--opset", type=int, default=17)
    args = parser.parse_args()
    out = args.out or args.checkpoint.with_suffix(".onnx")

    model = WithSoftmax(mood_model(args.checkpoint)).eval()
    sample = torch.randn(1, 3, IMG_SIZE, IMG_SIZE)
    torch.onnx.export(model, sample, out, input_names=["input"], output_names=["probs"], dynamic_axes={"input": {0: "batch"}, "probs": {0: "batch"}}, opset_version=args.opset, dynamo=False, external_data=False)

    x = torch.randn(5, 3, IMG_SIZE, IMG_SIZE)
    with torch.no_grad():
        expected = model(x).numpy()
    actual = ort.InferenceSession(str(out), providers=["CPUExecutionProvider"]).run(None, {"input": x.numpy()})[0]
    diff = float(np.abs(expected - actual).max())
    if diff > 1e-4 or not (expected.argmax(1) == actual.argmax(1)).all():
        raise SystemExit(f"ONNX output differs from torch: max abs diff {diff}")

    spec = {"model": out.name, "input": {"name": "input", "shape": [-1, 3, IMG_SIZE, IMG_SIZE], "layout": "NCHW RGB float32", "mean": MEAN, "std": STD, "scale": "pixel / 255 before mean/std"}, "output": {"name": "probs", "shape": [-1, len(MOODS)], "softmax": True}, "classes": MOODS}
    out.with_suffix(".json").write_text(json.dumps(spec, indent=2), encoding="utf-8")
    print(f"{out} ({out.stat().st_size / 1e6:.1f} MB), max abs diff vs torch {diff:.2e}, spec {out.with_suffix('.json').name}")


if __name__ == "__main__":
    main()
