// No new copied Java or Python in tools/ and bench/. Run bun bench/copies.ts; --update records removed copies.
import { randomUUID } from "node:crypto";
import { readFileSync, readdirSync, renameSync, rmSync, statSync, writeFileSync } from "node:fs";
import { join, resolve } from "node:path";

// The former jscpd rules required 70 tokens and a 5-line span, counting one token past the match.
// Use 5 actual matching lines so the old boundary still catches short copies.
const MIN_TOKENS = 70;
const MIN_LINES = 5;
const MAX_LINES = 100_000;
const MAX_BYTES = 10 * 1024 * 1024;
const BASELINE = "bench/copies.json";
const IGNORED_DIRS = new Set(["tests", "stubs", "__pycache__"]);

function skipped(path: string): boolean {
  return path.split("/").some((part) => part.startsWith(".") || IGNORED_DIRS.has(part)) ||
    /(^|\/)packcheck\/(game|fingerprint)(\/|$)/.test(path);
}

export function copySource(path: string): boolean {
  // Standalone Java scripts in bench and Python tests cannot share their setup with the code under test.
  return !skipped(path) && (/^tools\/.*\.java$/.test(path) ||
    (/^(tools|bench)\/.*\.(py|pyx|pxd|pxi)$/.test(path) && !/(^|\/)test_[^/]*\.py$/.test(path)));
}

function* sources(root: string, dir: string): Generator<string> {
  for (const entry of readdirSync(join(root, dir), { withFileTypes: true }).sort((a, b) => a.name.localeCompare(b.name))) {
    const path = dir + "/" + entry.name;
    if (entry.isDirectory() && !skipped(path)) yield* sources(root, path);
    if (entry.isFile() && copySource(path)) yield path;
  }
}

type Source = { path: string; tokens: number[]; starts: number[]; ends: number[] };
type Site = { source: Source; offset: number };
type Span = { path: string; start: number; end: number };
type Pair = [Span, Span];

