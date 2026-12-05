# Tasks

Project brief, protocol and flows: `HANDOFF.md`. Each task = one GitHub issue (same number) = one branch.

## Next task
**#3 Spike: SpeechRecognizer with EXTRA_AUDIO_SOURCE** on `feat/3-stt-audio-source-spike` (needs the target phone over adb; #6 and #8 can start without it)

## How to work
- `git checkout master && git pull`, then `git checkout -b feat/<issue>-<slug>`
- Set the task to `in progress` here, tick items as they are done, set `done` when the PR is open
- Issues and PRs: `node scripts/github.mjs` (run with no args for usage), e.g. `node scripts/github.mjs issue view 2`, `node scripts/github.mjs pr create --head feat/2-android-skeleton --title "..." --body-file pr.md`
- The commit hook (`.githooks/prepare-commit-msg`) adds `[<issue>]`; on a new clone run `git config core.hooksPath .githooks`

Status: `todo` · `in progress` · `done` · `blocked` · `dropped`

## Decisions
| Date | Decision |
|---|---|
| 2026-12-05 | Kotlin + Jetpack Compose, minSdk 33 (`EXTRA_AUDIO_SOURCE`) |
| 2026-12-05 | `training/` uses Python + PyTorch with an explicit training loop |
| 2026-12-05 | Routing goes through a `Router` interface: keyword router first, Laya later if #5 passes |
| 2026-12-05 | Build stack pinned to locally cached, compatible versions: Gradle 8.13, AGP 8.13.1, Kotlin 2.2.20, Compose BOM 2025.10.00, compile/target SDK 36. AGP 9.x / Kotlin 2.5 exist; upgrading is a separate change (AGP 9 has built-in Kotlin support) |

## Tasks

### 1. Project tooling and task plan
Issue #1 · `feat/1-project-tooling` · **done**
- [x] `scripts/github.mjs`
- [x] Activate commit hook (`core.hooksPath`)
- [x] Issues #1–#16 and this file

### 2. Android project skeleton
Issue #2 · `feat/2-android-skeleton` · **done**
- [x] Gradle Kotlin DSL, version catalog, Compose, minSdk 33
- [x] Foreground service to host the server
- [x] Settings screen: port, phone IP
- [x] Release signing from `BOOKL_*` env vars
- [x] `.gitignore` for build outputs, `local.properties`, keystores
- [ ] Run on the target phone (no device was connected; `assembleDebug` and `lintDebug` pass)

Notes: package `io.github.andreaszel.reachymobile`. `ServerService` is a `connectedDevice` foreground service that only publishes `ServerStatus` for now; #6 adds the socket. Port is in `AppSettings` (SharedPreferences, default 8765). Signing reads env vars first, then `.env`; if the keystore file is missing the release APK is unsigned. Build: `.\gradlew.bat assembleDebug`, install: `adb install -r app\build\outputs\apk\debug\app-debug.apk`.

### 3. Spike: SpeechRecognizer with EXTRA_AUDIO_SOURCE
Issue #3 · `feat/3-stt-audio-source-spike` · **in progress** · needs #2
- [ ] Greek WAV via `EXTRA_AUDIO_SOURCE` pipe on the target phone
- [ ] Required extras (encoding, rate, channels)
- [ ] On-device vs online recognizer
- [ ] English check
- [ ] Result in Decisions
- [x] Docs checked: defaults PCM 16-bit / 1 ch / 16 kHz, `RECORD_AUDIO` required, main thread only, `<queries>` for `RecognitionService`
- [x] Test harness: "Speech test" screen

Notes: harness is `stt/AudioSourceRecognizer` + `ui/SpeechTestScreen`. Pick a WAV, choose language, toggle on-device / prefer offline / format extras / real-time pacing / trailing silence / segmented, then Transcribe; "Check support" logs installed/supported/online languages, "Download model" calls `triggerModelDownload`. Everything is also logged to Logcat tag `SttSpike` (`adb logcat -s SttSpike`). Make a test WAV: `ffmpeg -i in.m4a -ar 16000 -ac 1 -sample_fmt s16 greek.wav`, push it: `adb push greek.wav /sdcard/Download/`. Blocked on the target phone for the remaining items.

