# Handoff: phone app (Android, MCP server)

## Project
Affective computing class project. The user touches a Reachy Mini antenna and speaks. The robot sends audio to this app, which either plays a song matching the mood on the user's face, or transcribes notes. The robot code is a separate repo.

## This repo does
1. WebSocket server for the robot
2. Speech-to-text with Android's built-in recognizer, fed with the robot's audio (not the phone mic)
3. Laya router: text -> tool (the router is the MCP client)
4. MCP server with the tools
5. Face mood model and `training/` scripts
6. Song lists and playback

## MCP tools
- `play_mood_music(mood: "positive" | "neutral" | "negative")`: play a random song from that mood's list
- `start_transcription()`: send `start_stream`, write a timestamped Markdown file
- `stop_transcription()`: send `stop_stream`, close the file, send `idle`

## Flows
**Music** ("πρότεινέ μου ένα τραγούδι" / "suggest a song"): STT -> router -> `capture_frames {count: 5}` -> face crop -> mood model, average probabilities -> `play_mood_music(mood)` -> `idle`.
No face or low confidence: use `neutral` and log it.

**Notes** ("κράτα σημειώσεις" / "take notes"): STT -> router -> `start_transcription()`. On `stop_requested` -> `stop_transcription()`.

Unknown command: send `error`.

## Mood model
- Small pretrained facial expression model, fine-tune the last layers
- Classes: positive, neutral, negative
- Own photos from Reachy's camera, several days and lighting conditions
- Split by session, never by random frame
- Per-class F1 and confusion matrix, before vs after fine-tuning
- Explicit training and tuning loop, no heavy wrappers
- Keep face images out of git

## Verify first (unconfirmed)
1. `SpeechRecognizer` with `EXTRA_AUDIO_SOURCE` (API 33+) transcribes recorded Greek audio on the target phone
2. Long transcription works (segmented session, or restarts with buffering); the API is not intended for continuous use
3. Laya's multilingual model and tokenizer run on Android. Fallback: accent-insensitive keyword matching behind the same router interface

## Build order
1. The three checks above
2. WebSocket server and command transcription (test with a script that sends a WAV file)
3. Tools and keyword router, then Laya
4. Mood data, training, export, integration
5. Streaming transcription
6. Evaluation: mood F1, routing accuracy (Greek and English), latency

## Working preferences
Prefer minimal, targeted changes. Check current docs before using any API named here.

## Robot <-> phone protocol (shared: keep identical in both repos)
- One WebSocket. Phone is the server, robot is the client; address and port are configurable
- Text messages are JSON `{"type": "...", ...}`; binary messages are audio or JPEG
- A binary message is audio after `command_start` or `start_stream`, and a JPEG after `capture_frames`
- Audio: 16 kHz, mono, 16-bit little-endian PCM

| Direction | Type | Meaning |
|---|---|---|
| Robot -> phone | `command_start` | command audio follows |
| Robot -> phone | `command_end` | command finished (silence) |
| Robot -> phone | `frames_done` | all requested frames sent |
| Robot -> phone | `stop_requested` | antenna touched during notes |
| Phone -> robot | `capture_frames` `{count}` | send JPEG frames |
| Phone -> robot | `start_stream` | stream audio until `stop_stream` |
| Phone -> robot | `stop_stream` | stop streaming |
| Phone -> robot | `error` `{message}` | show failure, return to idle |
| Phone -> robot | `idle` | request finished |
