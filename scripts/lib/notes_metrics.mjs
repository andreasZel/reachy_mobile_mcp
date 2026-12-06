// Notes file parsing and word error rate, same rules as the app's TextNormalizer and WordAlignment

export const tokens = (text) => text.toLowerCase().normalize("NFD").replace(/\p{M}+/gu, "").replaceAll("ς", "σ").split(/[^\p{L}\p{N}]+/u).filter(Boolean);

export const clockMs = (clock) => clock.split(":").map(Number).reduce((total, part) => total * 60 + part, 0) * 1000;

export const clock = (ms) => {
    const s = Math.floor(ms / 1000);
    const pad = (n) => String(n).padStart(2, "0");
    return s >= 3600 ? `${Math.floor(s / 3600)}:${pad(Math.floor(s / 60) % 60)}:${pad(s % 60)}` : `${pad(Math.floor(s / 60))}:${pad(s % 60)}`;
};

// Segments are "**mm:ss** text" lines; "_..._" lines are the app's status lines
export const parseNotes = (markdown) => {
    const segments = [];
    const status = [];
    for (const line of markdown.split(/\r?\n/)) {
        const segment = line.match(/^\*\*(\d+(?::\d\d){1,2})\*\* (.*)$/);
        if (segment) segments.push({ ms: clockMs(segment[1]), text: segment[2] });
        else if (/^_.*_$/.test(line)) status.push(line.slice(1, -1));
    }
    return { segments, status };
};

// hypothesis: [{ word, ms }]; missed runs carry the time of the last word heard before them
export const align = (reference, hypothesis) => {
    const rows = reference.length + 1;
    const cols = hypothesis.length + 1;
    const cost = Array.from({ length: rows }, (_, i) => Int32Array.from({ length: cols }, (_, j) => (i === 0 ? j : j === 0 ? i : 0)));
    for (let i = 1; i < rows; i++) for (let j = 1; j < cols; j++) {
        const diagonal = cost[i - 1][j - 1] + (reference[i - 1] === hypothesis[j - 1].word ? 0 : 1);
        cost[i][j] = Math.min(diagonal, cost[i - 1][j] + 1, cost[i][j - 1] + 1);
    }
    let hits = 0, substitutions = 0, deletions = 0, insertions = 0;
    const runs = [];
    let run = null;
    const closeRun = () => {
        if (run) runs.push(run);
        run = null;
    };
    let i = reference.length;
    let j = hypothesis.length;
    while (i > 0 || j > 0) {
        const match = i > 0 && j > 0 && reference[i - 1] === hypothesis[j - 1].word;
        if (i > 0 && j > 0 && cost[i][j] === cost[i - 1][j - 1] + (match ? 0 : 1)) {
            match ? hits++ : substitutions++;
            closeRun();
            i--, j--;
        } else if (i > 0 && cost[i][j] === cost[i - 1][j] + 1) {
            deletions++;
            run ??= { words: [], afterMs: j > 0 ? hypothesis[j - 1].ms : 0 };
            run.words.unshift(reference[i - 1]);
            i--;
        } else {
            insertions++;
            j--;
        }
    }
    closeRun();
    const errors = substitutions + deletions + insertions;
    return { referenceWords: reference.length, hits, substitutions, deletions, insertions, wer: reference.length ? errors / reference.length : 0, missedRuns: runs.sort((a, b) => b.words.length - a.words.length) };
};

export const hypothesisWords = (segments) => segments.flatMap((s) => tokens(s.text).map((word) => ({ word, ms: s.ms })));
