#!/usr/bin/env node
// Summarizes the phone's per-command latency log as Markdown tables
import { execFileSync } from "node:child_process";
import { existsSync, mkdirSync, readFileSync } from "node:fs";
import { dirname } from "node:path";
import { parseArgs } from "node:util";

const REMOTE = "/sdcard/Android/data/io.github.andreaszel.reachymobile/files/evaluation/latency.csv";
const STAGES = ["stt_ms", "route_ms", "mood_ms", "tool_ms", "total_ms"];

const usage = `Usage: node scripts/latency_report.mjs [--file evaluation/results/latency.csv] [--no-pull] [--robot <csv>] [--serial <device>]

Pulls ${REMOTE} to --file with adb (skip with --no-pull), then prints n, median,
p90 and max per stage, per route and overall. --robot adds the fake robot's
--latency-csv (command_end -> reply as seen over the socket).`;

const { values: args } = parseArgs({ options: { file: { type: "string", default: "evaluation/results/latency.csv" }, "no-pull": { type: "boolean", default: false }, robot: { type: "string" }, serial: { type: "string" }, help: { type: "boolean", short: "h", default: false } } });

if (args.help) {
    console.log(usage);
    process.exit(0);
}

const parseCsv = (text) => {
    const rows = [];
    let row = [];
    let field = "";
    let quoted = false;
    for (let i = 0; i < text.length; i++) {
        const c = text[i];
        if (quoted && c === "\"" && text[i + 1] === "\"") field += text[++i];
        else if (c === "\"") quoted = !quoted;
        else if (!quoted && c === ",") row.push(field), field = "";
        else if (!quoted && (c === "\n" || c === "\r")) {
            if (c === "\r" && text[i + 1] === "\n") i++;
            row.push(field), rows.push(row), row = [], field = "";
        } else field += c;
    }
    if (field || row.length) row.push(field), rows.push(row);
    const [header, ...body] = rows.filter((r) => r.some((v) => v !== ""));
    return body.map((r) => Object.fromEntries(header.map((name, i) => [name, r[i] ?? ""])));
};

const percentile = (sorted, p) => sorted[Math.min(sorted.length - 1, Math.ceil(p * sorted.length) - 1)];

const stats = (values) => {
    const sorted = values.filter((v) => v !== "").map(Number).sort((a, b) => a - b);
    if (!sorted.length) return "- | - | - | -";
    const mid = sorted.length / 2;
    const median = sorted.length % 2 ? sorted[Math.floor(mid)] : Math.round((sorted[mid - 1] + sorted[mid]) / 2);
    return `${sorted.length} | ${median} | ${percentile(sorted, 0.9)} | ${sorted.at(-1)}`;
};

const table = (title, rows, columns) => [`### ${title}`, "", "| stage | n | median ms | p90 ms | max ms |", "|---|---|---|---|---|", ...columns.map((c) => `| ${c} | ${stats(rows.map((r) => r[c]))} |`), ""].join("\n");

if (!args["no-pull"]) {
    mkdirSync(dirname(args.file), { recursive: true });
    try {
        execFileSync("adb", [...(args.serial ? ["-s", args.serial] : []), "pull", REMOTE, args.file], { stdio: "inherit" });
    } catch (error) {
        console.error(`adb pull failed: ${error.message}`);
        process.exit(1);
    }
}
if (!existsSync(args.file)) {
    console.error(`${args.file} not found`);
    process.exit(1);
}

const rows = parseCsv(readFileSync(args.file, "utf8"));
const out = [`## Latency (${rows.length} commands, ${args.file})`, "", table("All commands", rows, STAGES)];
for (const route of [...new Set(rows.map((r) => r.route || "STT failed"))].sort()) {
    out.push(table(route, rows.filter((r) => (r.route || "STT failed") === route), STAGES));
}
if (args.robot) {
    const robot = parseCsv(readFileSync(args.robot, "utf8"));
    out.push(table(`Robot side (${robot.length} commands, ${args.robot})`, robot, ["first_message_ms", "reply_ms"]));
}
console.log(out.join("\n"));
