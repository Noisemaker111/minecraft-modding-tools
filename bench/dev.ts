// Source checkout dev CLI suite: mmt dev runs tests, copy checks, port A/B and inspection, startup proofs, the scoreboard, cloud sweeps, and rule tests.
import { copyFileSync, existsSync, mkdirSync, mkdtempSync, rmSync } from "node:fs";
import { dirname, join, resolve } from "node:path";

const ROOT = resolve(import.meta.dir, "..");
const PYTHON = process.env.PYTHON ?? (process.platform === "win32" ? "python" : "python3");
const BUN = process.execPath;
const PAIR = "fabric:1.21.1:1.21.2";

const aliases = {
  oracle: {},
  test: { "-a": "--all", "-o": "--only", "-b": "--base", "-l": "--list" },
  copies: { "--record": "--update" },
  ab: { "-p": "--pairs", "-b": "--base", "-r": "--base-receipt", "-s": "--save-base", "-a": "--affected", "-m": "--mods", "-t": "--type", "-j": "--json" },
  inspect: { "-p": "--pair", "-c": "--bytecode", "-k": "--blocker", "-j": "--json" },
  start: { "-p": "--pair", "-m": "--mods", "-o": "--out", "-j": "--json" },
  board: { "-p": "--pair", "-n": "--top", "-j": "--json" },
  perf: { "-c": "--cmd", "-l": "--list", "-j": "--json" },
  cloud: {},
  rules: {},
  releases: {},
};
type Action = keyof typeof aliases;

const HELP = `Usage: mmt dev <action> [options]

Repo checks
  mmt dev oracle --help              Run shared Minecraft comparisons and replays
  mmt dev test -o bun-tests,copies   Run checks for changed files or selected suites
      -a/--all  -o/--only SUITES  -b/--base REF  -l/--list
  mmt dev copies [--record]          Check for copied code or record removed copies
  mmt dev rules --only RULE_ID       Exercise port rules against pinned source
  mmt dev releases [--check]         Add Minecraft releases newer than the change index

Porting
  mmt dev ab -b origin/main -p ${PAIR}
      -p/--pairs LIST  -b/--base REF  -r/--base-receipt PATH  -s/--save-base DIR
      -a/--affected  -m/--mods SLUGS  -t/--type TEXT  -j/--json
  mmt dev inspect member Owner.send -p ${PAIR}
      class|member|receipt  -p/--pair PAIR  -c/--bytecode  -k/--blocker TEXT  -j/--json
  mmt dev start -p ${PAIR} -m chat-heads
      -p/--pair PAIR  -m/--mods SLUGS  -o/--out FILE  -j/--json

Coverage and sweeps
  mmt dev board -n 5                Show the most blocked hops from main's scoreboard
      -p/--pair PAIR  -n/--top N  -j/--json
  mmt dev perf [-c NAME] [-l] [-j]  Show latest stage timings and diff vs previous run
  mmt dev cloud ports -f cases=ID   Run exposure|packs|ports|convert|load on GitHub

Use mmt dev <action> --help for more options. PAIR is LOADER:FROM:TO.`;

class UsageError extends Error {}

function valueFor(option: string, value: string | undefined): string {
  if (!value || value.startsWith("-")) throw new UsageError(`${option} needs a value.`);
  return value;
}

function pairParts(pair: string): [string, string, string] {
  const parts = pair.split(":");
  if (parts.length !== 3 || parts.some((part) => !part || /\s/.test(part))) {
    throw new UsageError(`Expected LOADER:FROM:TO for --pair, for example ${PAIR}.`);
  }
  return [parts[0], parts[1], parts[2]];
}

export function translate(action: Action, args: string[]): string[] {
  const flags: Record<string, string> = aliases[action];
  const translated: string[] = [];
  for (let i = 0; i < args.length; i++) {
    const token = args[i];
    if (token === "--") return [...translated, ...args.slice(i)];
    const flag = Object.hasOwn(flags, token) ? flags[token] : token;
    if ((action === "inspect" || action === "start") && (flag === "--pair" || flag.startsWith("--pair="))) {
      const pair = flag === "--pair" ? valueFor(flag, args[++i]) : flag.slice("--pair=".length);
      const [loader, from, to] = pairParts(pair);
      translated.push("--loader", loader, "--from", from, "--to", to);
    } else {
      translated.push(flag);
    }
  }
  return translated;
}

