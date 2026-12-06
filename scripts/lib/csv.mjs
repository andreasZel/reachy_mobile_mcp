// RFC 4180 CSV with a header row -> objects keyed by column name
export const parseCsv = (text) => {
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