### 4. Spike: long transcription
Issue #4 · `feat/4-long-transcription-spike` · **todo** · needs #3
- [ ] Segmented session with audio source
- [ ] Restart with buffering
- [ ] Measure gaps over 5+ minutes
- [ ] Approach in Decisions

### 5. Spike: Laya model on Android
Issue #5 · `feat/5-laya-spike` · **todo** · needs #2
- [ ] Current docs, model format, license
- [ ] Load model + tokenizer on the phone
- [ ] Load time, latency, memory
- [ ] Greek and English commands
- [ ] Laya vs keyword decision in Decisions

### 6. WebSocket server and protocol
Issue #6 · `feat/6-websocket-server` · **todo** · needs #2
- [ ] Ktor CIO WebSocket server, configurable port
- [ ] kotlinx.serialization message types
- [ ] Binary dispatch (audio vs JPEG)
- [ ] Session state machine
- [ ] `scripts/fake_robot` WAV sender

### 7. Command transcription
Issue #7 · `feat/7-command-transcription` · **todo** · needs #3, #6
- [ ] Buffer PCM between `command_start`/`command_end`
- [ ] Recognize Greek and English
- [ ] Timeout/empty -> `error`
- [ ] Transcript in UI

### 8. MCP server, song lists and playback
Issue #8 · `feat/8-mcp-server-music` · **todo** · needs #2
- [ ] Kotlin MCP SDK, in-process transport
- [ ] `play_mood_music(mood)`
- [ ] Song lists config, playback
- [ ] Stub transcription tools

### 9. Keyword router (MCP client)
Issue #9 · `feat/9-keyword-router` · **todo** · needs #7, #8
- [ ] `Router` interface
- [ ] Accent-insensitive Greek/English matching
- [ ] Music and notes intents, unknown -> `error`
- [ ] Unit tests

### 10. Notes tools
Issue #10 · `feat/10-notes-tools` · **todo** · needs #9
- [ ] `start_transcription()` -> `start_stream`, timestamped Markdown file
- [ ] Write recognized text
- [ ] `stop_requested` -> `stop_transcription()` -> `stop_stream`, `idle`
- [ ] Notes list in the app

### 11. Mood dataset capture
Issue #11 · `feat/11-mood-dataset-capture` · **todo** · needs #6
- [ ] Debug capture mode saving `capture_frames` JPEGs
- [ ] Label + session id per capture
- [ ] Pull to PC via adb
- [ ] Images git-ignored

### 12. Mood model training
Issue #12 · `feat/12-mood-training` · **todo** · needs #11
- [ ] Face detection and crop
- [ ] Session-based split
- [ ] Baseline evaluation
- [ ] Explicit fine-tune loop, last layers
- [ ] Per-class F1 + confusion matrix, before vs after
- [ ] Export for Android (ONNX or TFLite)
- [ ] `requirements.txt` + README

### 13. Mood integration
Issue #13 · `feat/13-mood-integration` · **todo** · needs #9, #12
- [ ] On-device face detection + crop
- [ ] 5 frames, average probabilities
- [ ] No face / low confidence -> `neutral` + log
- [ ] Music flow end-to-end

### 14. Laya router
Issue #14 · `feat/14-laya-router` · **todo** · needs #5, #9 (dropped if #5 fails)
- [ ] `LayaRouter` behind `Router`
- [ ] Keyword fallback
- [ ] Accuracy comparison

### 15. Streaming transcription
Issue #15 · `feat/15-streaming-transcription` · **todo** · needs #4, #10
- [ ] Continuous transcription, no lost audio
- [ ] Timestamped segments in the file
- [ ] Error/restart handling

### 16. Evaluation
Issue #16 · `feat/16-evaluation` · **todo** · needs #13, #15
- [ ] Mood F1 + confusion matrix
- [ ] Routing accuracy (Greek + English)
- [ ] Latency
- [ ] `docs/evaluation.md`
