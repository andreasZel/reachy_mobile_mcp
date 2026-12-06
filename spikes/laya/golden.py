"""Reference inputs and outputs for the Kotlin LayaRouter port (#14)."""
import argparse
import csv
import json
from pathlib import Path

import onnxruntime
from laya.common import build_sequence
from laya.onnx_agent import ONNXAgent

from baseline import QUESTIONS

ROOT = Path(__file__).resolve().parents[2]


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--model", default="convaiinnovations/laya-multilingual")
    parser.add_argument("--onnx", default=str(Path(__file__).with_name("onnx") / "laya-int8.onnx"))
    parser.add_argument("--onnx-fp32", default=str(Path(__file__).with_name("onnx") / "laya.onnx"))
    parser.add_argument("--out", default=str(ROOT / "app/src/test/resources/laya/golden.json"))
    args = parser.parse_args()

    agent = ONNXAgent(args.model, onnx_path=args.onnx)
    fp32 = ONNXAgent(args.model, onnx_path=args.onnx_fp32)
    q = QUESTIONS["tool"]
    internal = {"t": q["type"], "ins": q["instructions"], "crit": q["criteria"]}
    rows = []
    for name in ["spikes/laya/commands.csv", "evaluation/routing.csv"]:
        rows += [{**r, "set": name} for r in csv.DictReader(open(ROOT / name, encoding="utf-8"))]

    cases = []
    for r in rows:
        ids, markers = build_sequence(agent.tok, r["text"], internal, agent.cfg["max_len"], agent.cfg["head_max_len"])
        ans = agent.predict(r["text"], QUESTIONS)["answers"]["tool"]
        ans32 = fp32.predict(r["text"], QUESTIONS)["answers"]["tool"]
        cases.append({"set": r["set"], "lang": r["lang"], "text": r["text"], "tool": r["tool"], "ids": ids, "markers": markers, "probs": [ans["probabilities"][k] for k in q["criteria"]], "choice": ans["choice"], "probs_fp32": [ans32["probabilities"][k] for k in q["criteria"]]})

    Path(args.out).parent.mkdir(parents=True, exist_ok=True)
    Path(args.out).write_text(json.dumps({"onnx": Path(args.onnx).name, "onnx_fp32": Path(args.onnx_fp32).name, "onnxruntime": onnxruntime.__version__, "options": list(q["criteria"]), "instructions": q["instructions"], "criteria": q["criteria"], "cases": cases}, ensure_ascii=False), encoding="utf-8")
    print(f"{len(cases)} cases -> {args.out}")


if __name__ == "__main__":
    main()
