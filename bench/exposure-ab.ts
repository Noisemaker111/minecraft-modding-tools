#!/usr/bin/env bun
/**
 * One-shot A/B porting comparator for bench/exposure.py jars: diffs a base git ref against HEAD (or two saved jars JSONs).
 *
 *     bun bench/exposure-ab.ts --base origin/main --pairs fabric:1.21.1:1.21.2,neoforge:1.21.1:1.21.2 [--mods SLUG,...] [--type TEXT] [--json]
 *     bun bench/exposure-ab.ts --base HEAD~1 --only fabric:1.21.1:1.21.2 --mods creativecore,modmenu
 *     bun bench/exposure-ab.ts --before BEFORE.json --after AFTER.json [--json]
 *     bun bench/exposure-ab.ts --base-receipt .runs/exposure-ab/receipts/SHA-all [--mods SLUG,... | --affected]
 *
 * Every git-mode run keeps its base side as a receipt (.runs/exposure-ab/receipts/SHA-FILTER/, or --save-base DIR): the
 * base's jars summaries and what they cover (commit, pairs, mods). --base-receipt reads the base from one instead of
 * porting it again, and runs only the head, the working tree as it is (unstaged edits too) or --head: an edit-and-check
 * loop pays for the base once. The head may run fewer mods than the receipt holds (--mods, or --affected: only the mods a
 * stand-in edit since the last whole run can move, the rest from that run); the totals are then counted over the mods
 * both sides ran, from each mod's own verdict.
 *
 * Prepares a temporary detached worktree for --base under .runs/exposure-ab/ (falling back to an isolated shallow fetch
 * when running in a shallow compute checkout whose alternates cannot fetch in-place), always cleaned up on exit or signal.
 * Runs bench/exposure.py jars --out for both sides, streams live elapsed stage progress to stderr, and prints an A/B table
 * with link counts, data-clean counts, broken refs, newly linked mods, regressed (lost) mods, and unblocked/remaining blockers.
 * Exits 0 with no regressions, 1 when any mod regresses (unless --no-fail), and 2 on invalid arguments or command errors.
 */
