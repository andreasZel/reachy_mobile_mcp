#!/usr/bin/env node
// Scores a notes file from the phone against a reference text: WER, missed words, unheard audio
import { execFileSync } from "node:child_process";
import { existsSync, mkdirSync, readdirSync, readFileSync } from "node:fs";
import { basename, join } from "node:path";
import { parseArgs } from "node:util";
import { parseCsv } from "./lib/csv.mjs";
import { align, clock, hypothesisWords, parseNotes, tokens } from "./lib/notes_metrics.mjs";

const REMOTE = "/sdcard/Android/data/io.github.andreaszel.reachymobile/files";

const usage = `Usage: node scripts/notes_report.mjs --ref <reference.txt> [--notes <file.md>] [--out evaluation/results] [--no-pull] [--serial <device>] [--runs 10]

Pulls ${REMOTE}/notes/ and evaluation/notes.csv into --out with adb
(skip with --no-pull), then compares --notes (default: the newest pulled notes
file) with the reference text (UTF-8, what was said in the streamed WAV).
Prints the docs/evaluation.md section 4 row, the run's coverage from notes.csv,
unheard audio spans and the longest runs of reference words missing from the notes.`;

const { values: args } = parseArgs({ options: { ref: { type: "string" }, notes: { type: "string" }, out: { type: "string", default: "evaluation/results" }, "no-pull": { type: "boolean", default: false }, serial: { type: "string" }, runs: { type: "string", default: "10" }, help: { type: "boolean", short: "h", default: false } } });

if (args.help || !args.ref) {
    console.log(usage);
    process.exit(args.help ? 0 : 1);
}

const fail = (message) => {
    console.error(message);
    process.exit(1);
};

const notesDir = join(args.out, "notes");
const logFile = join(args.out, "notes.csv");

if (!args["no-pull"]) {
    mkdirSync(args.out, { recursive: true });
    const adb = (...rest) => execFileSync("adb", [...(args.serial ? ["-s", args.serial] : []), ...rest], { stdio: "inherit" });
    try {
        adb("pull", `${REMOTE}/notes`, args.out);
    } catch (error) {
        fail(`adb pull of the notes failed: ${error.message}`);
    }
    try {
        adb("pull", `${REMOTE}/evaluation/notes.csv`, logFile);
    } catch {
        console.error("No evaluation/notes.csv on the phone yet, coverage will be missing");
    }
}

const newest = () => existsSync(notesDir) ? readdirSync(notesDir).filter((f) => f.endsWith(".md")).sort().at(-1) : undefined;
const notesFile = args.notes ?? (newest() ? join(notesDir, newest()) : fail(`No notes files in ${notesDir}`));
if (!existsSync(notesFile)) fail(`${notesFile} not found`);
if (!existsSync(args.ref)) fail(`${args.ref} not found`);

const notes = parseNotes(readFileSync(notesFile, "utf8"));
const result = align(tokens(readFileSync(args.ref, "utf8").replace(/^﻿/, "")), hypothesisWords(notes.segments));
const run = existsSync(logFile) ? parseCsv(readFileSync(logFile, "utf8")).findLast((r) => r.file === basename(notesFile)) : undefined;

const seconds = (ms) => `${(Number(ms) / 1000).toFixed(1)} s`;
const gaps = run?.gaps ? run.gaps.split(" ").map((g) => g.split("+")) : [];
const longest = gaps.reduce((best, g) => (best && Number(best[1]) >= Number(g[1]) ? best : g), undefined);
const audio = run?.audio_ms ? clock(Number(run.audio_ms)) : "-";
const uncovered = run?.uncovered_ms ? `${seconds(run.uncovered_ms)} in ${run.uncovered_spans} spans` : "-";
const gap = run?.longest_gap_ms ? (longest ? `${seconds(run.longest_gap_ms)} at ${longest[0]}` : seconds(run.longest_gap_ms)) : "-";

const out = [
    `## Notes: ${basename(notesFile)} vs ${basename(args.ref)}`,
    "",
    "| Approach | Audio | WER | Uncovered audio | Longest gap |",
    "|---|---|---|---|---|",
    `| Streaming (#15) | ${audio} | ${result.wer.toFixed(3)} | ${uncovered} | ${gap} |`,
    "",
    `Words: ${result.referenceWords} reference, ${result.hits} hits, ${result.substitutions} substituted, ${result.deletions} deleted, ${result.insertions} inserted; ${notes.segments.length} segments.`,
];
if (run) out.push(`Run: ${run.language}, mode ${run.mode}${run.segmented_fell_back === "true" ? " (ignored, restarted per utterance)" : ""}, overlap ${run.overlap_ms} ms, ${run.sessions || "-"} sessions, ${run.errors || "-"} errors, ${run.dropped_ms} ms dropped over the backlog cap${run.error ? `, failed: ${run.error}` : ""}.`);
else out.push(`No row for ${basename(notesFile)} in ${logFile}, so no coverage (notes made before coverage logging, or notes.csv not pulled).`);
out.push(...notes.status.map((s) => `Status: ${s}`), "", "### Unheard audio", "");
out.push(...(gaps.length ? gaps.map(([at, ms]) => `- ${at}, ${ms} ms`) : [run ? "None" : "-"]));
out.push("", "### Longest missed runs (reference words not in the notes)", "");
const runs = result.missedRuns.slice(0, Number(args.runs));
out.push(...(runs.length ? runs.map((r) => `- after ${clock(r.afterMs)}, ${r.words.length} words: ${r.words.join(" ")}`) : ["None"]));
console.log(out.join("\n"));