function editDistance(left: string, right: string): number {
  let row = Array.from({ length: right.length + 1 }, (_, i) => i);
  for (const ch of left) {
    const next = [row[0] + 1];
    for (let i = 0; i < right.length; i++) {
      next.push(Math.min(row[i + 1] + 1, next[i] + 1, row[i] + Number(ch !== right[i])));
    }
    row = next;
  }
  return row[right.length];
}

type LinkCount = { link: number; mods: number };
type Hop = { loader: string; from: string; to: string; modsRead: number; modsThatLink: number; modsHeldOnlyByLoader?: number | null };
type Scoreboard = {
  date?: string;
  total: LinkCount & { small: LinkCount; big: LinkCount; jumps: LinkCount; newest: LinkCount; loader: { modsHeldOnlyByLoader: number } };
  updates: Hop[];
  jumps: Hop[];
};
const pairKey = ({ loader, from, to }: Hop) => `${loader}:${from}:${to}`;

export function boardReport(board: Scoreboard, top: number, pair?: string) {
  const hops = [...board.updates, ...board.jumps];
  const ranked = hops.map((hop) => ({ ...hop, blocked: hop.modsRead - hop.modsThatLink }))
    .sort((a, b) => b.blocked - a.blocked || pairKey(a).localeCompare(pairKey(b)));
  const pairs = pair ? ranked.filter((hop) => pairKey(hop) === pair) : ranked.slice(0, top);
  if (pair && !pairs.length) throw new Error(`No scoreboard row for ${pair}.`);
  return { date: board.date, total: pair ? undefined : board.total, pairs };
}

export function boardText({ date, total, pairs }: ReturnType<typeof boardReport>): string {
  const lines = [date ? `Jar scoreboard (${date})` : "Jar scoreboard"];
  if (total) {
    const counts = { "Total updates": total, "Small updates": total.small, "Big updates": total.big, Jumps: total.jumps, "Newest jumps": total.newest };
    for (const [label, { link, mods }] of Object.entries(counts)) {
      const share = mods ? ` (${(100 * link / mods).toFixed(1)}%)` : "";
      lines.push(`  ${label.padEnd(17)}${link}/${mods} link${share}`);
    }
    lines.push(`  ${"Loader-only".padEnd(17)}${total.loader.modsHeldOnlyByLoader} blocked on loader API alone`);
  }
  if (pairs.length) {
    const head = ["Loader", "Pair", "Linked", "Blocked", "Loader-only"];
    const rows = pairs.map((hop) => [hop.loader, `${hop.from} -> ${hop.to}`, `${hop.modsThatLink}/${hop.modsRead}`,
      String(hop.blocked), String(hop.modsHeldOnlyByLoader ?? "-")]);
    const widths = head.map((label, i) => Math.max(label.length, ...rows.map((row) => row[i].length)));
    const format = (row: string[]) => row.map((cell, i) => i < 2 ? cell.padEnd(widths[i]) : cell.padStart(widths[i])).join("  ");
    lines.push("", format(head), ...rows.map(format));
  }
  return lines.join("\n");
}

function run(argv: string[], stdout: "inherit" | number = "inherit") {
  return Bun.spawn(argv, { stdin: "inherit", stdout, stderr: "inherit" }).exited;
}

async function board(args: string[]): Promise<number> {
  if (args.includes("--help") || args.includes("-h")) {
    console.log("Usage: mmt dev board [-p/--pair LOADER:FROM:TO] [-n/--top N] [-j/--json]\nShows the five hops with the most blocked mods by default. JSON uses the same selection.");
    return 0;
  }
  let pair: string | undefined;
  let top = 5;
  let json = false;
  for (let i = 0; i < args.length; i++) {
    const flag = args[i];
    if (flag === "--json") json = true;
    else if (flag === "--pair") pair = pairParts(valueFor(flag, args[++i])).join(":");
    else if (flag === "--top") {
      const value = valueFor(flag, args[++i]);
      top = Number(value);
      if (!/^\d+$/.test(value) || !Number.isSafeInteger(top)) throw new UsageError("--top needs a nonnegative integer.");
    } else throw new UsageError(`Unknown board option ${flag}. Try mmt dev board --help.`);
  }
  const child = Bun.spawn([PYTHON, join(ROOT, "bench/generated.py"), "show", "scoreboard/all.json"], { stdout: "pipe", stderr: "inherit" });
  const [text, code] = await Promise.all([child.stdout.text(), child.exited]);
  if (code) return code;
  const report = boardReport(JSON.parse(text) as Scoreboard, top, pair);
  console.log(json ? JSON.stringify(report, null, 2) : boardText(report));
  return 0;
}

