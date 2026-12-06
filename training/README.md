# Mood model (#12)

Fine-tunes a small pretrained facial expression model on our own Reachy camera frames and exports it for the app. Classes: `positive`, `neutral`, `negative`.

- **Model**: HSEmotion `enet_b0_8_best_afew` (timm `tf_efficientnet_b0`, 8 AffectNet classes, Apache-2.0, 4M params). Weights come from its ONNX release, because the `.pt` release is a pickled module that runs code on load. `common.convert_hsemotion` copies each ONNX conv into timm (BatchNorm is folded in the ONNX graph, so each BN becomes an identity that carries the folded bias). The converted model matches onnxruntime to ~2e-6 and is saved as a plain state dict (`models/hsemotion_b0_8.pt`, loaded with `weights_only=True`).
- **Baseline**: the 8 class probabilities summed into moods: happiness -> positive; neutral, surprise -> neutral; anger, contempt, disgust, fear, sadness -> negative.
- **Face crop**: MediaPipe Face Detector, BlazeFace short range (`blaze_face_short_range.tflite`, same model as `tasks-vision` on Android). Highest-score face with score >= 0.5, square box of side `max(w, h) * 1.2` centered on the detection, clipped to the frame, resized to 224x224. The app (#13) must crop the same way.
- **Input**: RGB, 224x224, `pixel / 255`, ImageNet mean `[0.485, 0.456, 0.406]` / std `[0.229, 0.224, 0.225]`, NCHW float32.
- **Fine-tune**: new 3-class head warm-started from the mean of each mood's AffectNet rows. `conv_head` and the head always train, `--unfreeze N` also trains the last N block stages, BatchNorm stays frozen. AdamW, class-weighted cross-entropy with label smoothing 0.1, augmentation (crop, flip, rotation, color jitter), early stop on validation macro-F1. The tuning loop tries every `--lrs` x `--unfreeze` pair and keeps the best one by validation macro-F1. Test sessions are used only for the final before/after numbers.
- **Split**: by session folder, never by frame. Default: last session by name = test, the one before it = validation, the rest = train (needs 3+ sessions). Override with `--test-sessions` / `--val-sessions`.
- **Export**: ONNX (opset 17) with softmax in the graph, input `input` `[N, 3, 224, 224]`, output `probs` `[N, 3]`; it runs on `onnxruntime-android`, the same runtime as the Laya router. Checked against torch after export.

## Run

```
py -3.12 -m venv .venv
.venv\Scripts\pip install -r requirements.txt
node ..\scripts\pull_dataset.mjs
.venv\Scripts\python crop_faces.py
.venv\Scripts\python train.py
.venv\Scripts\python export_onnx.py runs\<run>\mood_b0.pt
.venv\Scripts\python evaluate.py runs\<run>\mood_b0.onnx --sessions <test session>
```

- `pull_dataset.mjs` copies the phone's captures to `data/dataset/<session>/<mood>/*.jpg`.
- `crop_faces.py` writes `data/crops/<session>/<mood>/*.jpg` plus `data/crops/crops.csv` (frames with no face are listed as `no_face` and skipped). The first run downloads the detector and the HSEmotion ONNX to `models/`.
- `train.py` writes `runs/<time>/`: `report.md` (per-class F1 and confusion matrix, before vs after, on test and validation, plus the trial table), `metrics.json`, `train.log`, `mood_b0.pt`. Use `--lrs`, `--unfreeze`, `--epochs`, `--patience` to change the grid.
- `export_onnx.py` writes `mood_b0.onnx` (~16 MB) and `mood_b0.json` (input/output spec) next to the checkpoint.
- `evaluate.py` (#16) runs the exported ONNX file on held-out sessions per frame and per command like the app (5 frames, averaged, top < 0.5 or no face -> `neutral`) and writes `runs/eval-<time>/report.md` + `metrics.json`. Results go in `docs/evaluation.md`.

`data/`, `models/` and `runs/` are git-ignored: face images and weights never go into git.
