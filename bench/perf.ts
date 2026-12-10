// Permanent stage-timing JSONL reader, breakdown printer, and run-to-run diff tool (`mmt dev perf`).
import { appendFileSync, existsSync, mkdirSync, readFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";

export const ROOT = resolve(import.meta.dir, "..");

export type StageEvent = {
  run: string;
  cmd?: string;
  stage: string;
  parent?: string;
  ms: number;
  bytes_in: number;
  bytes_out: number;
  items: number;
  cpu_s: number;
  peak_mb: number;
  ts?: string;
};

export function defaultPerfLog(root = ROOT): string {
  return process.env.MMT_PERF_LOG || join(root, ".runs", "perf", "stages.jsonl");
}

export function emitStage(event: StageEvent, logPath = defaultPerfLog()): void {
  try {
    mkdirSync(dirname(logPath), { recursive: true });
    const row: StageEvent = {
      run: event.run,
      ...(event.cmd ? { cmd: event.cmd } : {}),
      stage: event.stage,
      ...(event.parent ? { parent: event.parent } : {}),
      ms: Math.round(event.ms * 10) / 10,
      bytes_in: Math.round(event.bytes_in),
      bytes_out: Math.round(event.bytes_out),
      items: Math.round(event.items),
      cpu_s: Math.round(event.cpu_s * 1000) / 1000,
      peak_mb: Math.round(event.peak_mb * 10) / 10,
      ts: event.ts ?? new Date().toISOString(),
    };
    appendFileSync(logPath, JSON.stringify(row) + "\n", "utf8");
  } catch {
    // Never fail a user or test command because a perf log path is read-only.
  }
}

export function readEvents(logPath = defaultPerfLog()): StageEvent[] {
  if (!existsSync(logPath)) return [];
  const out: StageEvent[] = [];
  for (const line of readFileSync(logPath, "utf8").split(/\r?\n/)) {
    const trimmed = line.trim();
    if (!trimmed.startsWith("{")) continue;
    try {
      const parsed = JSON.parse(trimmed) as StageEvent;
      if (typeof parsed.run === "string" && typeof parsed.stage === "string" && typeof parsed.ms === "number") {
        out.push(parsed);
      }
    } catch {
      // Ignore partial lines from killed runs.
    }
  }
  return out;
}

export type RunSummary = {
  run: string;
  cmd: string;
  ts: string;
  stages: StageEvent[];
  totalMs: number;
  totalCpuS: number;
  peakMb: number;
};

export function groupRuns(events: StageEvent[]): RunSummary[] {
  const byRun = new Map<string, StageEvent[]>();
  for (const ev of events) {
    const list = byRun.get(ev.run);
    if (list) list.push(ev);
    else byRun.set(ev.run, [ev]);
  }
  const runs: RunSummary[] = [];
  for (const [run, stages] of byRun) {
    const cmd = stages.find((s) => s.cmd)?.cmd ?? run.split("-")[0] ?? "unknown";
    const ts = stages.at(-1)?.ts ?? "";
    const total = stages.find((s) => s.stage === "total");
    const totalMs = total ? total.ms : stages.filter((s) => !s.parent).reduce((a, b) => a + b.ms, 0);
    const totalCpuS = total ? total.cpu_s : stages.filter((s) => !s.parent).reduce((a, b) => a + b.cpu_s, 0);
    const peakMb = stages.reduce((m, s) => Math.max(m, s.peak_mb || 0), 0);
    runs.push({ run, cmd, ts, stages, totalMs, totalCpuS, peakMb });
  }
  return runs;
}

export type StageDiff = {
  stage: string;
  parent?: string;
  beforeMs: number | null;
  afterMs: number | null;
  deltaMs: number | null;
  speedup: number | null;
  beforeCpuS: number | null;
  afterCpuS: number | null;
  afterBytesIn: number;
  afterBytesOut: number;
  afterItems: number;
  afterPeakMb: number;
};

export function diffRuns(before: RunSummary | null, after: RunSummary): StageDiff[] {
  const bMap = new Map<string, StageEvent>();
  for (const s of before?.stages ?? []) bMap.set(s.stage, s);
  const aMap = new Map<string, StageEvent>();
  for (const s of after.stages) aMap.set(s.stage, s);
  const keys = [...new Set([...after.stages.map((s) => s.stage), ...(before?.stages.map((s) => s.stage) ?? [])])];
  return keys.map((stage) => {
    const b = bMap.get(stage);
    const a = aMap.get(stage);
    const beforeMs = b ? b.ms : null;
    const afterMs = a ? a.ms : null;
    const deltaMs = beforeMs !== null && afterMs !== null ? Math.round((afterMs - beforeMs) * 10) / 10 : null;
    const speedup = beforeMs !== null && afterMs !== null && afterMs > 0 ? Math.round((beforeMs / afterMs) * 100) / 100 : null;
    return {
      stage,
      parent: a?.parent ?? b?.parent,
      beforeMs,
      afterMs,
      deltaMs,
      speedup,
      beforeCpuS: b ? b.cpu_s : null,
      afterCpuS: a ? a.cpu_s : null,
      afterBytesIn: a?.bytes_in ?? 0,
      afterBytesOut: a?.bytes_out ?? 0,
      afterItems: a?.items ?? 0,
      afterPeakMb: a?.peak_mb ?? 0,
    };
  });
}

function fmtBytes(n: number): string {
  if (!n) return "-";
  if (n >= 1e9) return `${(n / 1e9).toFixed(2)}G`;
  if (n >= 1e6) return `${(n / 1e6).toFixed(1)}M`;
  if (n >= 1e3) return `${(n / 1e3).toFixed(1)}K`;
  return `${n}B`;
}

function fmtMs(ms: number | null): string {
  if (ms === null) return "-";
  return ms >= 1000 ? `${(ms / 1000).toFixed(2)}s` : `${ms.toFixed(1)}ms`;
}

export function formatBreakdown(after: RunSummary, before: RunSummary | null): string {
  const rows = diffRuns(before, after);
  const lines = [
    `perf: ${after.cmd} run ${after.run}` + (before ? ` vs ${before.run}` : " (first recorded run)"),
    `  total: ${fmtMs(after.totalMs)} wall, ${after.totalCpuS.toFixed(2)} CPU-s, ${after.peakMb.toFixed(0)} MB peak` +
      (before ? ` (was ${fmtMs(before.totalMs)}, ${before.totalCpuS.toFixed(2)} CPU-s, ${(before.totalMs / Math.max(0.1, after.totalMs)).toFixed(2)}x wall)` : ""),
    "",
  ];
  const header = ["Stage", "Now", ...(before ? ["Prev", "Gain"] : []), "CPU-s", "In", "Out", "Items", "PeakMB"];
  const cells = rows.map((r) => [
    (r.parent ? "  " : "") + r.stage,
    fmtMs(r.afterMs),
    ...(before ? [fmtMs(r.beforeMs), r.speedup ? `${r.speedup.toFixed(2)}x` : "-"] : []),
    r.afterCpuS !== null && r.afterCpuS > 0 ? r.afterCpuS.toFixed(2) : "-",
    fmtBytes(r.afterBytesIn),
    fmtBytes(r.afterBytesOut),
    r.afterItems ? String(r.afterItems) : "-",
    r.afterPeakMb ? r.afterPeakMb.toFixed(0) : "-",
  ]);
  const widths = header.map((h, i) => Math.max(h.length, ...cells.map((c) => c[i].length)));
  const fmt = (row: string[]) => row.map((c, i) => (i === 0 ? c.padEnd(widths[i]) : c.padStart(widths[i]))).join("  ");
  lines.push(fmt(header), widths.map((w) => "-".repeat(w)).join("  "), ...cells.map(fmt));
  return lines.join("\n");
}

const HELP = `Usage: mmt dev perf [--cmd NAME] [--log FILE] [--diff RUN_A RUN_B] [--list] [--json]
Prints the stage timing breakdown of the latest recorded run and diffs it against the previous run.`;

export function main(argv = process.argv.slice(2)): number {
  if (argv.includes("-h") || argv.includes("--help")) {
    console.log(HELP);
    return 0;
  }
  let cmd: string | undefined;
  let logPath = defaultPerfLog();
  let list = false;
  let json = false;
  let diffPair: [string, string] | undefined;
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    if (a === "--cmd") cmd = argv[++i];
    else if (a === "--log") logPath = resolve(argv[++i]);
    else if (a === "--list") list = true;
    else if (a === "--json") json = true;
    else if (a === "--diff") diffPair = [argv[++i], argv[++i]];
    else {
      console.error(`Unknown option ${a}. Try mmt dev perf --help.`);
      return 2;
    }
  }
  const all = groupRuns(readEvents(logPath));
  const runs = cmd ? all.filter((r) => r.cmd === cmd) : all;
  if (!runs.length) {
    console.error(`No perf runs recorded in ${logPath}${cmd ? ` for --cmd ${cmd}` : ""}.`);
    return 1;
  }
  if (list) {
    if (json) console.log(JSON.stringify(runs.map(({ run, cmd: c, ts, totalMs, totalCpuS, peakMb }) => ({ run, cmd: c, ts, totalMs, totalCpuS, peakMb })), null, 2));
    else for (const r of runs.slice(-20)) console.log(`${r.run}  ${r.cmd.padEnd(12)}  ${fmtMs(r.totalMs).padStart(9)}  ${r.totalCpuS.toFixed(2).padStart(7)} CPU-s  ${r.peakMb.toFixed(0).padStart(5)} MB  ${r.ts}`);
    return 0;
  }
  let before: RunSummary | null;
  let after: RunSummary;
  if (diffPair) {
    const a = all.find((r) => r.run === diffPair![0]);
    const b = all.find((r) => r.run === diffPair![1]);
    if (!a || !b) {
      console.error(`Run not found in ${logPath}: ${!a ? diffPair[0] : diffPair[1]}`);
      return 2;
    }
    before = a;
    after = b;
  } else {
    after = runs[runs.length - 1];
    before = runs.slice(0, -1).reverse().find((r) => r.cmd === after.cmd) ?? null;
  }
  if (json) console.log(JSON.stringify({ after, before, diff: diffRuns(before, after) }, null, 2));
  else console.log(formatBreakdown(after, before));
  return 0;
}

if (import.meta.main) {
  process.exit(main());
}