async function start(args: string[]): Promise<number> {
  const command = [PYTHON, "-u", join(ROOT, "bench/exposure.py"), "start-check"];
  if (args.includes("--help") || args.includes("-h")) {
    console.log("Usage: mmt dev start -p/--pair LOADER:FROM:TO [-m/--mods SLUGS] [-o/--out FILE] [-j/--json]\nPrints the startup verdicts and failure logs. Extra start-check options follow.\n");
    return run([...command, "--help"]);
  }
  const forwarded: string[] = [];
  let out: string | undefined;
  let json = false;
  for (let i = 0; i < args.length; i++) {
    const flag = args[i];
    if (flag === "--json") json = true;
    else if (flag === "--out") out = valueFor(flag, args[++i]);
    else if (flag.startsWith("--out=")) out = valueFor("--out", flag.slice("--out=".length));
    else forwarded.push(flag);
  }
  // Only inspect the receipt from this run. A check can fail after writing a receipt, or before writing one at all.
  const runs = join(ROOT, ".runs", "dev-start");
  mkdirSync(runs, { recursive: true });
  const scratch = mkdtempSync(join(runs, "run-"));
  const summary = join(scratch, "summary.json");
  try {
    const code = await run([...command, ...forwarded, "--out", summary], 2);
    if (!existsSync(summary)) {
      if (code) return code;
      throw new Error("start-check finished without a summary.");
    }
    if (out) {
      mkdirSync(dirname(resolve(out)), { recursive: true });
      copyFileSync(summary, out);
    }
    const inspected = await run([BUN, join(ROOT, "bench/inspect-port.ts"), "receipt", out ?? summary, ...(json ? ["--json"] : [])]);
    return code || inspected;
  } finally {
    if (out || !existsSync(summary)) rmSync(scratch, { recursive: true, force: true });
  }
}

const scripts = {
  oracle: [BUN, "bench/oracle/run.ts"],
  test: [BUN, "bench/run-tests.ts"],
  copies: [BUN, "bench/copies.ts"],
  ab: [BUN, "bench/exposure-ab.ts"],
  inspect: [BUN, "bench/inspect-port.ts"],
  perf: [BUN, "bench/perf.ts"],
  cloud: [BUN, "tools/cloud-run.ts"],
  rules: [PYTHON, "bench/rule_test.py"],
  releases: [BUN, "bench/releases.ts"],
};

async function main(argv: string[]): Promise<number> {
  const [action, ...args] = argv;
  if (!action || ["help", "-h", "--help"].includes(action)) {
    console.log(HELP);
    return 0;
  }
  if (!Object.hasOwn(aliases, action)) {
    const [nearest] = Object.keys(aliases).map((name) => ({ name, distance: editDistance(action, name) }))
      .sort((a, b) => a.distance - b.distance);
    const hint = nearest.distance <= 2 ? `Did you mean ${nearest.name}? ` : "";
    throw new UsageError(`Unknown dev action ${action}. ${hint}Try mmt dev help.`);
  }
  const command = action as Action;
  if (command === "copies" && args.some((arg) => arg === "-h" || arg === "--help")) {
    console.log("Usage: mmt dev copies [--record]\nChecks for copied lines. --record updates the baseline when copied lines are removed.");
    return 0;
  }
  const forwarded = translate(command, args);
  if (command === "start") return start(forwarded);
  if (command === "board") return board(forwarded);
  const [engine, script] = scripts[command];
  return run([engine, join(ROOT, script), ...forwarded]);
}

if (import.meta.main) {
  // Both launchers forward the full argv, including `dev`, so Windows can preserve batch quoting via %*.
  const args = process.argv.slice(2);
  try {
    process.exit(await main(args[0] === "dev" ? args.slice(1) : args));
  } catch (error) {
    console.error(error instanceof Error ? error.message : String(error));
    process.exit(error instanceof UsageError ? 2 : 1);
  }
}
