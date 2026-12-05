#!/usr/bin/env node
// Pulls the phone's mood dataset with adb and prints counts per session and label
import { execFileSync } from "node:child_process";
import { existsSync, readdirSync, statSync } from "node:fs";
import { join } from "node:path";
import { parseArgs } from "node:util";

const REMOTE = "/sdcard/Android/data/io.github.andreaszel.reachymobile/files/dataset";
const LABELS = ["positive", "neutral", "negative"];

const usage = `Usage: node scripts/pull_dataset.mjs [--out training/data] [--serial <device>]

Copies ${REMOTE} to <out>/dataset (git-ignored) and prints counts per session.`;

const { values: args } = parseArgs({ options: { out: { type: "string", default: "training/data" }, serial: { type: "string" }, help: { type: "boolean", short: "h", default: false } } });

if (args.help) {
    console.log(usage);
    process.exit(0);
}

const adb = [...(args.serial ? ["-s", args.serial] : []), "pull", REMOTE, args.out];
try {
    execFileSync("adb", adb, { stdio: "inherit" });
} catch (error) {
    console.error(`adb pull failed: ${error.message}`);
    process.exit(1);
}

const root = join(args.out, "dataset");
if (!existsSync(root)) {
    console.error(`${root} not found after pull`);
    process.exit(1);
}
const count = (dir) => existsSync(dir) ? readdirSync(dir).filter((name) => name.endsWith(".jpg")).length : 0;
const sessions = readdirSync(root).filter((name) => statSync(join(root, name)).isDirectory()).sort();
const totals = Object.fromEntries(LABELS.map((label) => [label, 0]));
for (const session of sessions) {
    const counts = LABELS.map((label) => {
        const n = count(join(root, session, label));
        totals[label] += n;
        return `${label} ${n}`;
    });
    console.log(`${session}: ${counts.join(" · ")}`);
}
console.log(`${sessions.length} sessions, ${LABELS.map((label) => `${label} ${totals[label]}`).join(" · ")}`);
