# Tasks

Project brief, protocol and flows: `HANDOFF.md`. Each task = one GitHub issue (same number) = one branch.

## Next task
**#16 Evaluation** on `feat/16-evaluation` (branched from `feat/13-mood-integration`): scaffolding done (held-out routing set and report, mood `evaluate.py`, per-stage latency log + `latency_report.mjs`, `docs/evaluation.md` with the typed-text routing numbers); the remaining numbers need #11 captures, a #12 run, #15 and the phone. #13 code is done and waits for a trained `mood_b0.onnx` and the phone. #4 harness is done, its measurements need the phone. #12 waits for real #11 captures. #11 still needs real sessions captured. #10, #7 and #9 wait for their fake-robot checks; #5, #6, #8 and #3 still need the phone. #14 (on `feat/14-laya-router`, branched from `feat/16-evaluation`) is coded and evaluated on typed text (held-out 0.850 vs keyword 0.750); it needs the phone for load time, latency, memory and ARM int8 accuracy, then the Laya vs keyword decision. #15 (on `feat/15-streaming-transcription`, branched from `feat/14-laya-router`) is coded and tested on the JVM; it needs a 10+ minute run on the phone and #4's numbers to pick mode, overlap and catch-up speed. #16's notes tooling (on `feat/16-notes-evaluation`, branched from `feat/15-streaming-transcription`) is done: coverage logged per notes run, `scripts/notes_report.mjs` scores a pulled notes file against a reference text; that 10+ minute phone run fills section 4 of `docs/evaluation.md`. Every open item now needs the phone or real captures.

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
| 2026-12-05 | Ktor 3.3.0 + kotlinx.serialization 1.9.0 for the server (built for Kotlin 2.2; Ktor 3.6 exists, upgrade with the build stack) |
| 2026-12-05 | `scripts/fake_robot.mjs` is plain Node 22 (built-in `WebSocket`), no Python or npm dependencies |
| 2026-12-05 | Build stack pinned to locally cached, compatible versions: Gradle 8.13, AGP 8.13.1, Kotlin 2.2.20, Compose BOM 2025.10.00, compile/target SDK 36. AGP 9.x / Kotlin 2.5 exist; upgrading is a separate change (AGP 9 has built-in Kotlin support) |
| 2026-12-05 | MCP Kotlin SDK 0.10.0 (`kotlin-sdk-client` + `kotlin-sdk-server`): newest release built with Kotlin 2.2 / Ktor 3.2; 0.11+ needs Kotlin 2.3. Playback with `MediaPlayer`, no ExoPlayer dependency |
| 2026-12-06 | Mood model: HSEmotion B0 (`tf_efficientnet_b0`, Apache-2.0) fine-tuned to 3 moods, exported as ONNX for `onnxruntime-android` (one runtime with Laya, no TFLite). Face crop with MediaPipe BlazeFace short range on PC and phone (`tasks-vision`) so crops match |
| 2026-12-06 | App packages only `arm64-v8a`: ONNX Runtime + MediaPipe native libs are ~50 MB per ABI (debug APK 267 MB with all four ABIs, 92 MB with arm64 only). No emulator is usable here anyway |
| 2026-12-06 | Mood model is not bundled in the APK: loaded from `models/mood_b0.onnx` in the external files dir and reloaded when pushed again, so retraining needs no rebuild; missing model -> `neutral` |
| 2026-12-06 | Routing is scored on a frozen held-out set (`evaluation/routing.csv`); `spikes/laya/commands.csv` is the tuning set. Routers are never changed to fix held-out misses |
| 2026-12-06 | App routes with `LayaRouter` (Laya int8 when top probability >= 0.8, else keyword); without the Laya files it is the keyword router. Laya model and tokenizer are pushed to `models/`, not bundled. Final keep/drop waits for #5's phone numbers |
| 2026-12-06 | JVM unit tests use desktop `onnxruntime` 1.17.3 (newer versions crash with the JDKs' bundled `msvcp140.dll`); int8 results are compared only on the app's runtime version |
| 2026-12-23 | Commands and notes use the default recognizer (`onDevice = false`): the on-device engine on the Redmi Note 12 Pro has no el-GR (not even downloadable), and the default one (`com.google.android.tts`) takes `EXTRA_AUDIO_SOURCE` |
| 2026-12-23 | Both engines put the words in partials and often end with an empty final (or `NO_MATCH`) with `EXTRA_AUDIO_SOURCE`, so the recognizers ask for partials and use the last one when the final is empty (`RecognizedText`) |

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
Issue #4 · `feat/4-long-transcription-spike` · **in progress** · needs #3 (branched from `feat/12-mood-training`)
- [x] Docs checked: `EXTRA_SEGMENTED_SESSION` is a String naming the mode; with `EXTRA_AUDIO_SOURCE` the session ends "when and only when the audio is closed", results via `onSegmentResults`, end via `onEndOfSegmentedSession`, "may have no effect" on some recognizers. Word timing (`EXTRA_REQUEST_WORD_TIMING`, `RECOGNITION_PARTS`, ms from session start) is API 34+
- [x] Test harness: "Long transcription test" screen
- [ ] Segmented session with audio source (on the target phone)
- [ ] Restart with buffering (on the target phone)
- [ ] Measure gaps over 5+ minutes
- [ ] Approach in Decisions

Notes: `stt/LongTranscriptionSpike` streams a WAV at real-time pace like the robot (a producer thread advances a `produced` position in 100 ms chunks) and keeps a recognizer on it. Modes: Segmented (one session, `EXTRA_SEGMENTED_SESSION = EXTRA_AUDIO_SOURCE`, pipe closed after the stream + 1.5 s silence; an `onResults` here is logged as "segmented not supported"), Restart, live (new recognizer after each result, starting at the live position: the naive baseline, audio during the restart is lost), Restart, buffered (next session resumes from the position written when `onEndOfSpeech` fired, minus an overlap of 0/500/1000/2000 ms, since up to ~2 s can sit unread in the pipe; the backlog is written at 1x, 2x or max catch-up speed). `NO_MATCH` / `SPEECH_TIMEOUT` restart at once, other errors retry after 250 ms, 6 in a row stop the run. Each session records start, end of speech, end, covered-to and ready latency (wall ms from the previous end to `onReadyForSpeech`). The report (`stt/LongSpikeReport`) lists sessions, uncovered audio (`AudioSpan.uncovered`), the transcript with stream times (from word timing on Android 14+, else arrival position, marked `~`) and, with a reference text, WER plus the longest runs of missed reference words (`WordAlignment`, tokens via `TextNormalizer`), which is where restart gaps show. Reports go to `spike/long-<mode>-<time>.md` in the app's external files dir; Logcat tag `LongSttSpike`. Make a 5+ min WAV: `ffmpeg -f concat -safe 0 -i list.txt -ar 16000 -ac 1 -sample_fmt s16 long.wav` (list.txt: `file 'a.m4a'` lines), write what is said to `long.txt` (UTF-8), `adb push long.wav long.txt /sdcard/Download/`, run each mode, then `adb pull /sdcard/Android/data/io.github.andreaszel.reachymobile/files/spike/`. Tests: `LongSpikeMetricsTest`.

### 5. Spike: Laya model on Android
Issue #5 · `feat/5-laya-spike` · **in progress** · needs #2
- [x] Current docs, model format, license
- [x] PC baseline on Greek/English commands (`spikes/laya/`)
- [x] ONNX int8 export
- [ ] Load model + tokenizer on the phone
- [ ] Load time, latency, memory
- [ ] Greek and English commands
- [ ] Laya vs keyword decision in Decisions

Notes: `convaiinnovations/laya-multilingual`, Apache 2.0. Not generative: a "System 1 decision model" (mmBERT-base + decision head, 322M params, 256k vocab, 1024 ctx). Input is text plus typed questions (`choice` / `score` / `noul`); each option is scored at its own `[MASK]` and softmaxed, so tool names can be the `choice` options with no retraining. Output has per-answer probabilities and `route` (`auto`/`review`), usable as the keyword-fallback gate. Files: `model.safetensors` 644 MB (likely F16); ONNX fp32 repack `verdict-models/laya-multilingual` is 1.29 GB with `tokenizer/tokenizer.json` and a `model.json` manifest; no quantized or mobile build published. Greek is not named (claims 100+ languages, benchmarked on MASSIVE's 51). Zero-shot typed-decision accuracy is low (0.342 multilingual), temperatures ship uncalibrated. Plan for Android: ONNX Runtime Android, our own int8 dynamic quantization of the ONNX export (~330 MB target), tokenizer from `tokenizer.json` (Kotlin port or ORT extensions), input encoding copied from the `laya` Python package / `model.json`. First step is a PC baseline with `pip install laya` on our Greek/English commands; if that is weak, drop to keyword routing without the phone work.

PC baseline (`spikes/laya/baseline.py`, laya 0.5.12, CPU, 56 commands in `commands.csv`, one `choice` question over `play_mood_music` / `start_transcription` / `none`): zero-shot accuracy 0.86 Greek, 0.79 English. The encoder returns `answer_confidence` but no `route`; gating at 0.8 sends 32/56 to `auto` with 32/32 correct, and all 10 misses fall under the gate (mostly one-word or indirect commands such as "song", "notes", "βάλε κάτι να ακούσω" predicted `none`). So it works as "Laya when confident, keyword fallback otherwise", not as the only router. CPU: load 12 s from cache, ~1.6 GB RSS (fp32 in torch), median 260 ms per command. Since 0.5.0 `laya.Agent()` defaults to a 0.8B "vega" reader (too big for the phone); load the encoder by name. The package has `laya/onnx_agent.py` (`ONNXAgent`) with a NumPy input path (`laya/common.py`: `build_sequence`, `encode_text`, marker positions), which is the reference for the Kotlin port.

ONNX (`spikes/laya/export_onnx.py`, table in its README): traced export (opset 17, dynamic rows/len/k) of `DecisionModel` with laya's CPU fast paths and torch's MHA fastpath off; inputs `input_ids`, `attention_mask`, `marker_pos` (int64), `marker_mask` (bool), `qtype` (int64), outputs `logits`, `act_logits`, the layout `ONNXAgent` expects. fp32 ONNX matches torch exactly (0.82, same misses, 175 ms vs 259 ms). Dynamic int8 of MatMul/Gemm/Gather: per-channel weights break it (all answers ~uniform), per-tensor works; 7-bit weights (`reduce_range`) keep the gate clean (0.80, 20/20 correct at >= 0.8, 28/28 at >= 0.7) while 8-bit gets 0.82 but lets 2 wrong Greek answers through at 0.81/0.84, likely u8s8 saturation on this x86 CPU, so compare both on the phone's ARM CPU. int8: 308 MB file, ~650 MB RSS, 175 ms median on the PC. Graph uses only standard `ai.onnx` ops, so the full `onnxruntime-android` AAR runs it (not the reduced mobile build).

### 6. WebSocket server and protocol
Issue #6 · `feat/6-websocket-server` · **in progress** · needs #2
- [x] Ktor CIO WebSocket server, configurable port
- [x] kotlinx.serialization message types
- [x] Binary dispatch (audio vs JPEG)
- [x] Session state machine
- [x] `scripts/fake_robot` WAV sender
- [ ] Run on the target phone (no device; no emulator either, the hypervisor driver is not installed)
- [ ] PR

Notes: `server/RobotServer` (Ktor CIO, path `/`, single robot, a second one is closed with 1013) -> `RobotConnection` (socket loop, implements `RobotLink`) -> `RobotSession` (pure state machine: what a binary frame means, which messages are valid now) -> `RobotHandler`. Handler events run one at a time off the read loop, so a handler can `await robot.captureFrames(count, timeout)` while frames arrive. A handler exception sends `error`. `LoggingRobotHandler` is the placeholder: logs the command audio length and replies `idle`; #7 replaces it. Command audio is capped at 60 s. Protocol types: `server/protocol/`. Logcat tag `RobotServer`; bind failures show in the UI (`ServerState.Failed`). Tests: `.\gradlew.bat testDebugUnitTest` (session, JSON shapes, and a real server on the JVM with a Ktor client). Fake robot: `node scripts/fake_robot.mjs --help`; through adb run `adb forward tcp:8765 tcp:8765` first. Verified against the JVM server: command -> `idle`; command -> `capture_frames` -> 3 JPEGs -> `start_stream` -> `stop_requested` -> `stop_stream` + `idle`.

### 7. Command transcription
Issue #7 · `feat/7-command-transcription` · **in progress** · needs #3, #6 (branched from `feat/9-keyword-router`)
- [x] Buffer PCM between `command_start`/`command_end` (already in `RobotSession` from #6)
- [x] Recognize Greek and English (code + JVM tests; recognizer config still to confirm in #3)
- [x] Timeout/empty -> `error`
- [x] Transcript in UI
- [ ] Fake robot Greek and English WAV on the target phone (no device)
- [ ] PR

Notes: `stt/SpeechToText` (`transcribe(pcm, language)` -> alternatives, empty when nothing heard) is implemented by `stt/PcmRecognizer`: a fresh `SpeechRecognizer` per call on the main thread, PCM written to an `EXTRA_AUDIO_SOURCE` pipe in 100 ms chunks (real-time paced) plus 1.5 s trailing silence for the endpointer, format extras 16-bit / 1 ch / 16 kHz, on-device recognizer when available, else the default one; `NO_MATCH` / `SPEECH_TIMEOUT` count as empty, other errors throw `SttException`. These defaults copy the spike's; change them once #3 settles on-device vs online and pacing. `stt/CommandTranscriber` tries `el-GR` then `en-US` with a timeout of audio length + 10 s each, returns the first alternative the router understands (so English costs a second recognition), else the first transcript (the executor then sends `Unknown command`), else `error` listing each language's failure. `command/CommandHandler` replaces `LoggingRobotHandler` (moved to test sources) in `ServerService`: transcribe -> `CommandExecutor` (#9) -> tool; it also handles `stop_requested` as before until #10. Each command goes to `command/CommandLog`, shown by `ui/CommandLogCard` on the main screen (transcript, language, route, audio length, time taken). `MainActivity` now also asks for `RECORD_AUDIO`, which the recognizer needs. Tests: `CommandTranscriberTest` (language order, alternatives, timeout, errors), `CommandHandlerTest` (fake STT, real in-process MCP server). Phone check: start the server, `adb forward tcp:8765 tcp:8765`, `node scripts/fake_robot.mjs --wav greek.wav --realtime`, then the same with an English WAV; the card shows the text, Logcat tag `RobotServer` shows the route.

### 8. MCP server, song lists and playback
Issue #8 · `feat/8-mcp-server-music` · **in progress** · needs #2 (branched from `feat/6-websocket-server`)
- [x] Kotlin MCP SDK, in-process transport
- [x] `play_mood_music(mood)`
- [x] Song lists config, playback
- [x] Stub transcription tools
- [ ] Play a song on the target phone (no device; the MCP call path is tested on the JVM)
- [ ] PR

Notes: `mcp/ReachyMcpServer` registers the tools on an SDK `Server`; `mcp/McpHost` owns it plus one in-process `Client` (`client()` connects lazily), `McpHost.get(context)` is the app-wide instance the router (#9) will use. `mcp/InProcessTransport.linkedPair()` is our own channel transport on `AbstractClientTransport` (the SDK's `ChannelTransport` is in the experimental testing artifact). Tool errors come back as `CallToolResult(isError = true)`: unknown mood, empty list, playback failure; `start_transcription` / `stop_transcription` always return `isError` until #10. Song lists: `songs.json` in the app's external files dir (`/sdcard/Android/data/io.github.andreaszel.reachymobile/files/`), created empty on first use, keys `positive` / `neutral` / `negative`, each a list of file paths (relative to that folder or absolute) or URLs; it is re-read on every call. `music/MediaSongPlayer` uses `MediaPlayer`, one song at a time. Try it: `adb push song.mp3 /sdcard/Android/data/io.github.andreaszel.reachymobile/files/music/`, edit `songs.json` to `{"positive": ["music/song.mp3"]}` and push it, then the "Music test" card on the main screen calls `play_mood_music` through the MCP client. Tests: `ReachyMcpServerTest` (client -> server over the in-process transport with a fake player), `SongListFileTest`.

### 9. Keyword router (MCP client)
Issue #9 · `feat/9-keyword-router` · **in progress** · needs #7, #8 (branched from `feat/5-laya-spike`)
- [x] `Router` interface
- [x] Accent-insensitive Greek/English matching
- [x] Music and notes intents, unknown -> `error`
- [x] Unit tests
- [ ] Fake robot WAV -> tool (needs #7 to turn audio into text)
- [ ] PR

Notes: `router/Router` (`suspend route(text): Route`, `PLAY_MUSIC` / `START_NOTES` / `UNKNOWN`) so `LayaRouter` (#14) drops in. `KeywordRouter`: `TextNormalizer` lowercases, strips accents and diaeresis (NFD, drop marks), maps `ς` to `σ` and splits on non-letters; a word matches a stem it starts with (`τραγουδ`, `μουσικ`, `σημειω`, `καταγρ`/`κατεγρ`, `song`, `note`, `writ`, ...), the route with most matched words wins, a tie ("write a song") or no match is `UNKNOWN`. Scores 56/56 on `spikes/laya/commands.csv` (the set Laya got 0.86 el / 0.79 en on; the test reads that file, so new phrases there are checked too); it is a small hand-written set, so expect misses on real speech. `router/CommandExecutor` is the MCP client side: `run(robot, text)` routes, then `UNKNOWN` -> `error`, music -> mood source (defaults to `neutral` until #13) -> `play_mood_music` -> `idle`, notes -> `start_transcription` (which sends `start_stream` itself in #10, so no `idle`); a tool `isError` or exception becomes `error` with its text. Not wired into `RobotHandler` yet: #7 adds STT and calls `CommandExecutor(KeywordRouter(), McpHost.get(context)::client)` with the transcript. Tests: `KeywordRouterTest`, `CommandExecutorTest` (real in-process MCP server, fake player and robot).

### 10. Notes tools
Issue #10 · `feat/10-notes-tools` · **in progress** · needs #9 (branched from `feat/7-command-transcription`)
- [x] `start_transcription()` -> `start_stream`, timestamped Markdown file
- [x] Write recognized text
- [x] `stop_requested` -> `stop_transcription()` -> `stop_stream`, `idle`
- [x] Notes list in the app
- [ ] Fake robot notes WAV -> Markdown file on the target phone (no device)
- [ ] PR

Notes: `notes/NoteTaker` holds one session at a time. `start(language)` writes `notes/notes-<yyyy-MM-dd_HH-mm-ss>.md` (adds `-2` if that name exists) in the app's external files dir with a `# Notes <time>` heading, then sends `start_stream` to the robot attached last (`CommandHandler.onCommand` calls `attach`). Stream audio is buffered (capped at 5 min, the rest is dropped and logged). `stop()` sends `stop_stream`, transcribes the buffer once with `PcmRecognizer` (the language the command was recognized in first, then the other default languages, first non-empty result wins, timeout of audio length + 10 s each), appends the text and a `_N s of audio, el-GR_` line (or `_No speech recognized_`), then sends `idle`. If every language fails it writes `_Transcription failed: ..._` and the tool returns `isError`, so the robot gets `error`. A start while a session is still open (the robot dropped mid-notes) closes the old file with `_Interrupted_`. This is the single-session recognizer: one `SpeechRecognizer` run over the whole buffer, so its endpointer may stop at a long pause and drop later speech, and the transcript only appears after stop; #15 replaces it with continuous segments. MCP: `start_transcription` takes an optional `language` argument (`CommandExecutor.run` passes the command's language), `stop_transcription` takes none; errors (`No robot connected`, `No notes session running`) come back as `isError`. `CommandHandler.onStopRequested` -> `CommandExecutor.stopNotes` -> `stop_transcription`. UI: `ui/NotesCard` lists the files newest first, tap one to show it. Logcat tag `Notes`. Tests: `NoteTakerTest`, plus notes cases in `ReachyMcpServerTest`, `CommandExecutorTest`, `CommandHandlerTest`. Phone check: `adb forward tcp:8765 tcp:8765`, `node scripts/fake_robot.mjs --wav take_notes.wav --notes-wav note.wav --realtime --timeout 120` (`--notes-wav` streams that WAV once, then sends `stop_requested`), then `adb pull /sdcard/Android/data/io.github.andreaszel.reachymobile/files/notes/`.

### 11. Mood dataset capture
Issue #11 · `feat/11-mood-dataset-capture` · **in progress** · needs #6
- [x] Debug capture mode saving `capture_frames` JPEGs
- [x] Label + session id per capture
- [x] Pull to PC via adb (`scripts/pull_dataset.mjs`)
- [x] Images git-ignored
- [ ] Capture several sessions with the robot on the target phone (no device)
- [ ] PR

Notes: "Dataset capture mode" switch on the main screen shows `ui/DatasetCaptureCard`: session id (default `<date>_day`, edit the tag for lighting/place, normalized to `[a-z0-9_-]`), frames per capture (1–30, default 10), one button per mood label. A button calls `ServerStatus.robot` (`IdleFrameSource`, published by `RobotServer` while a robot is connected) -> `RobotConnection.captureWhileIdle`: fails with `Robot is busy` unless the session is `Idle`, sends `capture_frames {count}`, waits for `frames_done` (20 s), then always sends `idle` (also on timeout). So the robot must answer `capture_frames` while idle, not only during a music command; no new message types. `dataset/DatasetStore` drops frames that are not JPEG (`FF D8 FF`), saves `dataset/<session>/<mood>/<session>_<mood>_<yyyyMMdd-HHmmss>[-N]_<NN>.jpg` in the app's external files dir and appends `file,session,label,captured_at` rows to `dataset/captures.csv`; the card lists counts per session. Training (#12) splits by the session folder. Pull: `node scripts/pull_dataset.mjs` (`adb pull` to `training/data/dataset`, prints counts); `training/data/` and a root `/dataset/` are git-ignored. Without the robot: `adb forward tcp:8765 tcp:8765`, `node scripts/fake_robot.mjs --frames-only --jpeg face.jpg --timeout 600` keeps a fake robot connected that answers captures. Logcat tag `Dataset`. Tests: `DatasetStoreTest`, capture-while-idle cases in `RobotServerTest` (frames then `idle`, busy robot refused, timeout still sends `idle`).

### 12. Mood model training
Issue #12 · `feat/12-mood-training` · **in progress** · needs #11 (branched from `feat/11-mood-dataset-capture`)
- [x] Docs checked: HSEmotion (Apache-2.0, `.pt` is a pickled module, ONNX release used instead), MediaPipe Face Detector Tasks API
- [x] Face detection and crop
- [x] Session-based split
- [x] Baseline evaluation
- [x] Explicit fine-tune loop, last layers
- [x] Per-class F1 + confusion matrix, before vs after
- [x] Export for Android (ONNX)
- [x] `requirements.txt` + README
- [ ] Train on real captured sessions and record before/after numbers (needs #11 captures)
- [ ] PR

Notes: `training/` (own `.venv`, see `training/README.md`). Model: HSEmotion `enet_b0_8_best_afew` (timm `tf_efficientnet_b0`, 8 AffectNet classes). Its `.pt` release is a pickled module (code runs on load), so `common.convert_hsemotion` rebuilds it from the ONNX release: 81 ONNX convs map 1:1 onto timm convs, folded BatchNorm becomes an identity BN carrying the bias; matches onnxruntime to 1.7e-6, saved as a plain state dict loaded with `weights_only=True`. Baseline sums AffectNet probabilities into moods (happiness -> positive; neutral, surprise -> neutral; the other 5 -> negative). `crop_faces.py`: MediaPipe BlazeFace short range, best face with score >= 0.5, square side `max(w, h) * 1.2` centered, clipped, resized to 224; #13 must crop the same way on the phone. `train.py`: split by session folder (default last = test, previous = val, rest = train, needs 3+ sessions), 3-class head warm-started from the mean of each mood's AffectNet rows, `conv_head` + head + last `--unfreeze` stages trained, BN frozen, AdamW, class-weighted CE with label smoothing, augmentation, early stop on val macro-F1; grid over `--lrs` (default `3e-4,1e-4`; 1e-3 oscillates because HSEmotion's logits are around +-30) x `--unfreeze` (default `0,1,2`); writes `runs/<time>/report.md` (per-class F1 + confusion matrix, before vs after, test and val), `metrics.json`, `mood_b0.pt`. `export_onnx.py`: opset 17, softmax in graph, `input` `[N,3,224,224]` RGB ImageNet-normalized -> `probs` `[N,3]`, 16 MB, checked against torch, writes a `mood_b0.json` spec. Smoke-tested end to end on synthetic sessions (one public-domain face, arbitrary labels), so no real numbers yet. `training/data/`, `models/`, `runs/` are git-ignored.

### 13. Mood integration
Issue #13 · `feat/13-mood-integration` · **in progress** · needs #9, #12 (branched from `feat/4-long-transcription-spike`)
- [x] Docs checked: MediaPipe Face Detector Android guide, ONNX Runtime Java API; signatures confirmed from the 1.3.0 / 1.32.0 jars
- [x] On-device face detection + crop (same rule as `training/crop_faces.py`)
- [x] 5 frames, average probabilities
- [x] No face / low confidence -> `neutral` + log
- [x] Music flow wired and tested on the JVM (STT -> router -> frames -> mood -> `play_mood_music` -> `idle`)
- [ ] Music flow end-to-end on the target phone with a trained model (no device, no real #11 captures yet)
- [ ] PR

Notes: `mood/FrameMoodSource` is the `mood` hook of `CommandExecutor` (wired in `ServerService`): `captureFrames(5, 10 s)` -> `MoodEstimator` on `Dispatchers.Default`; any failure (timeout, model load) gives `neutral`, logged with the reason. `MoodEstimator`: each JPEG -> `FaceCropper` (a frame that fails to decode counts as no face), crops batched into one model call, probabilities averaged over frames with a face; no frames / no face / no model -> `neutral`, average top probability < 0.5 -> `neutral` ("Low confidence: positive 0.45"). `MediaPipeFaceCropper`: `tasks-vision` 1.3.0 FaceDetector, IMAGE mode, `blaze_face_short_range.tflite` in `assets/` (same file as `training/models/`, stored uncompressed), min score 0.5, best detection, `CropRule.square` (port of `square_box`, half-to-even rounding like Python's `round`, checked against Python output), scaled to 224 with bilinear filtering. PIL's `BILINEAR` antialiases on downscale and Android's does not, so far-away faces can differ slightly from training crops. `MoodInput` builds NCHW RGB ImageNet-normalized floats like `common.py`. `OnnxMoodModel`: `onnxruntime-android` 1.32.0 (same as the PC), input name read from the session. The model is not bundled: push it to `models/mood_b0.onnx` in the app's external files dir (`adb push training/runs/<run>/mood_b0.onnx /sdcard/Android/data/io.github.andreaszel.reachymobile/files/models/`); `MoodModelFile` reloads it when its size or time changes, so no restart is needed. Without it every estimate is `neutral` ("No mood model"). UI: `ui/MoodCard` shows the model path (red when missing), a "Read mood" button (5 frames via `captureWhileIdle`, robot must be idle) and the last estimates (mood, probabilities, fallback reason, faces/frames, time). Logcat tag `Mood`. Only `arm64-v8a` is packaged (Decisions). Tests: `MoodEstimatorTest`, `CropRuleTest` (crop + tensor layout), `FrameMoodSourceTest` (capture, failure, model reload), `musicFlowCapturesFramesEstimatesMoodAndPlays` in `CommandExecutorTest`. Phone check: push the model and a song list, start the server, `adb forward tcp:8765 tcp:8765`, `node scripts/fake_robot.mjs --wav suggest_song.wav --jpeg face.jpg --realtime`, then check the Mood card and the song.

### 14. Laya router
Issue #14 · `feat/14-laya-router` · **in progress** · needs #5, #9 (dropped if #5 fails) (branched from `feat/16-evaluation`)
- [x] Docs checked: laya 0.5.12 `common.build_sequence` / `ONNXAgent` (input layout, softmax, temperatures all 1.0), `tokenizer.json` (BPE, Metaspace, byte fallback)
- [x] `LayaRouter` behind `Router` (Kotlin tokenizer + sequence + ONNX Runtime)
- [x] Keyword fallback
- [x] Accuracy comparison (typed text, PC int8 probabilities)
- [ ] Load time, latency, memory and accuracy on the target phone (no device; this is also #5's open part)
- [ ] Laya vs keyword decision in Decisions (needs the phone numbers)
- [ ] PR

Notes: `router/LayaTokenizer` ports `tokenizer.json` (added tokens split first, spaces -> `▁` with one prepended per segment, split before each `▁`, BPE by merge rank on vocab ids, unknown chars -> `<0xXX>` bytes, else `<unk>`), parsed with `decodeFromStream` into a vocab map and a `(left, right) -> (rank, merged)` map. `LayaSequence.build` ports `build_head` / `build_sequence` for one `choice` question (same instructions and options as `baseline.py`; `[CLS] choice question: ... [SEP] [MASK] opt ... [SEP] text [SEP]`, 48-token option cap, head/state budgets). `OnnxLayaModel` feeds `input_ids`, `attention_mask`, `marker_pos`, `marker_mask`, `qtype=0` and softmaxes `logits[:3]`. `LayaRouter`: top option >= 0.8 -> its route (a confident `none` is `UNKNOWN`), else `KeywordRouter`; no model or a model error also falls back; the last decision is cached because `CommandTranscriber` and `CommandExecutor` route the same transcript. `LayaModelFiles` loads `models/laya-int8.onnx` + `models/laya-tokenizer.json` from the external files dir and reloads after a push, like the mood model; `LayaHost.preload` loads them when the server starts. `ServerService` now uses `LayaHost.router`; `ui/RouterCard` shows the files, load state and the last decisions (probabilities, Laya or keyword, fallback reason, ms). Logcat tag `Laya`. Push: `adb push spikes/laya/onnx/laya-int8.onnx /sdcard/Android/data/io.github.andreaszel.reachymobile/files/models/`, then the HF cache's `tokenizer/tokenizer.json` to `.../files/models/laya-tokenizer.json`. Typed-text results (`docs/evaluation.md`): held-out 0.850 (el 0.833, en 0.867) vs keyword 0.750, tuning still 1.000; int8 is answered at >= 0.8 for only 21/60 held-out commands (fp32: 40). Tests: `LayaTokenizerTest` (tiny tokenizer; ids + markers equal Python's for all 116 commands), `LayaRouterTest` (gate, fallback, cache; Kotlin fp32 ONNX vs Python fp32 within 2e-3), `layaRouterReport` in `RoutingEvaluationTest`. Reference data: `spikes/laya/golden.py` -> `app/src/test/resources/laya/golden.json`. The real-file tests skip without `spikes/laya/onnx/laya.onnx` / the HF cache. Unit tests use the desktop `onnxruntime` 1.17.3 (Android AAR excluded from the unit test classpath): 1.18+ crash in `msvcp140.dll` because `jvm.dll` loads every local JDK's bundled VC++ runtime (14.29–14.36) and ORT needs >= 14.40. 1.17.3 refuses the quantizer's unused `ai.onnx.ml` 5 opset import, so `export_onnx.py` now drops unused imports (already applied to `laya-int8.onnx`). 1.17.3's int8 kernels move probabilities by up to 0.34, so the JVM test checks the fp32 graph and the report uses the recorded 1.32 probabilities.

### 15. Streaming transcription
Issue #15 · `feat/15-streaming-transcription` · **in progress** · needs #4, #10 (branched from `feat/14-laya-router`)
- [x] Docs checked (same APIs #4 checked: `EXTRA_SEGMENTED_SESSION`, `onSegmentResults`, `onEndOfSegmentedSession`, word timing API 34+)
- [x] Continuous transcription, no lost audio (code + JVM tests; segmented first, restart with overlap when ignored)
- [x] Timestamped segments in the file
- [x] Error/restart handling
- [ ] 10+ minute session on the target phone (no device; also pick mode, overlap and catch-up speed from #4's runs)
- [ ] PR

Notes: replaces #10's record-then-transcribe-once. `stt/PcmStream` is the live buffer in stream byte positions (`append` from the socket, `PcmCursor` per recognizer session, `discardBefore` frees audio already heard, backlog capped at 5 min, over it audio is dropped and the footer says so). `stt/StreamTranscriber` (pure Kotlin) runs sessions through `StreamRecognizer` until the stream is closed and heard: it starts segmented (`StreamConfig.mode`); a plain `onResults` means the recognizer ignored segmented mode, so it switches to one session per utterance. Next start: segmented end -> where it stopped; result or quiet end -> end of speech (else end position) minus `overlapMs` (1000, since up to ~2 s can sit unread in the pipe), at least 100 ms on; failure -> just before its last segment, else the same start again after 250 ms; more than 5 failures in a row throw. Words the overlap repeats at the start of a new session are dropped (`dropRepeated`, up to 8 words, accent-insensitive). Done when the stream is closed and the session reached its end. `stt/PipeStreamRecognizer` is the Android side: `SpeechRecognizer` on the main thread, a writer thread copies the cursor into the `EXTRA_AUDIO_SOURCE` pipe (backlog at 2x real time, live audio as it arrives, 1.5 s silence after close), word timing on API 34+. `NoteTaker` starts the transcriber with `start_stream` in the command's language (no fallback to the other language any more, one recognizer stream), appends `**mm:ss** text` per segment as it arrives (time from word timing, else the start of the audio it came from), and on stop sends `stop_stream`, closes the stream, waits for the backlog (its length + 30 s), writes `_N s of audio, lang_` (or no speech), then `idle`. A failure is written to the file at once and `stop` returns it as `isError`. Logcat tag `Notes` logs sessions, errors and whether segmented mode was ignored. Tests: `PcmStreamTest`, `StreamTranscriberTest` (scripted recognizer: segmented, fallback + overlap trim, error resume, give up), `NoteTakerTest` (segments written before stop); other tests use `OneShotStreamRecognizer` over their fake `SpeechToText`. Phone check: `adb forward tcp:8765 tcp:8765`, `node scripts/fake_robot.mjs --wav take_notes.wav --notes-wav long.wav --realtime --timeout 900` with a 10+ min WAV, then `adb pull /sdcard/Android/data/io.github.andreaszel.reachymobile/files/notes/` and compare with the reference text.

### 16. Evaluation
Issue #16 · `feat/16-evaluation` · **in progress** · needs #13, #15 (branched from `feat/13-mood-integration`)
- [x] Held-out routing set `evaluation/routing.csv` (30 el + 30 en)
- [x] Routing accuracy, typed text: keyword router + Laya on PC (Greek + English)
- [x] Mood evaluation script (per frame + per command, app rule)
- [x] Latency logging per stage on the phone + robot side + summary script
- [x] `docs/evaluation.md` template with the current numbers
- [ ] Mood F1 + confusion matrix on a real test session (needs #11 captures, #12 run)
- [ ] Routing accuracy end to end, Greek + English WAVs on the target phone
- [ ] Latency on the target phone
- [x] Notes WER / lost audio tooling: coverage per notes run on the phone, PC report against a reference text (`feat/16-notes-evaluation`, branched from `feat/15-streaming-transcription`)
- [ ] Notes WER / lost audio numbers (needs #4 measurements, #15 on the phone)
- [ ] PR

Notes: Routing: `evaluation/routing.csv` is new phrasing only, 10 per label per language, with hard negatives ("delete my notes"); don't tune routers on it (new phrases go to `spikes/laya/commands.csv`). `RoutingEvaluation` (test sources, works on any `Router`, so #14 reuses it) + `RoutingEvaluationTest` writes `app/build/reports/evaluation/routing.md`; it measures, it doesn't gate. Keyword router held-out: 0.767 el, 0.733 en (1.000 on the tuning set); misses are commands with no stem and the hard negatives. Laya fp32 on PC held-out (`baseline.py --data evaluation/routing.csv`): 0.80 el, 0.80 en, gate >= 0.8 answers 40/60 with 4 wrong; it misses mostly different phrases than the keyword router. Mood: `training/evaluate.py <onnx> --sessions <test>` runs the exported ONNX per frame (argmax) and per command (crops.csv frames grouped per capture by 5, averaged, top < 0.5 or no face -> `neutral`, fallbacks counted), reusing `train.py`'s `metrics`/`table`; smoke-tested on synthetic crops only. Latency: `CommandExecutor.run` returns `CommandRun` (route, mood, route/mood/tool ms), `CommandHandler` adds STT and total and calls `onTimed` -> `evaluation/LatencyLog` appends `evaluation/latency.csv` in the external files dir (also has transcript, language, route, mood, STT error, so it doubles as the end-to-end routing log); Logcat line `Command took ...`. `fake_robot.mjs --latency-csv <file>` appends robot-side `command_end` -> first message / reply ms. `node scripts/latency_report.mjs [--robot <csv>]` pulls the log to `evaluation/results/` (git-ignored, has transcripts) and prints n/median/p90/max per stage and route. `--latency-csv` is not yet run against a live server. Tests: `RoutingEvaluationTest`, `LatencyLogTest`, timing asserts in `CommandExecutorTest` and `CommandHandlerTest`. Notes (on `feat/16-notes-evaluation`): `StreamTranscriber` records what each session heard (start to end of speech, to its end in segmented mode, a failed session only to its last result) and `StreamSummary.uncovered` lists the rest (`AudioSpan.uncovered`, same rule as #4's report). This shows a real loss case: a session that fails after end of speech with no result is skipped past (resume at end of speech minus overlap), so its audio is never heard. `NoteTaker` counts audio dropped over the backlog cap, adds `N s not heard` to the footer and calls `onFinished(NotesRun)` -> `evaluation/NotesLog` appends `evaluation/notes.csv` (also on failure, with the error). `LatencyLog` and `NotesLog` share `CsvFile`. `node scripts/notes_report.mjs --ref long.txt` pulls `notes/` + `notes.csv` to `evaluation/results/`, scores the newest notes file: WER (`scripts/lib/notes_metrics.mjs`, ports `TextNormalizer` + `WordAlignment`), coverage from the CSV row, unheard spans, longest missed reference runs with the segment time before them; prints the `docs/evaluation.md` section 4 row. `scripts/lib/csv.mjs` is the CSV parser both report scripts use. Smoke-tested on synthetic files only. Tests: `NotesLogTest`, coverage cases in `StreamTranscriberTest` / `NoteTakerTest`, `node --test scripts/lib/notes_metrics.test.mjs`.

### 19. Support Android versions below 13
Issue #19 · `feat/19-lower-min-sdk` · **todo**
- [ ] Lowest `minSdk` the stack allows (Ktor, MCP SDK, ONNX Runtime, MediaPipe, Compose, `connectedDevice` service), recorded in Decisions
- [ ] STT fallback for API < 33 that still uses the robot's audio (e.g. Vosk / whisper.cpp / online), Greek + English, recorded in Decisions
- [ ] Fallback behind `SpeechToText` / `StreamRecognizer`, picked by API level; API 33+ stays on `EXTRA_AUDIO_SOURCE`
- [ ] Other API 33+ calls gated with `SDK_INT` checks
- [ ] `assembleDebug`, `lintDebug` and tests pass
- [ ] Command, mood and notes flows on the Redmi Note 4 (Android 7.0, API 24)
- [ ] PR

Notes: `minSdk = 33` exists only because `EXTRA_AUDIO_SOURCE` (feed the robot's PCM to `SpeechRecognizer`) is API 33+. Found 2026-12-22 when the Redmi Note 4 couldn't install the app.

### 20. STT returns nothing on a real phone
Issue #20 · `fix/20-stt-results` · **in progress** (branched from `feat/16-notes-evaluation`)
- [x] `EXTRA_PARTIAL_RESULTS` in `PcmRecognizer` and `PipeStreamRecognizer`; last partial used when the final is empty or ends with `NO_MATCH` / speech timeout; segment results reset it (`RecognizedText`)
- [x] Commands and notes on the default recognizer (`onDevice = false` in `ServerService`, `McpHost`)
- [x] `RecognizedTextTest`; `testDebugUnitTest`, `assembleDebug`, `lintDebug` pass
- [x] Phone (Redmi Note 12 Pro, Android 14): `fake_robot.mjs --realtime` with a recorded "play some music" -> `Text(play some music, el-GR, PLAY_MUSIC)`, `capture_frames 5`, then `No songs listed for mood neutral` (no song list on the phone yet)
- [ ] A Greek command on the phone
- [ ] Notes on the phone with the partial fallback
- [ ] PR

Notes: found with `reachy_smarthome` on the PC SDK simulator over `adb forward tcp:8765 tcp:8765`. Before the fix, every command gave `en-US: no speech recognized`; the Speech test screen showed partials `Place some music`, then `RESULT (empty)`.
