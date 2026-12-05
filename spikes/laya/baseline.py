"""PC baseline: laya-multilingual routing Greek/English commands to tools."""
import argparse
import csv
import json
import os
import statistics
import time
from collections import Counter, defaultdict
from pathlib import Path

import laya
from laya.onnx_agent import ONNXAgent
import psutil

QUESTIONS = {
    "tool": {
        "type": "choice",
        "instructions": "Which tool should handle this voice command?",
        "criteria": {
            "play_mood_music": "play or suggest a song or music",
            "start_transcription": "take notes, write down or transcribe what the user says",
            "none": "anything else",
        },
    }
}


def rss_mb():
    return psutil.Process(os.getpid()).memory_info().rss / 2**20


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--model", default="convaiinnovations/laya-multilingual")
    parser.add_argument("--data", default=str(Path(__file__).with_name("commands.csv")))
    parser.add_argument("--threshold", type=float, default=0.8)
    parser.add_argument("--out", default=None)
    parser.add_argument("--onnx", default=None, help="run this ONNX graph through laya.ONNXAgent")
    args = parser.parse_args()

    rows = list(csv.DictReader(open(args.data, encoding="utf-8")))

    rss_before = rss_mb()
    t0 = time.perf_counter()
    agent = ONNXAgent(args.model, onnx_path=args.onnx) if args.onnx else laya.Agent(args.model)
    load_s = time.perf_counter() - t0
    rss_loaded = rss_mb()

    agent.predict(rows[0]["text"], QUESTIONS)

    results = []
    for row in rows:
        t = time.perf_counter()
        out = agent.predict(row["text"], QUESTIONS)
        ms = (time.perf_counter() - t) * 1000
        ans = out["answers"]["tool"]
        results.append({**row, "pred": ans["choice"], "probs": ans["probabilities"], "conf": ans["answer_confidence"], "route": ans.get("route") or ("auto" if ans["answer_confidence"] >= args.threshold else "review"), "ms": ms})

    by_lang = defaultdict(list)
    for r in results:
        by_lang[r["lang"]].append(r)
        by_lang["all"].append(r)

    print(f"\nmodel {args.model}")
    print(f"load {load_s:.1f} s, rss {rss_before:.0f} -> {rss_loaded:.0f} MB, peak after run {rss_mb():.0f} MB")
    for lang, rs in by_lang.items():
        acc = sum(r["pred"] == r["tool"] for r in rs) / len(rs)
        auto = [r for r in rs if r["route"] == "auto"]
        auto_acc = sum(r["pred"] == r["tool"] for r in auto) / len(auto) if auto else float("nan")
        print(f"{lang:>3}: acc {acc:.2f} ({len(rs)}), auto {len(auto)} with acc {auto_acc:.2f}, preds {dict(Counter(r['pred'] for r in rs))}")
    lat = [r["ms"] for r in results]
    print(f"latency median {statistics.median(lat):.0f} ms, max {max(lat):.0f} ms")

    print("\nmisses:")
    for r in results:
        if r["pred"] != r["tool"]:
            print(f"  [{r['lang']}] {r['text']!r}: want {r['tool']}, got {r['pred']} ({r['conf']:.2f}, {r['route']})")

    if args.out:
        Path(args.out).write_text(json.dumps(results, ensure_ascii=False, indent=1), encoding="utf-8")


if __name__ == "__main__":
    main()
