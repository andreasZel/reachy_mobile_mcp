#!/usr/bin/env node
// Fake Reachy client for the phone's WebSocket server (Node 22+, no dependencies)
import { appendFileSync, existsSync, readFileSync } from "node:fs";
import { parseArgs } from "node:util";

const SAMPLE_RATE = 16000;
const BYTES_PER_MS = SAMPLE_RATE * 2 / 1000;

const usage = `Usage: node scripts/fake_robot.mjs [options]

  --url <ws://host:port>   phone address (default ws://127.0.0.1:8765)
  --wav <file>             command audio, 16 kHz mono 16-bit PCM WAV (default: 2 s 440 Hz tone)
  --notes-wav <file>       audio streamed once after start_stream, then stop_requested
                           (default: the command audio, repeated until --stop-after)
  --jpeg <file>            JPEG sent for each frame on capture_frames
  --frames-only            send no command, stay connected answering capture_frames
                           (for the app's dataset capture), exit 0 on --timeout
  --chunk-ms <n>           audio chunk length (default 100)
  --realtime               pace audio chunks in real time
  --stop-after <s>         send stop_requested after streaming for s seconds (default 5, without --notes-wav)
  --timeout <s>            give up after s seconds (default 60)
  --latency-csv <file>     append wav, reply and ms from command_end to the first
                           phone message and to the reply (idle, error or start_stream)

Sends the WAV as a command, answers capture_frames and start_stream, exits 0 on idle.
Through adb: adb forward tcp:8765 tcp:8765, then --url ws://127.0.0.1:8765`;

const { values: args } = parseArgs({ options: { url: { type: "string", default: "ws://127.0.0.1:8765" }, wav: { type: "string" }, "notes-wav": { type: "string" }, jpeg: { type: "string" }, "frames-only": { type: "boolean", default: false }, "chunk-ms": { type: "string", default: "100" }, realtime: { type: "boolean", default: false }, "stop-after": { type: "string", default: "5" }, timeout: { type: "string", default: "60" }, "latency-csv": { type: "string" }, help: { type: "boolean", short: "h", default: false } } });

if (args.help) {
    console.log(usage);
    process.exit(0);
}

const readWavPcm = (path) => {
    const bytes = readFileSync(path);
    if (bytes.toString("ascii", 0, 4) !== "RIFF" || bytes.toString("ascii", 8, 12) !== "WAVE") throw new Error(`${path} is not a RIFF/WAVE file`);
    let format = null;
    let data = null;
    for (let pos = 12; pos + 8 <= bytes.length;) {
        const id = bytes.toString("ascii", pos, pos + 4);
        const size = Math.min(bytes.readUInt32LE(pos + 4), bytes.length - pos - 8);
        const body = pos + 8;
        if (id === "fmt ") format = { tag: bytes.readUInt16LE(body), channels: bytes.readUInt16LE(body + 2), rate: bytes.readUInt32LE(body + 4), bits: bytes.readUInt16LE(body + 14) };
        if (id === "data") data = bytes.subarray(body, body + size);
        pos = body + size + (size & 1);
    }
    if (!format || !data) throw new Error(`${path} has no fmt or data chunk`);
    if (format.channels !== 1 || format.rate !== SAMPLE_RATE || format.bits !== 16) throw new Error(`${path} is ${format.rate} Hz, ${format.channels} ch, ${format.bits} bit; convert it: ffmpeg -i in.wav -ar 16000 -ac 1 -sample_fmt s16 out.wav`);
    return data;
};

const tone = (ms) => {
    const samples = ms * SAMPLE_RATE / 1000;
    const pcm = Buffer.alloc(samples * 2);
    for (let i = 0; i < samples; i++) pcm.writeInt16LE(Math.round(Math.sin(2 * Math.PI * 440 * i / SAMPLE_RATE) * 8000), i * 2);
    return pcm;
};

const log = (message) => console.log(`[${new Date().toISOString().slice(11, 23)}] ${message}`);
const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

const pcm = args.wav ? readWavPcm(args.wav) : tone(2000);
const notesPcm = args["notes-wav"] ? readWavPcm(args["notes-wav"]) : null;
const jpeg = args.jpeg ? readFileSync(args.jpeg) : null;
const chunkBytes = Number(args["chunk-ms"]) * BYTES_PER_MS;
const chunkMs = Number(args["chunk-ms"]);
let streaming = false;
let commandEndAt = null;
let firstMessageMs = null;

