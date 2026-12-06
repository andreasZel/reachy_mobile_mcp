import assert from "node:assert/strict";
import { test } from "node:test";
import { align, clock, clockMs, hypothesisWords, parseNotes, tokens } from "./notes_metrics.mjs";

test("tokens match the app's TextNormalizer", () => {
    assert.deepEqual(tokens("Αγόρασε ΓΑΛΑ, και αϋπνία!"), ["αγορασε", "γαλα", "και", "αυπνια"]);
    assert.deepEqual(tokens("Buy milk -- 2 eggs"), ["buy", "milk", "2", "eggs"]);
});

test("clock round trip", () => {
    assert.equal(clockMs("01:05"), 65_000);
    assert.equal(clockMs("1:00:05"), 3_605_000);
    assert.equal(clock(65_400), "01:05");
    assert.equal(clock(3_605_000), "1:00:05");
});

test("parses segments and status lines", () => {
    const notes = parseNotes("# Notes 2026-12-06 10:00:00\r\n\r\n**00:00** Buy milk\r\n\r\n**01:02** and eggs\r\n\r\n_62 s of audio, en-US, 1.0 s not heard_\r\n");
    assert.deepEqual(notes.segments, [{ ms: 0, text: "Buy milk" }, { ms: 62_000, text: "and eggs" }]);
    assert.deepEqual(notes.status, ["62 s of audio, en-US, 1.0 s not heard"]);
});

test("alignment counts like WordAlignment and places missed runs", () => {
    const reference = tokens("buy milk and eggs then call the bank about the card");
    const hypothesis = hypothesisWords([{ ms: 0, text: "buy milk and eggs" }, { ms: 30_000, text: "about the card please" }]);
    const result = align(reference, hypothesis);
    assert.equal(result.referenceWords, 11);
    assert.equal(result.hits, 7);
    assert.equal(result.substitutions, 0);
    assert.equal(result.deletions, 4);
    assert.equal(result.insertions, 1);
    assert.equal(result.wer, 5 / 11);
    assert.deepEqual(result.missedRuns, [{ words: ["then", "call", "the", "bank"], afterMs: 0 }]);
});

test("empty reference has no error rate", () => {
    assert.equal(align([], hypothesisWords([{ ms: 0, text: "hello" }])).wer, 0);
});
