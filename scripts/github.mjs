#!/usr/bin/env node
// Minimal GitHub issues and pull requests CLI using G_TOKEN from .env
import { readFileSync, existsSync } from "node:fs";
import { execSync } from "node:child_process";
import { resolve, dirname } from "node:path";
import { fileURLToPath } from "node:url";

const root = resolve(dirname(fileURLToPath(import.meta.url)), "..");

const readToken = () => {
    if (process.env.G_TOKEN) return process.env.G_TOKEN;
    const envPath = resolve(root, ".env");
    if (!existsSync(envPath)) throw new Error("No .env file and no G_TOKEN in environment");
    const line = readFileSync(envPath, "utf8").split(/\r?\n/).find((l) => l.startsWith("G_TOKEN="));
    if (!line) throw new Error("G_TOKEN missing from .env");
    return line.slice("G_TOKEN=".length).trim().replace(/^["']|["']$/g, "");
};

const readRepo = () => {
    const url = execSync("git remote get-url origin", { cwd: root }).toString().trim();
    const match = url.match(/github\.com[:/]([^/]+)\/(.+?)(\.git)?$/);
    if (!match) throw new Error(`Cannot parse GitHub repo from ${url}`);
    return `${match[1]}/${match[2]}`;
};

const api = async (method, path, body) => {
    const res = await fetch(`https://api.github.com/repos/${readRepo()}${path}`, { method, headers: { Authorization: `Bearer ${readToken()}`, Accept: "application/vnd.github+json", "X-GitHub-Api-Version": "2022-11-28", "User-Agent": "github-mjs" }, body: body ? JSON.stringify(body) : undefined });
    const data = res.status === 204 ? null : await res.json();
    if (!res.ok) throw new Error(`${res.status} ${data?.message ?? ""}`);
    return data;
};

const parseFlags = (args) => {
    const flags = {};
    const positional = [];
    for (let i = 0; i < args.length; i++) {
        if (args[i].startsWith("--")) {
            flags[args[i].slice(2)] = args[i + 1];
            i++;
        } else positional.push(args[i]);
    }
    return { flags, positional };
};

const bodyFrom = (flags) => flags["body-file"] ? readFileSync(resolve(flags["body-file"]), "utf8").replace(/^﻿/, "") : flags.body ?? "";

const commands = {
    "issue create": async ({ flags }) => {
        const issue = await api("POST", "/issues", { title: flags.title, body: bodyFrom(flags), labels: flags.labels ? flags.labels.split(",") : undefined });
        console.log(`#${issue.number} ${issue.html_url}`);
    },
    "issue list": async ({ flags }) => {
        const issues = await api("GET", `/issues?state=${flags.state ?? "open"}&per_page=100&direction=asc`);
        issues.filter((i) => !i.pull_request).forEach((i) => console.log(`#${i.number} [${i.state}] ${i.title}`));
    },
    "issue view": async ({ positional }) => {
        const i = await api("GET", `/issues/${positional[0]}`);
        console.log(`#${i.number} [${i.state}] ${i.title}\n${i.html_url}\n\n${i.body ?? ""}`);
    },
    "issue edit": async ({ positional, flags }) => {
        const patch = {};
        if (flags.title) patch.title = flags.title;
        if (flags.body || flags["body-file"]) patch.body = bodyFrom(flags);
        const i = await api("PATCH", `/issues/${positional[0]}`, patch);
        console.log(`#${i.number} updated ${i.html_url}`);
    },
    "issue comment": async ({ positional, flags }) => {
        const c = await api("POST", `/issues/${positional[0]}/comments`, { body: bodyFrom(flags) });
        console.log(c.html_url);
    },
    "issue close": async ({ positional, flags }) => {
        const i = await api("PATCH", `/issues/${positional[0]}`, { state: "closed", state_reason: flags.reason ?? "completed" });
        console.log(`#${i.number} closed`);
    },
    "pr create": async ({ flags }) => {
        const pr = await api("POST", "/pulls", { title: flags.title, head: flags.head, base: flags.base ?? "master", body: bodyFrom(flags) });
        console.log(`#${pr.number} ${pr.html_url}`);
    },
    "pr edit": async ({ positional, flags }) => {
        const patch = {};
        if (flags.title) patch.title = flags.title;
        if (flags.body || flags["body-file"]) patch.body = bodyFrom(flags);
        const p = await api("PATCH", `/pulls/${positional[0]}`, patch);
        console.log(`#${p.number} updated ${p.html_url}`);
    },
    "pr list": async ({ flags }) => {
        const prs = await api("GET", `/pulls?state=${flags.state ?? "open"}&per_page=100`);
        prs.forEach((p) => console.log(`#${p.number} [${p.state}] ${p.head.ref} -> ${p.base.ref} ${p.title}`));
    },
    "pr view": async ({ positional }) => {
        const p = await api("GET", `/pulls/${positional[0]}`);
        console.log(`#${p.number} [${p.state}${p.merged ? ", merged" : ""}] ${p.title}\n${p.head.ref} -> ${p.base.ref}\n${p.html_url}\n\n${p.body ?? ""}`);
    },
};

const [group, action, ...rest] = process.argv.slice(2);
const command = commands[`${group} ${action}`];

if (!command) {
    console.log("Usage: node scripts/github.mjs <issue|pr> <command> [args]\n" + Object.keys(commands).map((c) => `  ${c}`).join("\n") + "\nFlags: --title, --body, --body-file, --labels, --state, --head, --base, --reason");
    process.exit(command === undefined && group ? 1 : 0);
}

command(parseFlags(rest)).catch((err) => {
    console.error(`Error: ${err.message}`);
    process.exit(1);
});