function tokenize(path: string, text: string, ids: Map<string, number>): Source {
  const python = !path.endsWith(".java");
  // Match strings and comments before punctuation so comment markers inside literals remain literal.
  const lex = python
    ? /\s+|#[^\n]*|"""(?:\\[^]|(?!""")[^])*"""|'''(?:\\[^]|(?!''')[^])*'''|"(?:\\[^]|[^"\\\n])*"|'(?:\\[^]|[^'\\\n])*'|[\p{L}\p{N}_$]+|[^]/gu
    : /\s+|\/\/[^\n]*|\/\*[^]*?\*\/|"""(?:\\[^]|(?!""")[^])*"""|"(?:\\[^]|[^"\\\n])*"|'(?:\\[^]|[^'\\\n])*'|[\p{L}\p{N}_$]+|[^]/gu;
  const tokens: number[] = [], starts: number[] = [], ends: number[] = [];
  let line = 1;
  for (const [value] of text.matchAll(lex)) {
    const start = line;
    for (let at = value.indexOf("\n"); at !== -1; at = value.indexOf("\n", at + 1)) line++;
    if (/\s/u.test(value[0])) continue;
    let id = ids.get(value);
    if (id === undefined) {
      id = ids.size + 1;
      ids.set(value, id);
    }
    tokens.push(id);
    starts.push(start);
    ends.push(line);
  }
  return { path, tokens, starts, ends };
}

function span({ source, offset }: Site, length: number): Span {
  return { path: source.path, start: source.starts[offset], end: source.ends[offset + length - 1] };
}

function match(a: Site, source: Source, offset: number): Pair | undefined {
  const left = a.source.tokens, right = source.tokens;
  // An earlier window on the same alignment already extended over this one.
  if (a.offset > 0 && offset > 0 && left[a.offset - 1] === right[offset - 1]) return;
  let length = 0;
  while (a.offset + length < left.length && offset + length < right.length &&
    left[a.offset + length] === right[offset + length]) length++;
  // Compare the tokens themselves even when the rolling hashes match.
  if (length < MIN_TOKENS) return;
  const first = span(a, length), second = span({ source, offset }, length);
  if (Math.max(first.end - first.start, second.end - second.start) + 1 >= MIN_LINES) return [first, second];
}

export function measure(root: string): { copiedLines: Record<string, number>; pairs: Pair[] } {
  const pythonWindows = new Map<number, Site[]>();
  const javaWindows = new Map<number, Site[]>();
  const ids = new Map<string, number>();
  const pairs: Pair[] = [];
  const lines = new Map<string, Set<number>>();
  const mul = (hash: number) => Math.imul(hash, 16777619);
  let power = 1;
  for (let i = 0; i < MIN_TOKENS; i++) power = mul(power);
  for (const path of [...sources(root, "bench"), ...sources(root, "tools")]) {
    const file = join(root, path);
    if (statSync(file).size > MAX_BYTES) continue;
    const code = readFileSync(file, "utf8").replace(/\r\n?/g, "\n");
    if (code.split("\n", MAX_LINES + 1).length > MAX_LINES) continue;
    const source = tokenize(path, code, ids);
    const { tokens } = source;
    // Java and Python use separate indexes, shared across files in their own language.
    const index = path.endsWith(".java") ? javaWindows : pythonWindows;
    let hash = 0;
    for (let end = 0; end < tokens.length; end++) {
      hash = (mul(hash) + tokens[end]) | 0;
      const offset = end - MIN_TOKENS + 1;
      if (offset < 0) continue;
      if (offset > 0) hash = (hash - Math.imul(power, tokens[offset - 1])) | 0;
      const seen = index.get(hash);
      const here = { source, offset };
      if (!seen) {
        index.set(hash, [here]);
        continue;
      }
      for (const site of seen) {
        const pair = match(site, source, offset);
        if (!pair) continue;
        pairs.push(pair);
        for (const { path, start, end } of pair) {
          let copied = lines.get(path);
          if (!copied) lines.set(path, (copied = new Set()));
          for (let line = start; line <= end; line++) copied.add(line);
        }
      }
      seen.push(here);
    }
  }
  const copiedLines = Object.fromEntries([...lines.keys()].sort().map((path) => [path, lines.get(path)!.size]));
  return { copiedLines, pairs };
}

function main(root: string, update: boolean): number {
  const file = join(root, BASELINE);
  const { copiedLines: recorded } = JSON.parse(readFileSync(file, "utf8")) as { copiedLines: Record<string, number> };
  const { copiedLines, pairs } = measure(root);
  const grew = new Set(Object.keys(copiedLines).filter((path) => copiedLines[path] > (recorded[path] ?? 0)));
  const total = (counts: Record<string, number>) => Object.values(counts).reduce((sum, count) => sum + count, 0);
  const before = total(recorded), now = total(copiedLines);
  if (grew.size) {
    const more = [...grew].reduce((sum, path) => sum + copiedLines[path] - (recorded[path] ?? 0), 0);
    console.error(more + " more copied lines than recorded. Keep the code in one place and call it from the other:");
    const newPairs = pairs.filter((pair) => pair.some((site) => grew.has(site.path)));
    const where = (site: Span) => site.path + ":" + site.start + "-" + site.end;
    for (const [a, b] of newPairs.slice(0, 30)) console.error("  " + where(a) + " is " + where(b));
    if (newPairs.length > 30) console.error("  and " + (newPairs.length - 30) + " more pairs");
    return 1;
  }
  if (before > now) {
    if (!update) {
      console.error((before - now) + " copied lines are gone: run bun bench/copies.ts --update and commit bench/copies.json");
      return 1;
    }
    // Readers see the complete old or new baseline, including when two checks run at once.
    const temp = file + "." + randomUUID() + ".tmp";
    try {
      writeFileSync(temp, JSON.stringify({
        about: "Copied lines per file from bun bench/copies.ts; --update records removed copies.",
        copiedLines,
      }, null, 1) + "\n", { flag: "wx" });
      renameSync(temp, file);
    } finally {
      rmSync(temp, { force: true });
    }
    console.log("recorded " + now + " copied lines in " + Object.keys(copiedLines).length + " files (was " + before + ")");
  } else {
    console.log("ok: no file has more copied lines than recorded (" + now + " lines in " + Object.keys(copiedLines).length + " files)");
  }
  return 0;
}

if (import.meta.main) {
  const args = process.argv.slice(2);
  if (args.length && (args.length !== 1 || args[0] !== "--update")) {
    console.error("Usage: bun bench/copies.ts [--update]");
    process.exit(2);
  }
  process.exit(main(resolve(import.meta.dir, ".."), args.includes("--update")));
}
