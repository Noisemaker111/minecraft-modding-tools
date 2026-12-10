// Unit tests for permanent stage-timing JSONL emitter, breakdown formatter, and run-to-run diff (bench/perf.ts).
import { afterAll, expect, test } from "bun:test";
import { mkdtempSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { diffRuns, emitStage, formatBreakdown, groupRuns, readEvents } from "./perf.ts";

const dir = mkdtempSync(join(tmpdir(), "mmt-perf-test-"));
afterAll(() => rmSync(dir, { recursive: true, force: true }));

test("emits JSONL stage events, groups runs, and computes wall and CPU speedups", () => {
  const log = join(dir, "stages.jsonl");
  emitStage({ run: "jp-1", cmd: "jarport", stage: "releases_read", ms: 4000, bytes_in: 50_000_000, bytes_out: 0, items: 2, cpu_s: 6.5, peak_mb: 900 }, log);
  emitStage({ run: "jp-1", cmd: "jarport", stage: "total", ms: 10000, bytes_in: 50_000_000, bytes_out: 10_000_000, items: 10, cpu_s: 40.0, peak_mb: 1200 }, log);
  emitStage({ run: "jp-2", cmd: "jarport", stage: "releases_read", ms: 400, bytes_in: 5_000_000, bytes_out: 0, items: 2, cpu_s: 0.5, peak_mb: 250 }, log);
  emitStage({ run: "jp-2", cmd: "jarport", stage: "total", ms: 1000, bytes_in: 5_000_000, bytes_out: 1_000_000, items: 10, cpu_s: 3.0, peak_mb: 300 }, log);

  const runs = groupRuns(readEvents(log));
  expect(runs.length).toBe(2);
  expect(runs[0].totalMs).toBe(10000);
  expect(runs[1].totalMs).toBe(1000);

  const diff = diffRuns(runs[0], runs[1]);
  const total = diff.find((d) => d.stage === "total")!;
  expect(total.speedup).toBe(10);
  expect(total.deltaMs).toBe(-9000);

  const text = formatBreakdown(runs[1], runs[0]);
  expect(text).toContain("10.00x");
  expect(text).toContain("releases_read");
});
