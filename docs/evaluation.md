# Evaluation

How the system is measured, and the results so far. Each section says how to reproduce its numbers. `—` means not measured yet.

| What | Status |
|---|---|
| Routing, typed text (keyword router, Laya on PC) | measured |
| Routing, end to end (robot audio -> STT -> router) | needs the phone |
| Mood, per frame and per command | needs real captures (#11) and a trained model (#12) |
| Latency per stage | needs the phone |
| Notes transcription (WER, lost audio) | needs the phone (#4, #15) |

## 1. Routing

Three labels: `play_mood_music`, `start_transcription`, `none` (anything else, the router answers `UNKNOWN` and the robot gets `error`).

**Sets**
- Tuning set: `spikes/laya/commands.csv`, 28 Greek + 28 English. The keyword stems were written while looking at it, so its scores are optimistic.
- Held-out set: `evaluation/routing.csv`, 30 Greek + 30 English (10 per label per language), new phrasing only (the test checks that no text is in both sets). It includes hard negatives that mention a keyword but are not the command ("what's the name of this song?", "delete my notes"). Do not change the routers to fix misses on this set; add new phrases to the tuning set instead, otherwise it stops measuring anything.

**Keyword router** (`.\gradlew.bat testDebugUnitTest --tests "*RoutingEvaluationTest*"`, writes `app/build/reports/evaluation/routing.md` with the confusion matrix and every miss)

| Set | Greek | English | All |
|---|---|---|---|
| Tuning | 28/28 (1.000) | 28/28 (1.000) | 56/56 (1.000) |
| Held-out | 23/30 (0.767) | 22/30 (0.733) | 45/60 (0.750) |

Held-out confusion (rows true, columns predicted):

| | PLAY_MUSIC | START_NOTES | UNKNOWN |
|---|---|---|---|
| PLAY_MUSIC | 16 | 0 | 4 |
| START_NOTES | 0 | 13 | 7 |
| UNKNOWN | 2 | 2 | 16 |

Most misses are commands with no keyword stem ("play something happy", "jot this down", "κράτα πρακτικά", "άρχισε να γράφεις"); the 4 false positives are the hard negatives.

**Laya, PC** (`laya-multilingual` fp32 on CPU, zero-shot; `spikes/laya/.venv/Scripts/python spikes/laya/baseline.py --data evaluation/routing.csv`)

| Set | Greek | English | All | Confidence >= 0.8 |
|---|---|---|---|---|
| Tuning (#5) | 0.86 | 0.79 | 0.82 | 32/56 answered, all correct |
| Held-out | 0.80 | 0.80 | 0.80 | 40/60 answered, 36 correct (0.90) |

Median 326 ms per command on the PC. Laya and the keyword router miss mostly different phrases.

**LayaRouter (#14)**: the int8 graph the app runs, gated: Laya's answer when its top probability is >= 0.8, else the keyword router. The design comes from #5 (tuning set), not from the held-out set. Probabilities are the ones `spikes/laya/golden.py` records with ONNX Runtime 1.32 (the app's version) on the PC CPU; the same `RoutingEvaluationTest` run writes `app/build/reports/evaluation/routing-laya.md`.

| Router | Held-out Greek | Held-out English | Held-out all | Tuning all |
|---|---|---|---|---|
| Keyword | 0.767 | 0.733 | 0.750 | 1.000 |
| Laya int8 alone (argmax) | 0.700 | 0.767 | 0.733 | 0.804 |
| Laya fp32 alone (argmax) | 0.800 | 0.800 | 0.800 | 0.821 |
| **Laya int8 >= 0.8, else keyword** | **0.833** | **0.867** | **0.850** | **1.000** |
| Keyword, else Laya int8 >= 0.8 | 0.833 | 0.867 | 0.850 | 1.000 |

The int8 graph is less confident than fp32: it answers 21/60 held-out commands at >= 0.8 (2 wrong) where fp32 answers 40. The combined router fixes 6 keyword misses with no new errors; the 9 left are commands neither knows ("take minutes", "κράτα πρακτικά", "άρχισε να γράφεις") and the 4 hard negatives, which Laya is not confident about either. int8 output depends on the runtime's int8 kernels (ORT 1.17.3 on the same PC moves probabilities by up to 0.34), so the phone's ARM numbers have to be measured there.

**End to end** (robot audio -> STT -> router, on the phone): record each held-out phrase as a WAV, send it with `node scripts/fake_robot.mjs --wav <file> --realtime`, and read the `transcript` and `route` columns of the latency log (section 3).

| Router | Greek | English | All | STT failures |
|---|---|---|---|---|
| Keyword | — | — | — | — |
| Laya + keyword fallback (#14) | — | — | — | — |

## 2. Mood

Classes `positive`, `neutral`, `negative`. Split by capture session, never by frame (`training/train.py`); the test session is never used for training or model choice.

- **Per frame**: argmax of the model on each face crop, the same metric as `train.py`'s before/after report.
- **Per command**: what the app does (`MoodEstimator`): frames of one capture are grouped by 5, probabilities averaged over frames with a face, top probability < 0.5 -> `neutral`, no face -> `neutral`. Fallbacks are counted separately.

Run on the exported ONNX file, the one the phone loads:

```
cd training
.venv\Scripts\python evaluate.py runs\<run>\mood_b0.onnx --sessions <test session>
```

It writes `runs/eval-<time>/report.md` (per-class precision, recall, F1 and confusion matrix) and `metrics.json`. The pretrained-only baseline is in the training run's `report.md`.

| Model | Test session | Per-frame macro-F1 | Per-command macro-F1 | Neutral fallbacks |
|---|---|---|---|---|
| HSEmotion B0, classes summed (baseline) | — | — | n/a | n/a |
| Fine-tuned B0 (`mood_b0.onnx`) | — | — | — | — |

Per-class F1 and the confusion matrix of the fine-tuned model go here.

## 3. Latency

The app appends one row per robot command to `evaluation/latency.csv` in its external files dir (`LatencyLog`), times in ms from the moment the command audio is complete:

| Column | Stage |
|---|---|
| `stt_ms` | speech recognition, all languages tried (`CommandTranscriber`) |
| `route_ms` | routing |
| `mood_ms` | `capture_frames` round trip + face crop + model (music only) |
| `tool_ms` | MCP tool call (song start, or notes file + `start_stream`) |
| `total_ms` | until the reply to the robot is sent |

The row also has the transcript, language, route, mood and the STT error if any, so the same file gives end-to-end routing results. The robot-side time (`command_end` sent -> `idle` / `error` / `start_stream` received) comes from the fake robot's `--latency-csv`.

```
adb forward tcp:8765 tcp:8765
node scripts/fake_robot.mjs --wav suggest_song.wav --jpeg face.jpg --realtime --latency-csv evaluation/results/robot.csv
node scripts/latency_report.mjs --robot evaluation/results/robot.csv
```

`latency_report.mjs` pulls the phone's log to `evaluation/results/latency.csv` (git-ignored: it contains transcripts) and prints n, median, p90 and max per stage, overall and per route. Paste its tables here with the phone model and Android version.

| Stage | n | median ms | p90 ms | max ms |
|---|---|---|---|---|
| stt_ms | — | — | — | — |
| route_ms | — | — | — | — |
| mood_ms | — | — | — | — |
| tool_ms | — | — | — | — |
| total_ms | — | — | — | — |
| robot side, reply | — | — | — | — |

The fake robot answers `capture_frames` at once from one JPEG, so `mood_ms` here leaves out the real camera; repeat with the robot for the final number.

## 4. Notes transcription

Measured over a 10+ minute recording with a reference text (UTF-8, what is said in the WAV). WER uses the same tokens as the app (`TextNormalizer`: lowercase, no accents, final sigma as σ) and word-level Levenshtein (`WordAlignment`). Uncovered audio is stream audio no recognizer session heard: a session covers from its start to its end of speech (to where it ended in segmented mode; a failed session only up to its last result). Audio dropped over the 5 minute backlog cap is counted separately.

- **Single session, segmented, restart with buffering**: the #4 harness ("Long transcription test" screen) writes WER, uncovered spans and missed runs to `spike/long-<mode>-<time>.md`.
- **Streaming (#15)**, the real notes path: each notes session appends a row to `evaluation/notes.csv` in the app's external files dir (`NotesLog`: mode, overlap, audio, dropped, sessions, segments, errors, whether segmented mode was ignored, uncovered ms, spans, longest gap, the 20 longest gaps as `mm:ss+ms`, error). The notes file footer also says `N s not heard` when anything was. Then on the PC:

```
adb forward tcp:8765 tcp:8765
node scripts/fake_robot.mjs --wav take_notes.wav --notes-wav long.wav --realtime --timeout 900
node scripts/notes_report.mjs --ref long.txt
```

`notes_report.mjs` pulls `notes/` and `evaluation/notes.csv` to `evaluation/results/` (git-ignored), scores the newest notes file (or `--notes <file>`) and prints the row below, the run's coverage, the unheard spans and the longest runs of reference words missing from the notes with the time of the last segment before each. Tests: `node --test scripts/lib/notes_metrics.test.mjs`.

| Approach | Audio | WER | Uncovered audio | Longest gap |
|---|---|---|---|---|
| Single session (#10) | — | — | — | — |
| Segmented session (#4) | — | — | — | — |
| Restart with buffering (#4) | — | — | — | — |
| Streaming (#15) | — | — | — | — |