import { existsSync, mkdirSync, readdirSync, readFileSync, rmSync, statSync, writeFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { emitStage } from "./perf.ts";

export const ROOT = resolve(import.meta.dir, "..");
const WINDOWS = process.platform === "win32";
const PYTHON_EXE = process.env.PYTHON ?? (WINDOWS ? "python" : "python3");
const FIRST_VERSION: Record<string, string> = { fabric: "1.14.4", neoforge: "1.20.2" };

export class CliError extends Error {
  constructor(message: string, readonly exitCode = 2) {
    super(message);
    this.name = "CliError";
  }
}

export type Pair = { loader: string; from: string; to: string };

export type JarsVerdict = {
  left?: string[];
  types?: string[];
  ported?: string | null;
  /** References of the mod's code alone (modsThatLink and brokenUses count these); absent in summaries before 2026-12-10. */
  codeLeft?: number;
};

export type JarsTypeRow = {
  type: string;
  finishes: number;
  mods: number;
  references: number;
  examples?: string[];
};

export type JarsTopRow = {
  member: string;
  mods: number;
  part?: string;
  game?: string;
};

export type JarsSummary = {
  loader: string;
  from: string;
  to: string;
  modsRead: number;
  modsThatLink: number;
  modsThatLinkAndData?: number | null;
  brokenUses: number;
  loaderUses?: number;
  modsHeldOnlyByLoader?: number;
  links?: string[];
  heldBy?: Record<string, string[]>;
  unreadable?: Record<string, string>;
  verdicts?: Record<string, JarsVerdict>;
  types?: JarsTypeRow[];
  top?: JarsTopRow[];
  partial?: string;
  seconds?: Record<string, number>;
  /** The commit the summary's checkout was at, and the mods it was cut to (exposure.py jars --mods / --type). */
  commit?: string | null;
  only?: string[];
  kind?: string;
  /** exposure.py jars --affected: the mods it ported again; every other mod's row is the last whole run's. */
  affected?: { ported: string[]; carried: number; standins: string[] };
};

export type MetricDelta = { before: number; after: number; delta: number };
export type NullableMetricDelta = { before: number | null; after: number | null; delta: number | null };

export type BlockerDelta = {
  member: string;
  before: number;
  after: number;
  delta: number;
  game?: string;
  part?: string;
};

export type RegressedMod = {
  mod: string;
  slug: string;
  reason: string;
  newRefs: string[];
};

export type RefsChangedMod = {
  mod: string;
  slug: string;
  before: number;
  after: number;
  delta: number;
};

export type TypeDelta = {
  type: string;
  finishesBefore: number;
  finishesAfter: number;
  finishesDelta: number;
  modsBefore: number;
  modsAfter: number;
  modsDelta: number;
};

export type PairComparison = {
  pair: Pair;
  beforePair: Pair;
  pairMismatch: boolean;
  commonMods: number;
  /** When the sides ran different mods: how many each ran; the totals then count only the mods both ran. */
  scoped?: { before: number; after: number };
  modsRead: MetricDelta;
  modsThatLink: MetricDelta;
  modsThatLinkAndData: NullableMetricDelta;
  brokenUses: MetricDelta;
  /** Null when the sides ran different mods: a summary keeps loader uses only as a total. */
  loaderUses: NullableMetricDelta;
  newlyLinked: string[];
  newlyLinkedSlugs: string[];
  regressed: RegressedMod[];
  refsChanged: RefsChangedMod[];
  portChanged: string[];
  unchanged: number;
  unblockedBlockers: BlockerDelta[];
  newBlockers: BlockerDelta[];
  remainingBlockers: BlockerDelta[];
  typeDeltas: TypeDelta[];
  seconds?: { base?: number; head?: number };
};

export type AbReport = {
  mode: "git" | "files" | "receipt";
  base: { ref: string; sha?: string; label: string };
  head: { ref: string; sha?: string; label: string };
  elapsedSeconds: number;
  pairs: PairComparison[];
  totals: {
    pairs: number;
    linkBefore: number;
    linkAfter: number;
    linkDelta: number;
    readBefore: number;
    readAfter: number;
    dataBefore: number | null;
    dataAfter: number | null;
    dataDelta: number | null;
    brokenBefore: number;
    brokenAfter: number;
    brokenDelta: number;
    newlyLinked: number;
    regressed: number;
  };
};

export type CliOptions = {
  help: boolean;
  base: string;
  head?: string;
  pairsRaw: string[];
  mods?: string;
  type?: string;
  before?: string;
  after?: string;
  json: boolean;
  out?: string;
  noFail: boolean;
  root: string;
  /** A saved base (a receipt folder or one jars summary) to compare the head with instead of running the base. */
  baseReceipt?: string;
  /** Where git mode keeps its base receipt (default .runs/exposure-ab/receipts/SHA-FILTER/). */
  saveBase?: string;
  /** Run the head with exposure.py jars --affected (the mods a stand-in edit can move). */
  affected: boolean;
};

// ---------------------------------------------------------------------------------------------- CLI parsing

export const USAGE = [
  "Usage:",
  "  bun bench/exposure-ab.ts --base <ref> --pairs <loader:from[:to],...> [--mods <slug,...>] [--type <text>] [--json] [--out <file>]",
  "  bun bench/exposure-ab.ts --before <before.json> --after <after.json> [--json] [--out <file>]",
  "  bun bench/exposure-ab.ts --base-receipt <dir|summary.json> [--pairs ...] [--mods <slug,...> | --type <text> | --affected] [--json]",
  "",
  "Git mode keeps its base in .runs/exposure-ab/receipts/SHA-FILTER/ and prints the --base-receipt that reuses it.",
  "",
  "Options:",
  "  --base <ref>         Base git ref to compare against (default: origin/main)",
  "  --head <ref>         Optional git ref for the 'after' side (default: current working tree)",
  "  --pairs <list>       Comma-separated pairs: LOADER:FROM:TO or LOADER:FROM (alias: --only)",
  "  --only <list>        Alias for --pairs",
  "  --mods <slugs>       Comma-separated Modrinth slugs passed to exposure.py jars --mods",
  "  --type <text>        Break type filter passed to exposure.py jars --type",
  "  --before <file>      Diff two existing jars summary JSONs without running exposure.py",
  "  --after <file>       Paired with --before",
  "  --base-receipt <dir|file>  Read the base from a saved receipt (a folder git mode kept, or one jars summary) and run only the head",
  "  --save-base <dir>    Where git mode keeps the base receipt (default .runs/exposure-ab/receipts/SHA-FILTER/)",
  "  --affected           Head runs exposure.py jars --affected: only the mods a stand-in edit since the last whole run can move",
  "  --json               Emit machine-readable JSON to stdout (progress still streams to stderr)",
  "  --out <file>         Write the JSON report to this file",
  "  --no-fail            Exit 0 even when regressed mods > 0",
  "  --root <dir>         Repository root (default: repo containing this script)",
  "  -h, --help           Show this help",
].join("\n");

export function parseArgs(argv: string[]): CliOptions {
  const opts: CliOptions = {
    help: false,
    base: "origin/main",
    pairsRaw: [],
    json: false,
    noFail: false,
    root: ROOT,
    affected: false,
  };
  let baseExplicit = false;
  for (let i = 0; i < argv.length; i++) {
    const arg = argv[i];
    const next = (flag: string): string => {
      const value = argv[++i];
      if (!value || value.startsWith("-")) throw new CliError(`Missing value for ${flag}`);
      return value;
    };
    if (arg === "-h" || arg === "--help") {
      opts.help = true;
    } else if (arg === "--base") {
      opts.base = next(arg);
      baseExplicit = true;
    } else if (arg === "--head") {
      opts.head = next(arg);
    } else if (arg === "--pairs" || arg === "--only") {
      opts.pairsRaw.push(next(arg));
    } else if (arg === "--mods") {
      opts.mods = next(arg);
    } else if (arg === "--type") {
      opts.type = next(arg);
    } else if (arg === "--before") {
      opts.before = next(arg);
    } else if (arg === "--after") {
      opts.after = next(arg);
    } else if (arg === "--json") {
      opts.json = true;
    } else if (arg === "--out") {
      opts.out = next(arg);
    } else if (arg === "--no-fail") {
      opts.noFail = true;
    } else if (arg === "--root") {
      opts.root = resolve(next(arg));
    } else if (arg === "--base-receipt") {
      opts.baseReceipt = next(arg);
    } else if (arg === "--save-base") {
      opts.saveBase = next(arg);
    } else if (arg === "--affected") {
      opts.affected = true;
    } else {
      throw new CliError(`Unknown argument: ${arg}\n\n${USAGE}`);
    }
  }
  if (opts.help) return opts;
  const fileMode = Boolean(opts.before || opts.after);
  if (fileMode) {
    if (!opts.before || !opts.after) throw new CliError("Both --before and --after are required together.");
    if (opts.pairsRaw.length || baseExplicit || opts.head || opts.mods || opts.type || opts.baseReceipt || opts.saveBase || opts.affected) {
      throw new CliError("--before/--after cannot be combined with --base, --head, --pairs/--only, --mods, --type, --base-receipt, --save-base or --affected.");
    }
    return opts;
  }
  if (opts.baseReceipt) {
    if (baseExplicit || opts.saveBase) {
      throw new CliError("--base-receipt is the base: it cannot be combined with --base or --save-base.");
    }
    if (opts.affected && (opts.mods || opts.type)) {
      throw new CliError("--affected picks the mods itself: it cannot be combined with --mods or --type.");
    }
    return opts;
  }
  if (opts.affected) {
    throw new CliError("--affected needs --base-receipt: a base commit's porter has no --affected, so its side would port every mod anyway.");
  }
  if (!opts.pairsRaw.length) {
    throw new CliError(`Specify --pairs <loader:from[:to],...> (or --before and --after).\n\n${USAGE}`);
  }
  return opts;
}

// ---------------------------------------------------------------------------------------------- version & pair validation

function vkey(v: string): number[] {
  return (v.match(/\d+/g) ?? []).map(Number);
}

function cmpVersion(a: string, b: string): number {
  const ka = vkey(a);
  const kb = vkey(b);
  const n = Math.max(ka.length, kb.length);
  for (let i = 0; i < n; i++) {
    const diff = (ka[i] ?? 0) - (kb[i] ?? 0);
    if (diff !== 0) return diff;
  }
  return a.localeCompare(b);
}

export function indexedReleases(root = ROOT): string[] {
  const indexPath = join(root, "coverage", "changes", "index.json");
  if (!existsSync(indexPath)) return [];
  const data = JSON.parse(readFileSync(indexPath, "utf8")) as { allVersions?: { id: string; status?: string }[] };
  return (data.allVersions ?? [])
    .filter((v) => v.status === "indexed")
    .map((v) => v.id)
    .sort(cmpVersion);
}

export function parsePairs(rawList: string[], root = ROOT): Pair[] {
  const tokens = rawList
    .flatMap((chunk) => chunk.split(","))
    .map((s) => s.trim())
    .filter(Boolean);
  if (!tokens.length) throw new CliError("--pairs is empty; expected LOADER:FROM:TO (e.g. fabric:1.21.1:1.21.2).");

  const releases = indexedReleases(root);
  const releaseSet = new Set(releases);
  const seen = new Set<string>();
  const pairs: Pair[] = [];

  for (const token of tokens) {
    const parts = token.split(":");
    if (parts.length !== 2 && parts.length !== 3) {
      throw new CliError(`Invalid pair '${token}': expected LOADER:FROM:TO or LOADER:FROM (e.g. fabric:1.21.1:1.21.2).`);
    }
    const [loader, from, rawTo] = parts;
    if (!(loader in FIRST_VERSION)) {
      throw new CliError(`Unknown loader '${loader}' in pair '${token}': expected one of ${Object.keys(FIRST_VERSION).sort().join(", ")}.`);
    }
    if (!from) throw new CliError(`Missing source version in pair '${token}'.`);
    let to = rawTo ?? "";
    if (releases.length) {
      if (!releaseSet.has(from)) {
        throw new CliError(`Unknown release '${from}' in pair '${token}' (not indexed in coverage/changes/index.json).`);
      }
      if (cmpVersion(from, FIRST_VERSION[loader]) < 0) {
        throw new CliError(`Release '${from}' is older than ${loader}'s first tracked release (${FIRST_VERSION[loader]}) in pair '${token}'.`);
      }
      if (!to) {
        const loaderVersions = releases.filter((v) => cmpVersion(v, FIRST_VERSION[loader]) >= 0);
        const idx = loaderVersions.indexOf(from);
        if (idx < 0 || idx + 1 >= loaderVersions.length) {
          throw new CliError(`Pair '${token}' has no next indexed release after '${from}' for ${loader}; pass LOADER:FROM:TO explicitly.`);
        }
        to = loaderVersions[idx + 1];
      } else if (!releaseSet.has(to)) {
        throw new CliError(`Unknown target release '${to}' in pair '${token}' (not indexed in coverage/changes/index.json).`);
      }
    } else if (!to) {
      throw new CliError(`Pair '${token}' omits target version and coverage/changes/index.json was not found under ${root}.`);
    }
    if (from === to) {
      throw new CliError(`Invalid pair '${token}': source and target release are identical (${from}).`);
    }
    const pinsDir = join(root, "bench", "exposure", "mods");
    if (existsSync(pinsDir) && !existsSync(join(pinsDir, `${loader}-${from}.json`))) {
      throw new CliError(`No pinned mod list for ${loader} ${from} (expected bench/exposure/mods/${loader}-${from}.json).`);
    }
    const key = `${loader}:${from}:${to}`;
    if (!seen.has(key)) {
      seen.add(key);
      pairs.push({ loader, from, to });
    }
  }
  return pairs;
}

// ---------------------------------------------------------------------------------------------- summary validation & diff

export function modSlug(modName: string): string {
  const cut = modName.indexOf("--");
  return cut > 0 ? modName.slice(0, cut) : modName.replace(/\.jar$/i, "");
}

export function validateJarsSummary(data: unknown, source: string): JarsSummary {
  if (!data || typeof data !== "object" || Array.isArray(data)) {
    throw new CliError(`${source}: expected a JSON object from exposure.py jars --out.`);
  }
  const obj = data as Record<string, unknown>;
  if ("total" in obj && "updates" in obj) {
    throw new CliError(`${source}: looks like a joined scoreboard table (exposure.py all/join), not a single-update jars summary.`);
  }
  if ("client" in obj && !("modsThatLink" in obj)) {
    throw new CliError(`${source}: looks like a load/start-check summary, not a jars summary.`);
  }
  for (const field of ["loader", "from", "to"]) {
    if (typeof obj[field] !== "string" || !(obj[field] as string).length) {
      throw new CliError(`${source}: missing string field '${field}' (not a jars summary).`);
    }
  }
  for (const field of ["modsRead", "modsThatLink"]) {
    if (typeof obj[field] !== "number") {
      throw new CliError(`${source}: missing numeric field '${field}' (not a jars summary).`);
    }
  }
  return obj as unknown as JarsSummary;
}

export function readJarsSummary(path: string): JarsSummary {
  if (!existsSync(path)) throw new CliError(`Summary file not found: ${path}`);
  let parsed: unknown;
  try {
    parsed = JSON.parse(readFileSync(path, "utf8"));
  } catch (error) {
    throw new CliError(`Failed to parse JSON in ${path}: ${error instanceof Error ? error.message : String(error)}`);
  }
  return validateJarsSummary(parsed, path);
}

function metric(before: number, after: number): MetricDelta {
  return { before, after, delta: after - before };
}

function nullableMetric(before: number | null | undefined, after: number | null | undefined): NullableMetricDelta {
  const b = typeof before === "number" ? before : null;
  const a = typeof after === "number" ? after : null;
  return { before: b, after: a, delta: b !== null && a !== null ? a - b : null };
}

function modUniverse(s: JarsSummary): Set<string> {
  const out = new Set<string>();
  for (const k of Object.keys(s.verdicts ?? {})) out.add(k);
  for (const k of Object.keys(s.unreadable ?? {})) out.add(k);
  if (!out.size) {
    for (const k of s.links ?? []) out.add(k);
    for (const k of Object.keys(s.heldBy ?? {})) out.add(k);
  }
  return out;
}

function linkedSet(s: JarsSummary): Set<string> {
  if (Array.isArray(s.links)) return new Set(s.links);
  const out = new Set<string>();
  for (const [mod, v] of Object.entries(s.verdicts ?? {})) {
    if (!v.left || v.left.length === 0) out.add(mod);
  }
  return out;
}

function refCounts(s: JarsSummary, scope: Set<string>): Map<string, number> {
  const counts = new Map<string, number>();
  if (s.verdicts && Object.keys(s.verdicts).length) {
    for (const mod of scope) {
      const left = s.verdicts[mod]?.left;
      if (!left) continue;
      for (const ref of new Set(left)) counts.set(ref, (counts.get(ref) ?? 0) + 1);
    }
    return counts;
  }
  for (const row of s.top ?? []) counts.set(row.member, row.mods);
  return counts;
}

/** The verdict's own code references (codeLeft), or all it has left in a summary older than codeLeft. */
function codeLeft(v: JarsVerdict | undefined): number {
  return typeof v?.codeLeft === "number" ? v.codeLeft : (v?.left?.length ?? 0);
}

/**
 * A summary's totals over only mods (the mods both sides of an A/B ran), recounted from each mod's verdict, so a saved base
 * of every mod compares with a head run of a few: modsRead, modsThatLink and brokenUses from codeLeft, modsThatLinkAndData
 * from what each has left with its data, links and heldBy cut to mods.
 */
export function scopedSummary(s: JarsSummary, mods: Set<string>): JarsSummary {
  const verdicts = Object.fromEntries(Object.entries(s.verdicts ?? {}).filter(([m]) => mods.has(m)));
  const rows = Object.values(verdicts);
  return {
    ...s,
    modsRead: rows.length,
    modsThatLink: rows.filter((v) => codeLeft(v) === 0).length,
    modsThatLinkAndData: s.modsThatLinkAndData === null || s.modsThatLinkAndData === undefined ? s.modsThatLinkAndData : rows.filter((v) => !v.left?.length).length,
    brokenUses: rows.reduce((sum, v) => sum + codeLeft(v), 0),
    links: (s.links ?? []).filter((m) => mods.has(m)),
    heldBy: Object.fromEntries(Object.entries(s.heldBy ?? {}).filter(([m]) => mods.has(m))),
    unreadable: Object.fromEntries(Object.entries(s.unreadable ?? {}).filter(([m]) => mods.has(m))),
    verdicts,
  };
}

function sameSet(a: Set<string>, b: Set<string>): boolean {
  return a.size === b.size && [...a].every((x) => b.has(x));
}

export function diffJarsSummaries(
  rawBefore: JarsSummary,
  rawAfter: JarsSummary,
  seconds?: { base?: number; head?: number },
): PairComparison {
  // Sides that ran different mods (a receipt of every mod against a head run of a few) compare over the mods both ran.
  const universeBefore = modUniverse(rawBefore);
  const universeAfter = modUniverse(rawAfter);
  const scoped = !sameSet(universeBefore, universeAfter) && Boolean(rawBefore.verdicts && rawAfter.verdicts);
  const both = new Set([...universeBefore].filter((m) => universeAfter.has(m)));
  const before = scoped ? scopedSummary(rawBefore, both) : rawBefore;
  const after = scoped ? scopedSummary(rawAfter, both) : rawAfter;
  const beforePair: Pair = { loader: before.loader, from: before.from, to: before.to };
  const afterPair: Pair = { loader: after.loader, from: after.from, to: after.to };
  const pairMismatch =
    beforePair.loader !== afterPair.loader || beforePair.from !== afterPair.from || beforePair.to !== afterPair.to;

  const beforeMods = modUniverse(before);
  const afterMods = modUniverse(after);
  const common = [...beforeMods].filter((m) => afterMods.has(m)).sort();
  const commonSet = new Set(common);

  const wasLinked = linkedSet(before);
  const nowLinked = linkedSet(after);

  const newlyLinked = common.filter((m) => !wasLinked.has(m) && nowLinked.has(m));
  const regressed: RegressedMod[] = [];
  for (const mod of common) {
    if (wasLinked.has(mod) && !nowLinked.has(mod)) {
      const newRefs = after.verdicts?.[mod]?.left ?? [];
      const unreadReason = after.unreadable?.[mod];
      const reason = unreadReason
        ? `unreadable: ${unreadReason}`
        : newRefs.length
          ? `${newRefs.length} broken ref(s)`
          : "stopped linking";
      regressed.push({ mod, slug: modSlug(mod), reason, newRefs });
    }
  }

  const refsChanged: RefsChangedMod[] = [];
  const portChanged: string[] = [];
  let unchanged = 0;

  for (const mod of common) {
    if (newlyLinked.includes(mod) || regressed.some((r) => r.mod === mod)) continue;
    const bv = before.verdicts?.[mod];
    const av = after.verdicts?.[mod];
    if (wasLinked.has(mod) && nowLinked.has(mod)) {
      if (bv && av && bv.ported !== av.ported) portChanged.push(mod);
      else unchanged++;
    } else if (bv && av) {
      const bLeft = bv.left ?? [];
      const aLeft = av.left ?? [];
      if (bLeft.length !== aLeft.length || bLeft.some((x, idx) => x !== aLeft[idx])) {
        refsChanged.push({ mod, slug: modSlug(mod), before: bLeft.length, after: aLeft.length, delta: aLeft.length - bLeft.length });
      } else {
        unchanged++;
      }
    } else {
      unchanged++;
    }
  }
  refsChanged.sort((a, b) => a.delta - b.delta || a.mod.localeCompare(b.mod));

  const topMeta = new Map<string, { game?: string; part?: string }>();
  for (const row of [...(before.top ?? []), ...(after.top ?? [])]) {
    topMeta.set(row.member, { game: row.game, part: row.part });
  }
  const beforeRefs = refCounts(before, commonSet);
  const afterRefs = refCounts(after, commonSet);
  const allRefs = new Set([...beforeRefs.keys(), ...afterRefs.keys()]);

  const unblockedBlockers: BlockerDelta[] = [];
  const newBlockers: BlockerDelta[] = [];
  const remainingBlockers: BlockerDelta[] = [];

  for (const member of allRefs) {
    const b = beforeRefs.get(member) ?? 0;
    const a = afterRefs.get(member) ?? 0;
    const delta = a - b;
    const meta = topMeta.get(member);
    const entry: BlockerDelta = { member, before: b, after: a, delta, ...(meta?.game ? { game: meta.game } : {}), ...(meta?.part ? { part: meta.part } : {}) };
    if (delta < 0) unblockedBlockers.push(entry);
    else if (delta > 0) newBlockers.push(entry);
    if (a > 0) remainingBlockers.push(entry);
  }
  unblockedBlockers.sort((x, y) => x.delta - y.delta || y.before - x.before || x.member.localeCompare(y.member));
  newBlockers.sort((x, y) => y.delta - x.delta || y.after - x.after || x.member.localeCompare(y.member));
  remainingBlockers.sort((x, y) => y.after - x.after || x.delta - y.delta || x.member.localeCompare(y.member));

  const beforeTypes = new Map((before.types ?? []).map((t) => [t.type, t]));
  const afterTypes = new Map((after.types ?? []).map((t) => [t.type, t]));
  const typeDeltas: TypeDelta[] = [];
  for (const key of new Set([...beforeTypes.keys(), ...afterTypes.keys()])) {
    const bt = beforeTypes.get(key);
    const at = afterTypes.get(key);
    const finishesBefore = bt?.finishes ?? 0;
    const finishesAfter = at?.finishes ?? 0;
    const modsBefore = bt?.mods ?? 0;
    const modsAfter = at?.mods ?? 0;
    if (finishesBefore !== finishesAfter || modsBefore !== modsAfter) {
      typeDeltas.push({
        type: key,
        finishesBefore,
        finishesAfter,
        finishesDelta: finishesAfter - finishesBefore,
        modsBefore,
        modsAfter,
        modsDelta: modsAfter - modsBefore,
      });
    }
  }
  typeDeltas.sort((a, b) => a.modsDelta - b.modsDelta || a.finishesDelta - b.finishesDelta || a.type.localeCompare(b.type));

  return {
    pair: afterPair,
    beforePair,
    pairMismatch,
    commonMods: common.length,
    ...(scoped ? { scoped: { before: universeBefore.size, after: universeAfter.size } } : {}),
    modsRead: metric(before.modsRead, after.modsRead),
    modsThatLink: metric(before.modsThatLink, after.modsThatLink),
    modsThatLinkAndData: nullableMetric(before.modsThatLinkAndData, after.modsThatLinkAndData),
    brokenUses: metric(before.brokenUses ?? 0, after.brokenUses ?? 0),
    loaderUses: scoped ? nullableMetric(null, null) : nullableMetric(before.loaderUses ?? 0, after.loaderUses ?? 0),
    newlyLinked,
    newlyLinkedSlugs: newlyLinked.map(modSlug),
    regressed,
    refsChanged,
    portChanged,
    unchanged,
    unblockedBlockers: unblockedBlockers.slice(0, 10),
    newBlockers: newBlockers.slice(0, 10),
    remainingBlockers: remainingBlockers.slice(0, 10),
    typeDeltas,
    ...(seconds ? { seconds } : {}),
  };
}

export function buildReport(
  mode: AbReport["mode"],
  base: { ref: string; sha?: string; label: string },
  head: { ref: string; sha?: string; label: string },
  pairs: PairComparison[],
  elapsedSeconds: number,
): AbReport {
  const linkBefore = pairs.reduce((s, p) => s + p.modsThatLink.before, 0);
  const linkAfter = pairs.reduce((s, p) => s + p.modsThatLink.after, 0);
  const readBefore = pairs.reduce((s, p) => s + p.modsRead.before, 0);
  const readAfter = pairs.reduce((s, p) => s + p.modsRead.after, 0);
  const allHaveData = pairs.length > 0 && pairs.every((p) => p.modsThatLinkAndData.before !== null && p.modsThatLinkAndData.after !== null);
  const dataBefore = allHaveData ? pairs.reduce((s, p) => s + (p.modsThatLinkAndData.before ?? 0), 0) : null;
  const dataAfter = allHaveData ? pairs.reduce((s, p) => s + (p.modsThatLinkAndData.after ?? 0), 0) : null;
  const brokenBefore = pairs.reduce((s, p) => s + p.brokenUses.before, 0);
  const brokenAfter = pairs.reduce((s, p) => s + p.brokenUses.after, 0);
  const newlyLinked = pairs.reduce((s, p) => s + p.newlyLinked.length, 0);
  const regressed = pairs.reduce((s, p) => s + p.regressed.length, 0);

  return {
    mode,
    base,
    head,
    elapsedSeconds: Math.round(elapsedSeconds * 10) / 10,
    pairs,
    totals: {
      pairs: pairs.length,
      linkBefore,
      linkAfter,
      linkDelta: linkAfter - linkBefore,
      readBefore,
      readAfter,
      dataBefore,
      dataAfter,
      dataDelta: dataBefore !== null && dataAfter !== null ? dataAfter - dataBefore : null,
      brokenBefore,
      brokenAfter,
      brokenDelta: brokenAfter - brokenBefore,
      newlyLinked,
      regressed,
    },
  };
}

// ---------------------------------------------------------------------------------------------- formatting

function signed(n: number): string {
  return n > 0 ? `+${n}` : `${n}`;
}

function fmtDelta(before: number, after: number, readBefore?: number, readAfter?: number): string {
  const left = readBefore !== undefined ? `${before}/${readBefore}` : `${before}`;
  const right = readAfter !== undefined ? `${after}/${readAfter}` : `${after}`;
  const d = after - before;
  return `${left} -> ${right}` + (d !== 0 ? ` (${signed(d)})` : "");
}

function fmtNullableDelta(m: NullableMetricDelta): string {
  if (m.before === null && m.after === null) return "-";
  const b = m.before === null ? "-" : String(m.before);
  const a = m.after === null ? "-" : String(m.after);
  return `${b} -> ${a}` + (m.delta !== null && m.delta !== 0 ? ` (${signed(m.delta)})` : "");
}

function formatTable(headers: string[], rows: string[][]): string[] {
  const widths = headers.map((h, i) => Math.max(h.length, ...rows.map((r) => (r[i] ?? "").length)));
  const pad = (cells: string[]) => cells.map((c, i) => c.padEnd(widths[i])).join("  ").trimEnd();
  return [pad(headers), widths.map((w) => "-".repeat(w)).join("  "), ...rows.map(pad)];
}

export function formatReport(report: AbReport): string {
  const lines: string[] = [];
  lines.push(`exposure-ab: ${report.base.label} -> ${report.head.label} (${report.elapsedSeconds.toFixed(1)}s)`);
  lines.push("");

  const rows = report.pairs.map((p) => [
    `${p.pair.loader} ${p.pair.from} -> ${p.pair.to}`,
    fmtDelta(p.modsThatLink.before, p.modsThatLink.after, p.modsRead.before, p.modsRead.after),
    fmtNullableDelta(p.modsThatLinkAndData),
    fmtDelta(p.brokenUses.before, p.brokenUses.after),
    p.newlyLinked.length ? `+${p.newlyLinked.length}` : "0",
    p.regressed.length ? `-${p.regressed.length} REGRESSION` : "0",
  ]);
  if (report.pairs.length > 1) {
    const t = report.totals;
    rows.push([
      `TOTAL (${t.pairs} pairs)`,
      fmtDelta(t.linkBefore, t.linkAfter, t.readBefore, t.readAfter),
      fmtNullableDelta({ before: t.dataBefore, after: t.dataAfter, delta: t.dataDelta }),
      fmtDelta(t.brokenBefore, t.brokenAfter),
      t.newlyLinked ? `+${t.newlyLinked}` : "0",
      t.regressed ? `-${t.regressed} REGRESSION` : "0",
    ]);
  }
  lines.push(...formatTable(["Pair", "Link", "Data-clean", "Broken refs", "New", "Lost"], rows));

  for (const p of report.pairs) {
    lines.push("");
    const timing = p.seconds && (p.seconds.base !== undefined || p.seconds.head !== undefined)
      ? ` [base ${p.seconds.base?.toFixed(1) ?? "?"}s, head ${p.seconds.head?.toFixed(1) ?? "?"}s]`
      : "";
    lines.push(`=== ${p.pair.loader} ${p.pair.from} -> ${p.pair.to}${timing} ===`);
    if (p.pairMismatch) {
      lines.push(`  WARNING: before summary was ${p.beforePair.loader} ${p.beforePair.from} -> ${p.beforePair.to}`);
    }
    if (p.scoped) {
      lines.push(`  Counted over the ${p.commonMods} mods both sides ran (base ${p.scoped.before}, head ${p.scoped.after})`);
    }
    if (p.regressed.length) {
      lines.push(`  REGRESSED (${p.regressed.length}): ${p.regressed.map((r) => r.slug).join(", ")}`);
      for (const r of p.regressed) {
        lines.push(`    - ${r.mod} (${r.reason})`);
        for (const ref of r.newRefs.slice(0, 5)) lines.push(`        ${ref}`);
        if (r.newRefs.length > 5) lines.push(`        ... +${r.newRefs.length - 5} more`);
      }
    }
    lines.push(`  Newly linked (${p.newlyLinked.length}): ${p.newlyLinkedSlugs.length ? p.newlyLinkedSlugs.join(", ") : "none"}`);
    if (p.refsChanged.length) {
      const preview = p.refsChanged
        .slice(0, 8)
        .map((m) => `${m.slug} (${m.before}->${m.after}, ${signed(m.delta)})`)
        .join(", ");
      const extra = p.refsChanged.length > 8 ? ` (+${p.refsChanged.length - 8} more)` : "";
      lines.push(`  Still blocked, refs changed (${p.refsChanged.length}): ${preview}${extra}`);
    }
    if (p.unblockedBlockers.length) {
      lines.push("  Top newly-unblocked blockers:");
      for (const b of p.unblockedBlockers.slice(0, 5)) {
        const meta = b.game ? ` [${b.game}]` : "";
        lines.push(`    ${signed(b.delta).padStart(4)} mods (${b.before} -> ${b.after})  ${b.member}${meta}`);
      }
    }
    if (p.newBlockers.length) {
      lines.push("  New or worsened blockers:");
      for (const b of p.newBlockers.slice(0, 5)) {
        const meta = b.game ? ` [${b.game}]` : "";
        lines.push(`    ${signed(b.delta).padStart(4)} mods (${b.before} -> ${b.after})  ${b.member}${meta}`);
      }
    }
    if (p.remainingBlockers.length) {
      lines.push("  Top remaining blockers:");
      for (const b of p.remainingBlockers.slice(0, 5)) {
        const deltaNote = b.delta !== 0 ? ` (was ${b.before}, ${signed(b.delta)})` : "";
        const meta = b.game ? ` [${b.game}]` : "";
        lines.push(`    ${String(b.after).padStart(4)} mods${deltaNote}  ${b.member}${meta}`);
      }
    }
  }

  lines.push("");
  const t = report.totals;
  if (t.regressed > 0) {
    lines.push(`FAIL: ${t.regressed} regressed mod(s) stopped linking (+${t.newlyLinked} newly linked, broken refs ${signed(t.brokenDelta)} across ${t.pairs} pair(s))`);
  } else {
    lines.push(`PASS: +${t.newlyLinked} newly linked, 0 regressed, broken refs ${t.brokenBefore} -> ${t.brokenAfter} (${signed(t.brokenDelta)}) across ${t.pairs} pair(s)`);
  }
  return lines.join("\n");
}

// ---------------------------------------------------------------------------------------------- git & worktree helpers

function git(args: string[], cwd: string): { ok: boolean; stdout: string; stderr: string; exitCode: number } {
  const proc = Bun.spawnSync(["git", ...args], { cwd, stdout: "pipe", stderr: "pipe" });
  return {
    ok: proc.exitCode === 0,
    stdout: proc.stdout.toString().trim(),
    stderr: proc.stderr.toString().trim(),
    exitCode: proc.exitCode,
  };
}

export function parseRelativeRef(ref: string): { base: string; steps: number } | null {
  const m = /^([^~^]+)((?:~\d*|\^\d*)+)$/.exec(ref);
  if (!m) return null;
  const base = m[1];
  const ops = m[2];
  let steps = 0;
  for (const op of ops.matchAll(/~(\d*)|\^(\d*)/g)) {
    if (op[0].startsWith("~")) {
      steps += op[1] ? Number(op[1]) : 1;
    } else {
      const parentIndex = op[2] ? Number(op[2]) : 1;
      if (parentIndex !== 1) return null; // only first-parent walking supported in shallow fallback
      steps += 1;
    }
  }
  return steps > 0 ? { base, steps } : null;
}

function firstParentOf(sha: string, cwd: string): string | null {
  const raw = git(["cat-file", "-p", sha], cwd);
  if (!raw.ok) return null;
  for (const line of raw.stdout.split(/\r?\n/)) {
    if (!line) break;
    if (line.startsWith("parent ")) return line.slice("parent ".length).trim();
  }
  return null;
}

function pidAlive(pid: number): boolean {
  if (!Number.isInteger(pid) || pid <= 0) return false;
  try {
    process.kill(pid, 0);
    return true;
  } catch (error) {
    const code = (error as NodeJS.ErrnoException)?.code;
    return code === "EPERM";
  }
}

/** Removes abandoned temp worktrees left behind by a previously killed exposure-ab process. */
export function sweepStaleRuns(root: string): void {
  const baseDir = join(root, ".runs", "exposure-ab");
  if (!existsSync(baseDir)) return;
  let pruned = false;
  for (const entry of readdirSync(baseDir, { withFileTypes: true })) {
    if (!entry.isDirectory()) continue;
    // The name publishes ownership at mkdir time. A concurrent run can see
    // the directory before the PID file exists or while it is still empty.
    const owner = /^run-([1-9]\d*)-/.exec(entry.name);
    if (!owner || pidAlive(Number(owner[1]))) continue;
    const runDir = join(baseDir, entry.name);
    let children;
    try {
      children = readdirSync(runDir, { withFileTypes: true });
    } catch (error) {
      if ((error as NodeJS.ErrnoException).code === "ENOENT") continue;
      throw error;
    }
    for (const sub of children) {
      if (sub.isDirectory() && sub.name.startsWith("wt-")) {
        git(["worktree", "remove", "--force", join(runDir, sub.name)], root);
        pruned = true;
      }
    }
    rmSync(runDir, { recursive: true, force: true });
  }
  if (pruned) git(["worktree", "prune"], root);
}

export type PreparedCheckout = {
  dir: string;
  sha: string;
  strategy: "worktree" | "isolated-fetch";
  cleanup: () => void;
};

/**
 * Prepares a clean detached checkout for `ref` under `runDir`.
 * Uses `git worktree add --detach` whenever the commit is available locally. When running inside a shallow compute
 * checkout whose shared alternates cannot fetch in-place, falls back to an isolated `git init` + `--depth` fetch
 * under `runDir` with no alternates. Always leaves zero worktrees or temp directories once `cleanup()` runs.
 */
export function prepareCheckout(
  ref: string,
  tag: string,
  root: string,
  runDir: string,
  log: (msg: string) => void,
): PreparedCheckout {
  mkdirSync(runDir, { recursive: true });
  const local = git(["rev-parse", "--verify", "--quiet", `${ref}^{commit}`], root);
  if (local.ok && local.stdout) {
    return makeWorktree(local.stdout, tag, root, runDir, log);
  }

  // In a shallow checkout (e.g. compute VPS), HEAD~1 fails rev-parse even when HEAD's parent SHA is in the commit header.
  const rel = parseRelativeRef(ref);
  let fetchSpec: string | null = null;
  let fetchDepth = 1;
  let stepsFromFetched = 0;

  if (rel) {
    const start = git(["rev-parse", "--verify", "--quiet", `${rel.base}^{commit}`], root);
    if (start.ok && start.stdout) {
      let cur = start.stdout;
      let remaining = rel.steps;
      while (remaining > 0) {
        const parent = firstParentOf(cur, root);
        if (!parent) {
          throw new CliError(`Base ref '${ref}' walks past the root commit (${cur.slice(0, 10)} has no parent).`);
        }
        const exists = git(["cat-file", "-e", `${parent}^{commit}`], root);
        if (exists.ok) {
          cur = parent;
          remaining--;
        } else {
          fetchSpec = parent;
          fetchDepth = remaining;
          stepsFromFetched = remaining - 1;
          break;
        }
      }
      if (remaining === 0) {
        return makeWorktree(cur, tag, root, runDir, log);
      }
    }
  }

  const shallow = git(["rev-parse", "--is-shallow-repository"], root).stdout === "true";
  const origin = git(["remote", "get-url", "origin"], root);
  const isRemoteRef = ref.startsWith("origin/");
  if (!origin.ok || !origin.stdout || (!shallow && !isRemoteRef)) {
    throw new CliError(`Git ref '${ref}' not found in ${root}.`);
  }

  if (!fetchSpec) {
    fetchSpec = isRemoteRef ? ref.slice("origin/".length) : ref;
  }

  const isoDir = join(runDir, `iso-${tag}`);
  log(`ref '${ref}' not in local ${shallow ? "shallow " : ""}checkout; fetching '${fetchSpec}' (depth ${fetchDepth}) into isolated dir ...`);
  mkdirSync(isoDir, { recursive: true });
  const cleanup = () => {
    rmSync(isoDir, { recursive: true, force: true });
  };
  try {
    const init = git(["init", "--quiet"], isoDir);
    if (!init.ok) throw new CliError(`git init failed in ${isoDir}: ${init.stderr}`);
    const addRemote = git(["remote", "add", "origin", origin.stdout], isoDir);
    if (!addRemote.ok) throw new CliError(`git remote add origin failed: ${addRemote.stderr}`);
    const fetched = git(["fetch", "--no-tags", `--depth=${fetchDepth}`, "origin", fetchSpec], isoDir);
    if (!fetched.ok) {
      throw new CliError(
        `Git ref '${ref}' not found locally and could not fetch '${fetchSpec}' from origin: ${fetched.stderr || fetched.stdout}`,
      );
    }
    const target = stepsFromFetched > 0 ? `FETCH_HEAD~${stepsFromFetched}` : "FETCH_HEAD";
    const resolved = git(["rev-parse", "--verify", `${target}^{commit}`], isoDir);
    if (!resolved.ok || !resolved.stdout) {
      throw new CliError(`Fetched '${fetchSpec}' from origin but could not resolve '${target}': ${resolved.stderr}`);
    }
    const co = git(["checkout", "--quiet", "--detach", resolved.stdout], isoDir);
    if (!co.ok) throw new CliError(`git checkout ${resolved.stdout} failed: ${co.stderr}`);
    return { dir: isoDir, sha: resolved.stdout, strategy: "isolated-fetch", cleanup };
  } catch (error) {
    cleanup();
    throw error;
  }
}

function makeWorktree(
  sha: string,
  tag: string,
  root: string,
  runDir: string,
  log: (msg: string) => void,
): PreparedCheckout {
  const wtDir = join(runDir, `wt-${tag}`);
  log(`creating detached worktree for ${sha.slice(0, 10)} at ${wtDir} ...`);
  const added = git(["worktree", "add", "--detach", wtDir, sha], root);
  if (!added.ok) {
    throw new CliError(`git worktree add failed for ${sha}: ${added.stderr || added.stdout}`);
  }
  let cleaned = false;
  const cleanup = () => {
    if (cleaned) return;
    cleaned = true;
    git(["worktree", "remove", "--force", wtDir], root);
    if (existsSync(wtDir)) rmSync(wtDir, { recursive: true, force: true });
    git(["worktree", "prune"], root);
  };
  return { dir: wtDir, sha, strategy: "worktree", cleanup };
}

// ---------------------------------------------------------------------------------------------- base receipts

/** A saved base: what git mode's base side made, so a later A/B reads it instead of porting the base again. */
export type BaseReceipt = {
  base: { ref: string; sha?: string };
  /** LOADER:FROM:TO -> the jars summary's path. */
  files: Record<string, string>;
  mods?: string;
  type?: string;
  saved?: string;
  source: string;
};

export function pairKey(p: Pair): string {
  return `${p.loader}:${p.from}:${p.to}`;
}

/** The mods filter in a receipt folder's name: every mod, or a short hash of the slugs or type text. */
export function filterTag(mods?: string, type?: string): string {
  const hash = (text: string) => new Bun.CryptoHasher("sha256").update(text).digest("hex").slice(0, 10);
  if (mods) return `mods-${hash(slugList(mods).join(","))}`;
  if (type) return `type-${hash(type)}`;
  return "all";
}

function slugList(mods: string): string[] {
  return [...new Set(mods.split(",").map((m) => m.trim()).filter(Boolean))].sort();
}

/** Keeps a git-mode run's base summaries in dir with receipt.json naming the commit, the pairs and the mods they cover. */
export function saveReceipt(
  dir: string,
  base: { ref: string; sha: string },
  summaries: { pair: Pair; file: string }[],
  filter: { mods?: string; type?: string },
): string {
  mkdirSync(dir, { recursive: true });
  const files: Record<string, string> = {};
  for (const { pair, file } of summaries) {
    const name = `${pair.loader}-${pair.from}-${pair.to}.json`;
    writeFileSync(join(dir, name), readFileSync(file));
    files[pairKey(pair)] = name;
  }
  const receipt = {
    kind: "exposure-ab base receipt",
    base,
    files,
    ...(filter.mods ? { mods: slugList(filter.mods).join(",") } : {}),
    ...(filter.type ? { type: filter.type } : {}),
    saved: new Date().toISOString(),
  };
  writeFileSync(join(dir, "receipt.json"), JSON.stringify(receipt, null, 2) + "\n", "utf8");
  return dir;
}

/** A receipt folder (receipt.json), or a single jars summary (exposure.py jars --out or --save) as a receipt of its one pair. */
export function loadReceipt(path: string): BaseReceipt {
  const full = resolve(path);
  if (!existsSync(full)) throw new CliError(`Base receipt not found: ${path}`);
  if (statSync(full).isDirectory()) {
    const meta = join(full, "receipt.json");
    if (!existsSync(meta)) throw new CliError(`${path} has no receipt.json (a folder exposure-ab's git mode keeps, or give one jars summary).`);
    const data = JSON.parse(readFileSync(meta, "utf8")) as Omit<BaseReceipt, "source">;
    if (!data.files || !Object.keys(data.files).length) throw new CliError(`${meta} names no summaries.`);
    const files = Object.fromEntries(Object.entries(data.files).map(([k, f]) => [k, join(full, f)]));
    return { ...data, files, source: path };
  }
  const summary = readJarsSummary(full);
  return {
    base: { ref: path, ...(summary.commit ? { sha: summary.commit } : {}) },
    files: { [pairKey(summary)]: full },
    ...(summary.only?.length ? { mods: summary.only.map(modSlug).join(",") } : {}),
    ...(summary.kind ? { type: summary.kind } : {}),
    source: path,
  };
}

/**
 * The head's mods filter against a receipt: the head may run the receipt's mods or fewer, never mods the receipt lacks,
 * and a --type run reads the last whole run of its own checkout, so it compares only with a receipt of the same --type.
 */
export function headFilter(receipt: BaseReceipt, opts: { mods?: string; type?: string }): { mods?: string; type?: string } {
  if (receipt.type || opts.type) {
    if (opts.mods || (opts.type && receipt.type && opts.type !== receipt.type) || (opts.type && !receipt.type && receipt.mods)) {
      throw new CliError(`The receipt was cut ${receipt.type ? `to --type '${receipt.type}'` : `to --mods ${receipt.mods}`}: run the head with the same filter.`);
    }
    return { type: opts.type ?? receipt.type };
  }
  if (!opts.mods) return receipt.mods ? { mods: receipt.mods } : {};
  if (receipt.mods) {
    const held = new Set(slugList(receipt.mods));
    const outside = slugList(opts.mods).filter((m) => !held.has(m));
    if (outside.length) throw new CliError(`The receipt holds only ${receipt.mods}; it has no base for ${outside.join(", ")}.`);
  }
  return { mods: opts.mods };
}

/** The pairs an A/B against a receipt runs: --pairs (each one the receipt holds), else every pair it holds. */
export function receiptPairs(receipt: BaseReceipt, pairsRaw: string[], root: string): Pair[] {
  const held = Object.keys(receipt.files);
  if (!pairsRaw.length) {
    return held.map((k) => {
      const [loader, from, to] = k.split(":");
      return { loader, from, to };
    });
  }
  const pairs = parsePairs(pairsRaw, root);
  const missing = pairs.filter((p) => !(pairKey(p) in receipt.files));
  if (missing.length) {
    throw new CliError(`The receipt ${receipt.source} holds ${held.join(", ")}; it has no base for ${missing.map(pairKey).join(", ")}.`);
  }
  return pairs;
}

// ---------------------------------------------------------------------------------------------- exposure.py runner

async function streamLines(
  stream: ReadableStream<Uint8Array>,
  onLine: (line: string) => void,
): Promise<string> {
  const reader = stream.getReader();
  const decoder = new TextDecoder();
  let buf = "";
  let all = "";
  while (true) {
    const { done, value } = await reader.read();
    if (done) break;
    const chunk = decoder.decode(value, { stream: true });
    all += chunk;
    buf += chunk;
    const parts = buf.split(/\r?\n/);
    buf = parts.pop() ?? "";
    for (const line of parts) onLine(line);
  }
  const rest = decoder.decode();
  if (rest) {
    all += rest;
    buf += rest;
  }
  if (buf) onLine(buf);
  return all;
}

export async function runJarsExposure(
  cwd: string,
  pair: Pair,
  outFile: string,
  opts: { mods?: string; type?: string; affected?: boolean },
  label: string,
  log: (msg: string) => void,
): Promise<number> {
  const exposurePy = join(cwd, "bench", "exposure.py");
  if (!existsSync(exposurePy)) {
    throw new CliError(`${label}: bench/exposure.py not found in ${cwd}`);
  }
  const argv = [
    PYTHON_EXE,
    exposurePy,
    "jars",
    "--loader", pair.loader,
    "--from", pair.from,
    "--to", pair.to,
    "--out", outFile,
  ];
  if (opts.mods) argv.push("--mods", opts.mods);
  if (opts.type) argv.push("--type", opts.type);
  if (opts.affected) argv.push("--affected");

  const started = performance.now();
  log(`${label} ${pair.loader} ${pair.from} -> ${pair.to} ...`);
  const proc = Bun.spawn(argv, {
    cwd,
    env: { ...process.env, PYTHONUNBUFFERED: "1" },
    stdout: "pipe",
    stderr: "pipe",
  });
  const [stdout, stderr, exitCode] = await Promise.all([
    new Response(proc.stdout).text(),
    streamLines(proc.stderr, (line) => {
      if (line.trim()) log(`  [${label}] ${line}`);
    }),
    proc.exited,
  ]);
  const took = Math.round(((performance.now() - started) / 1000) * 10) / 10;
  if (exitCode !== 0) {
    const detail = [stderr.trim(), stdout.trim()].filter(Boolean).join("\n").slice(-3000);
    throw new CliError(`${label} exposure.py jars failed (exit ${exitCode}) after ${took.toFixed(1)}s:\n${detail}`);
  }
  if (!existsSync(outFile)) {
    throw new CliError(`${label} exposure.py jars succeeded but did not write ${outFile}`);
  }
  log(`${label} ${pair.loader} ${pair.from} -> ${pair.to} done in ${took.toFixed(1)}s`);
  return took;
}

// ---------------------------------------------------------------------------------------------- entrypoint

export async function main(argv = process.argv.slice(2)): Promise<number> {
  const started = performance.now();
  const elapsed = () => ((performance.now() - started) / 1000).toFixed(1).padStart(5);
  const log = (msg: string) => process.stderr.write(`[${elapsed()}s] ${msg}\n`);

  let opts: CliOptions;
  try {
    opts = parseArgs(argv);
  } catch (error) {
    process.stderr.write(`${error instanceof Error ? error.message : String(error)}\n`);
    return error instanceof CliError ? error.exitCode : 2;
  }
  if (opts.help) {
    process.stdout.write(`${USAGE}\n`);
    return 0;
  }

  try {
    let report: AbReport;
    if (opts.before && opts.after) {
      const beforeSummary = readJarsSummary(resolve(opts.before));
      const afterSummary = readJarsSummary(resolve(opts.after));
      const diff = diffJarsSummaries(beforeSummary, afterSummary);
      report = buildReport(
        "files",
        { ref: opts.before, label: opts.before },
        { ref: opts.after, label: opts.after },
        [diff],
        (performance.now() - started) / 1000,
      );
    } else {
      const receipt = opts.baseReceipt ? loadReceipt(opts.baseReceipt) : null;
      const pairs = receipt ? receiptPairs(receipt, opts.pairsRaw, opts.root) : parsePairs(opts.pairsRaw, opts.root);
      const filter = receipt ? headFilter(receipt, opts) : { mods: opts.mods, type: opts.type };
      sweepStaleRuns(opts.root);
      const runId = `run-${process.pid}-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 6)}`;
      const runDir = join(opts.root, ".runs", "exposure-ab", runId);
      mkdirSync(runDir, { recursive: true });
      writeFileSync(join(runDir, "pid"), `${process.pid}\n`, "utf8");

      const cleanups: (() => void)[] = [];
      let cleanedUp = false;
      const cleanupAll = () => {
        if (cleanedUp) return;
        cleanedUp = true;
        for (let i = cleanups.length - 1; i >= 0; i--) {
          try {
            cleanups[i]();
          } catch {}
        }
        rmSync(runDir, { recursive: true, force: true });
      };
      const onSignal = (sig: NodeJS.Signals) => {
        log(`received ${sig}; cleaning up temporary worktree ...`);
        cleanupAll();
        process.exit(130);
      };
      process.on("SIGINT", onSignal);
      process.on("SIGTERM", onSignal);

      try {
        const perfRunId = `ab-${Date.now().toString(36)}-${process.pid}`;
        const tPrep = performance.now();
        const baseCo = receipt ? null : prepareCheckout(opts.base, "base", opts.root, runDir, log);
        if (baseCo) {
          cleanups.push(baseCo.cleanup);
          emitStage({ run: perfRunId, cmd: "exposure-ab", stage: "prepare_base", parent: "total", ms: performance.now() - tPrep, bytes_in: 0, bytes_out: 0, items: 1, cpu_s: 0, peak_mb: Math.round(process.memoryUsage().rss / 1e6 * 10) / 10 });
        }
        const baseSha = baseCo?.sha ?? receipt?.base.sha;
        if (receipt) log(`base from receipt ${receipt.source}${baseSha ? ` (${baseSha.slice(0, 8)})` : ""}: not run`);

        let headDir = opts.root;
        let headSha = git(["rev-parse", "--verify", "--quiet", "HEAD^{commit}"], opts.root).stdout || undefined;
        let headLabel = headSha ? `working tree (${headSha.slice(0, 8)})` : "working tree";
        if (opts.head) {
          const headCo = prepareCheckout(opts.head, "head", opts.root, runDir, log);
          cleanups.push(headCo.cleanup);
          headDir = headCo.dir;
          headSha = headCo.sha;
          headLabel = `${opts.head} (${headCo.sha.slice(0, 8)})`;
        } else if (headSha && baseSha === headSha) {
          const dirty = git(["status", "--porcelain"], opts.root).stdout;
          if (!dirty) {
            log(`warning: base ${receipt ? `receipt ${receipt.source}` : `'${opts.base}'`} (${headSha.slice(0, 8)}) equals HEAD with a clean working tree`);
          }
        }

        const comparisons: PairComparison[] = [];
        const baseRuns: { pair: Pair; file: string }[] = [];
        for (let i = 0; i < pairs.length; i++) {
          const pair = pairs[i];
          const prefix = `[${i + 1}/${pairs.length}]`;
          const headOut = join(runDir, `head-${i}.json`);
          let baseOut: string;
          let baseSecs: number | undefined;
          if (receipt) {
            baseOut = receipt.files[pairKey(pair)];
          } else {
            baseOut = join(runDir, `base-${i}.json`);
            const tBase = performance.now();
            baseSecs = await runJarsExposure(baseCo!.dir, pair, baseOut, filter, `${prefix} base`, log);
            emitStage({ run: perfRunId, cmd: "exposure-ab", stage: `base:${pairKey(pair)}`, parent: "total", ms: performance.now() - tBase, bytes_in: 0, bytes_out: existsSync(baseOut) ? statSync(baseOut).size : 0, items: 1, cpu_s: 0, peak_mb: Math.round(process.memoryUsage().rss / 1e6 * 10) / 10 });
            baseRuns.push({ pair, file: baseOut });
          }
          const tHead = performance.now();
          const headSecs = await runJarsExposure(headDir, pair, headOut, { ...filter, affected: opts.affected }, `${prefix} head`, log);
          emitStage({ run: perfRunId, cmd: "exposure-ab", stage: `head:${pairKey(pair)}`, parent: "total", ms: performance.now() - tHead, bytes_in: 0, bytes_out: existsSync(headOut) ? statSync(headOut).size : 0, items: 1, cpu_s: 0, peak_mb: Math.round(process.memoryUsage().rss / 1e6 * 10) / 10 });
          comparisons.push(diffJarsSummaries(readJarsSummary(baseOut), readJarsSummary(headOut), { base: baseSecs, head: headSecs }));
        }
        const abCpu = process.cpuUsage();
        emitStage({ run: perfRunId, cmd: "exposure-ab", stage: "total", ms: performance.now() - started, bytes_in: 0, bytes_out: 0, items: pairs.length, cpu_s: (abCpu.user + abCpu.system) / 1e6, peak_mb: Math.round(process.memoryUsage().rss / 1e6 * 10) / 10 });
        if (baseCo) {
          // The base kept, so the next A/B against this commit runs only its head (--base-receipt).
          const dir = resolve(opts.saveBase ?? join(opts.root, ".runs", "exposure-ab", "receipts", `${baseCo.sha.slice(0, 12)}-${filterTag(filter.mods, filter.type)}`));
          saveReceipt(dir, { ref: opts.base, sha: baseCo.sha }, baseRuns, filter);
          log(`base receipt kept: ${dir} (next time: --base-receipt ${dir})`);
        }

        report = buildReport(
          receipt ? "receipt" : "git",
          receipt
            ? { ref: receipt.base.ref, sha: baseSha, label: `receipt ${receipt.source}${baseSha ? ` (${baseSha.slice(0, 8)})` : ""}` }
            : { ref: opts.base, sha: baseCo!.sha, label: `${opts.base} (${baseCo!.sha.slice(0, 8)})` },
          { ref: opts.head ?? "HEAD", sha: headSha, label: headLabel },
          comparisons,
          (performance.now() - started) / 1000,
        );
      } finally {
        process.off("SIGINT", onSignal);
        process.off("SIGTERM", onSignal);
        log("cleaning up temporary worktree ...");
        cleanupAll();
      }
    }

    if (opts.out) {
      const outPath = resolve(opts.out);
      mkdirSync(dirname(outPath), { recursive: true });
      writeFileSync(outPath, JSON.stringify(report, null, 2) + "\n", "utf8");
      log(`wrote ${outPath}`);
    }
    if (opts.json) {
      process.stdout.write(JSON.stringify(report, null, 2) + "\n");
    } else {
      process.stdout.write(formatReport(report) + "\n");
    }
    return report.totals.regressed > 0 && !opts.noFail ? 1 : 0;
  } catch (error) {
    process.stderr.write(`exposure-ab: ${error instanceof Error ? error.message : String(error)}\n`);
    return error instanceof CliError ? error.exitCode : 2;
  }
}

if (import.meta.main) {
  process.exit(await main());
}