const sendJson = (message) => {
    log(`-> ${JSON.stringify(message)}`);
    ws.send(JSON.stringify(message));
};

const sendAudio = async (audio, keepGoing) => {
    let chunks = 0;
    for (let pos = 0; pos < audio.length && keepGoing(); pos += chunkBytes) {
        ws.send(audio.subarray(pos, pos + chunkBytes));
        chunks++;
        if (args.realtime) await sleep(chunkMs);
    }
    return chunks;
};

const sendCommand = async () => {
    sendJson({ type: "command_start" });
    const chunks = await sendAudio(pcm, () => true);
    log(`-> ${chunks} audio chunks, ${pcm.length} bytes, ${Math.round(pcm.length / BYTES_PER_MS)} ms`);
    sendJson({ type: "command_end" });
    commandEndAt = performance.now();
};

// Robot-side latency: STT, routing and mood as seen over the socket
const recordReply = (type) => {
    const ms = Math.round(performance.now() - commandEndAt);
    log(`command_end -> ${type}: ${ms} ms (first phone message after ${firstMessageMs} ms)`);
    if (!args["latency-csv"]) return;
    if (!existsSync(args["latency-csv"])) appendFileSync(args["latency-csv"], "wav,reply,first_message_ms,reply_ms\n");
    appendFileSync(args["latency-csv"], `"${(args.wav ?? "tone").replaceAll("\"", "\"\"")}",${type},${firstMessageMs},${ms}\n`);
    commandEndAt = null;
};

const sendFrames = (count) => {
    if (!jpeg) log("No --jpeg given, sending frames_done with no frames");
    for (let i = 0; jpeg && i < count; i++) ws.send(jpeg);
    if (jpeg) log(`-> ${count} JPEG frames, ${jpeg.length} bytes each`);
    sendJson({ type: "frames_done" });
};

const stream = async () => {
    streaming = true;
    if (notesPcm) {
        const chunks = await sendAudio(notesPcm, () => streaming);
        log(`-> ${chunks} notes audio chunks, ${Math.round(notesPcm.length / BYTES_PER_MS)} ms`);
        if (streaming) sendJson({ type: "stop_requested" });
        return;
    }
    const stopAt = Date.now() + Number(args["stop-after"]) * 1000;
    let stopSent = false;
    while (streaming) {
        await sendAudio(pcm, () => streaming && Date.now() < stopAt);
        await sleep(chunkMs);
        if (!stopSent && Date.now() >= stopAt) {
            stopSent = true;
            sendJson({ type: "stop_requested" });
        }
    }
};

const ws = new WebSocket(args.url);
ws.binaryType = "arraybuffer";

const timer = setTimeout(() => {
    log(`Timed out after ${args.timeout} s`);
    process.exit(args["frames-only"] ? 0 : 2);
}, Number(args.timeout) * 1000);

ws.addEventListener("open", () => {
    log(`Connected to ${args.url}`);
    if (!args["frames-only"]) sendCommand();
});

ws.addEventListener("message", (event) => {
    if (typeof event.data !== "string") return log(`<- unexpected binary message, ${event.data.byteLength} bytes`);
    log(`<- ${event.data}`);
    const message = JSON.parse(event.data);
    if (commandEndAt !== null && firstMessageMs === null) firstMessageMs = Math.round(performance.now() - commandEndAt);
    if (commandEndAt !== null && ["idle", "error", "start_stream"].includes(message.type)) recordReply(message.type);
    if (message.type === "capture_frames") sendFrames(message.count);
    if (message.type === "start_stream") stream();
    if (message.type === "stop_stream") streaming = false;
    if ((message.type === "idle" || message.type === "error") && !args["frames-only"]) {
        streaming = false;
        clearTimeout(timer);
        ws.close();
        process.exitCode = message.type === "idle" ? 0 : 1;
    }
});

ws.addEventListener("close", (event) => {
    log(`Closed (${event.code}${event.reason ? `: ${event.reason}` : ""})`);
    clearTimeout(timer);
    if (process.exitCode === undefined) process.exitCode = 1;
});

ws.addEventListener("error", (event) => {
    log(`Socket error: ${event.message ?? "connection failed"}`);
});
