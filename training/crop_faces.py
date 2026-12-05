"""Detects the main face in each captured frame and saves a square crop."""
import argparse
import csv
from pathlib import Path

import mediapipe as mp
import numpy as np
from mediapipe.tasks.python import BaseOptions, vision
from PIL import Image

from common import DATA, DETECTOR, DETECTOR_URL, IMG_SIZE, MOODS, download

# Same rule as the app (#13): best face, square side = max(w, h) * (1 + 2 * margin)
MARGIN = 0.1
MIN_SCORE = 0.5


def square_box(box, width, height):
    side = max(box.width, box.height) * (1 + 2 * MARGIN)
    cx = box.origin_x + box.width / 2
    cy = box.origin_y + box.height / 2
    left = max(0, round(cx - side / 2))
    top = max(0, round(cy - side / 2))
    return left, top, min(width, round(cx + side / 2)), min(height, round(cy + side / 2))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--dataset", type=Path, default=DATA / "dataset", help="<session>/<mood>/*.jpg from scripts/pull_dataset.mjs")
    parser.add_argument("--out", type=Path, default=DATA / "crops")
    args = parser.parse_args()

    options = vision.FaceDetectorOptions(base_options=BaseOptions(model_asset_path=str(download(DETECTOR_URL, DETECTOR))), min_detection_confidence=MIN_SCORE)
    rows = []
    with vision.FaceDetector.create_from_options(options) as detector:
        for source in sorted(args.dataset.glob("*/*/*.jpg")):
            session, label = source.parent.parent.name, source.parent.name
            if label not in MOODS:
                continue
            image = Image.open(source).convert("RGB")
            result = detector.detect(mp.Image(image_format=mp.ImageFormat.SRGB, data=np.asarray(image)))
            row = {"source": source.relative_to(args.dataset).as_posix(), "crop": "", "session": session, "label": label, "status": "no_face", "score": ""}
            if result.detections:
                best = max(result.detections, key=lambda d: d.categories[0].score)
                crop = Path(session, label, source.name)
                (args.out / crop).parent.mkdir(parents=True, exist_ok=True)
                image.crop(square_box(best.bounding_box, *image.size)).resize((IMG_SIZE, IMG_SIZE), Image.BILINEAR).save(args.out / crop, quality=95)
                row.update(crop=crop.as_posix(), status="ok", score=f"{best.categories[0].score:.3f}")
            rows.append(row)

    if not rows:
        raise SystemExit(f"No frames under {args.dataset}/<session>/<mood>/")
    args.out.mkdir(parents=True, exist_ok=True)
    with open(args.out / "crops.csv", "w", newline="", encoding="utf-8") as f:
        writer = csv.DictWriter(f, fieldnames=list(rows[0]))
        writer.writeheader()
        writer.writerows(rows)
    ok = sum(r["status"] == "ok" for r in rows)
    print(f"{ok}/{len(rows)} frames with a face -> {args.out}")
    for session in sorted({r["session"] for r in rows}):
        counts = [sum(r["session"] == session and r["label"] == m and r["status"] == "ok" for r in rows) for m in MOODS]
        print(f"  {session}: " + ", ".join(f"{m} {c}" for m, c in zip(MOODS, counts)))


if __name__ == "__main__":
    main()
