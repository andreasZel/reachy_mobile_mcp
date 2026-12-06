"""Evaluates an exported mood ONNX model on held-out sessions, per frame and per command like the app."""
import argparse
import csv
import json
import re
import time
from collections import defaultdict
from pathlib import Path

import numpy as np
import onnxruntime as ort
import torch
from PIL import Image

from common import DATA, MOODS, ROOT, to_tensor
from train import metrics, table

CAPTURE_INDEX = re.compile(r"^(?P<capture>.+)_(?P<index>\d+)\.jpg$")


def read_rows(crops_dir, sessions):
    with open(crops_dir / "crops.csv", newline="", encoding="utf-8") as f:
        rows = [r for r in csv.DictReader(f) if r["label"] in MOODS]
    known = sorted({r["session"] for r in rows})
    chosen = sessions or known
    unknown = [s for s in chosen if s not in known]
    if unknown:
        raise SystemExit(f"Unknown sessions {unknown}, found {known}")
    return [r for r in rows if r["session"] in chosen], chosen


# Frames of one capture, split into groups the size of a command's capture
def command_groups(rows, frames):
    captures = defaultdict(list)
    for r in rows:
        match = CAPTURE_INDEX.match(Path(r["source"]).name)
        key = (r["session"], r["label"], match["capture"] if match else Path(r["source"]).stem)
        captures[key].append((int(match["index"]) if match else 0, r))
    groups = []
    for (_, label, _), items in sorted(captures.items()):
        ordered = [r for _, r in sorted(items, key=lambda x: x[0])]
        groups += [(label, ordered[i:i + frames]) for i in range(0, len(ordered), frames)]
    return groups


def predict(session, crops_dir, rows, batch=32):
    paths = [crops_dir / r["crop"] for r in rows]
    out = {}
    for i in range(0, len(paths), batch):
        x = torch.stack([to_tensor(Image.open(p)) for p in paths[i:i + batch]]).numpy()
        for path, probs in zip(paths[i:i + batch], session.run(None, {session.get_inputs()[0].name: x})[0]):
            out[path] = probs
    return out


# Same rule as MoodEstimator on the phone
def estimate(probs, min_confidence):
    if not probs:
        return MOODS.index("neutral"), "no_face"
    average = np.mean(probs, axis=0)
    best = int(average.argmax())
    if average[best] < min_confidence:
        return MOODS.index("neutral"), "low_confidence"
    return best, None


def one_hot(indices):
    return torch.nn.functional.one_hot(torch.tensor(indices), len(MOODS)).float()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("model", type=Path, help="mood_b0.onnx from export_onnx.py")
    parser.add_argument("--crops", type=Path, default=DATA / "crops", help="output of crop_faces.py")
    parser.add_argument("--sessions", default="", help="comma separated held-out sessions, default: all (use the test session of the run)")
    parser.add_argument("--frames", type=int, default=5, help="frames per command, as captured by the app")
    parser.add_argument("--min-confidence", type=float, default=0.5, help="MoodEstimator.MIN_CONFIDENCE")
    parser.add_argument("--out", type=Path, default=ROOT / "runs" / f"eval-{time.strftime('%Y%m%d-%H%M%S')}")
    args = parser.parse_args()

    rows, sessions = read_rows(args.crops, [s for s in args.sessions.split(",") if s])
    faces = [r for r in rows if r["status"] == "ok"]
    if not faces:
        raise SystemExit(f"No face crops for sessions {sessions}")
    session = ort.InferenceSession(str(args.model), providers=["CPUExecutionProvider"])
    probs = predict(session, args.crops, faces)

    frame = metrics(torch.tensor(np.stack([probs[args.crops / r["crop"]] for r in faces])), torch.tensor([MOODS.index(r["label"]) for r in faces]))
    groups = command_groups(rows, args.frames)
    estimates = [estimate([probs[args.crops / r["crop"]] for r in group if r["status"] == "ok"], args.min_confidence) for _, group in groups]
    command = metrics(one_hot([e[0] for e in estimates]), torch.tensor([MOODS.index(label) for label, _ in groups]))
    fallbacks = {reason: sum(e[1] == reason for e in estimates) for reason in ("no_face", "low_confidence")}

    args.out.mkdir(parents=True, exist_ok=True)
    report = {"model": str(args.model), "sessions": sessions, "frames_per_command": args.frames, "min_confidence": args.min_confidence, "frames": len(rows), "frames_with_face": len(faces), "commands": len(groups), "fallbacks": fallbacks, "frame": frame, "command": command}
    (args.out / "metrics.json").write_text(json.dumps(report, indent=2), encoding="utf-8")
    md = ["# Mood evaluation\n", f"Model `{args.model.name}`, sessions {', '.join(sessions)}. {len(faces)}/{len(rows)} frames with a face.\n", "## Per command\n", f"{len(groups)} commands of up to {args.frames} frames, probabilities averaged over faces, top < {args.min_confidence:g} -> neutral. Fallbacks: {fallbacks['no_face']} no face, {fallbacks['low_confidence']} low confidence.\n", table("Per command (app rule)", command), "## Per frame\n", table("Per frame (argmax)", frame)]
    (args.out / "report.md").write_text("\n".join(md), encoding="utf-8")
    print(f"commands: macro-F1 {command['macro_f1']:.3f}, accuracy {command['accuracy']:.3f}, fallbacks {fallbacks}")
    print(f"frames: macro-F1 {frame['macro_f1']:.3f}, accuracy {frame['accuracy']:.3f}")
    print(f"wrote {args.out / 'report.md'}, metrics.json")


if __name__ == "__main__":
    main()
