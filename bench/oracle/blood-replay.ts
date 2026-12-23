#!/usr/bin/env bun
/**
 * Replay an MMT Java reference compiled-proof transcript (`calls.tsv` + `replay.json` + `classes/`)
 * directly against the Blood JVM (`mc-hyper/blood-jvm`), validating MMT contract hashes,
 * classfile digests, exact return/exception parity, and failing negative controls.
 *
 * Usage:
 *   mmt dev oracle blood-replay <COMPILED_RUN_DIR> [--server-bin <blood-jvm>] [--aot-cache <dir>] [--limit N] [--json]
 */
import assert from "node:assert/strict";
import { mkdtempSync, readFileSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join, resolve } from "node:path";
import { checkContracts, hash, replayClasses } from "./evidence.ts";
import { bloodTargets } from "./workspace.ts";

export interface CompiledCallRow {
  owner: string;
  method: string;
  descriptor: string;
  inputs: string[];
  expected: string;
  state: string;
}

export interface ParsedBloodResult {
  kind: "int" | "long" | "float" | "double" | "str" | "void" | "null" | "ref" | "throws" | "error";
  value: string;
  raw: string;
}

export interface BloodReplaySummary {
  runDir: string;
  binary: string;
  checked: number;
  matched: number;
  mismatched: number;
  skipped: number;
  controlsRejected: string[];
  firstMismatch: string | null;
}

export function parseCallsTsv(text: string): CompiledCallRow[] {
  return text
    .trimEnd()
    .split(/\r?\n/)
    .filter(Boolean)
    .map((line) => {
      const [owner, method, descriptor, inputRaw, expected, state] = line.split("\t");
      assert(owner && method && descriptor && expected !== undefined, `Malformed calls.tsv row: ${line}`);
      const inputs = inputRaw ? inputRaw.split(",").filter((x) => x.length > 0) : [];
      return { owner, method, descriptor, inputs, expected, state: state ?? "-" };
    });
}

/** Parse `blood-jvm run-jar` output line (`RESULT ... => int(42)` or `RUN_FAIL: UncaughtException(...)`). */
export function parseBloodJvmResult(stdout: string, stderr: string, exitCode: number): ParsedBloodResult {
  const combined = `${stdout}\n${stderr}`.trim();
  const res = /^RESULT\s+\S+\s+=>\s+(.+?)\s+\|/m.exec(combined);
  if (res && exitCode === 0) {
    const val = res[1].trim();
    if (val === "void") return { kind: "void", value: "void", raw: combined };
    if (val === "null") return { kind: "null", value: "null", raw: combined };
    const m = /^(int|long|float|double)\(([^)]+)\)$/.exec(val);
    if (m) return { kind: m[1] as ParsedBloodResult["kind"], value: m[2], raw: combined };
    const s = /^str\("(.*)"\)$/.exec(val);
    if (s) return { kind: "str", value: s[1], raw: combined };
    return { kind: "ref", value: val, raw: combined };
  }
  const fail = /^RUN_FAIL:\s*(.+)$/m.exec(combined)?.[1]?.trim();
  if (fail) {
    const exc = /UncaughtException\(([^:)\s]+)/.exec(fail);
    if (exc) return { kind: "throws", value: exc[1].replaceAll(".", "/"), raw: combined };
    if (/Arithmetic\(/.test(fail)) return { kind: "throws", value: "java/lang/ArithmeticException", raw: combined };
    if (/NullPointer\(/.test(fail)) return { kind: "throws", value: "java/lang/NullPointerException", raw: combined };
    if (/ArrayIndexOutOfBounds\(/.test(fail)) return { kind: "throws", value: "java/lang/ArrayIndexOutOfBoundsException", raw: combined };
    return { kind: "error", value: fail, raw: combined };
  }
  return { kind: "error", value: combined.split(/\r?\n/)[0] ?? `exit ${exitCode}`, raw: combined };
}

/** Compare one Java reference row against a parsed Blood JVM result. */
export function compareBloodReplayRow(row: CompiledCallRow, actual: ParsedBloodResult): { ok: boolean; detail: string } {
  if (row.expected.startsWith("throws:")) {
    const wantExc = row.expected.slice("throws:".length);
    if (actual.kind === "throws" && actual.value === wantExc) {
      return { ok: true, detail: `matched throw ${wantExc}` };
    }
    return { ok: false, detail: `expected ${row.expected}, got ${actual.kind}:${actual.value}` };
  }
  if (row.expected === "void") {
    return actual.kind === "void"
      ? { ok: true, detail: "matched void" }
      : { ok: false, detail: `expected void, got ${actual.kind}:${actual.value}` };
  }
  if ((actual.kind === "int" || actual.kind === "long" || actual.kind === "str") && actual.value === row.expected) {
    return { ok: true, detail: `matched ${actual.kind}(${actual.value})` };
  }
  return { ok: false, detail: `expected ${row.expected}, got ${actual.kind}:${actual.value}` };
}

export function isDirectlyReplayableRow(row: CompiledCallRow): boolean {
  // Stateless static int-argument calls with primitive/void return can be invoked directly via `blood-jvm run-jar`.
  return /^\(I*\)(I|J|V)$/.test(row.descriptor) && !row.state.startsWith("fields:");
}

export function replayTranscriptOnBlood(
  runDir: string,
  opts: { serverBin?: string; aotCache?: string; limit?: number } = {},
): BloodReplaySummary {
  const absRun = resolve(runDir);
  const targets = bloodTargets({ serverBin: opts.serverBin });
  assert(targets.bloodJvmBin, "No blood-jvm binary found. Pass --server-bin or set MC_HYPER_BLOOD_JVM.");

  const receipt = JSON.parse(readFileSync(join(absRun, "replay.json"), "utf8")) as {
    inputs?: Record<string, string>;
    oracleSha256: string;
    classes?: Record<string, string>;
    controls?: string[];
  };
  if (receipt.inputs) checkContracts(receipt.inputs);

  const callsBytes = readFileSync(join(absRun, "calls.tsv"));
  assert.equal(hash(callsBytes), receipt.oracleSha256, "Transcript calls.tsv hash mismatch");
  const rows = parseCallsTsv(callsBytes.toString("utf8"));

  const classesDir = join(absRun, "classes");
  const actualClasses = replayClasses(classesDir);
  if (receipt.classes) assert.deepEqual(actualClasses, receipt.classes, "Compiled replay classes changed");

  const temp = mkdtempSync(join(tmpdir(), "mmt-blood-replay-"));
  try {
    const jarPath = join(temp, "replay.jar");
    const pack = Bun.spawnSync(["jar", "cf", jarPath, ...Object.keys(actualClasses)], { cwd: classesDir, windowsHide: true });
    assert(pack.success, pack.stderr.toString());

    const invoke = (row: CompiledCallRow) => {
      const cmd = [
        targets.bloodJvmBin!,
        "run-jar",
        jarPath,
        row.owner,
        row.method,
        row.descriptor,
        ...row.inputs,
        ...(opts.aotCache ? ["--aot-cache", opts.aotCache] : []),
      ];
      const p = Bun.spawnSync(cmd, { stdout: "pipe", stderr: "pipe", windowsHide: true, timeout: 30_000 });
      return parseBloodJvmResult(p.stdout.toString(), p.stderr.toString(), p.exitCode ?? 1);
    };

    const replayable = rows.filter(isDirectlyReplayableRow);
    const selected = opts.limit ? replayable.slice(0, opts.limit) : replayable;
    let matched = 0;
    let mismatched = 0;
    let firstMismatch: string | null = null;

    for (const row of selected) {
      const res = invoke(row);
      const cmp = compareBloodReplayRow(row, res);
      if (cmp.ok) {
        matched++;
      } else {
        mismatched++;
        firstMismatch ??= `${row.owner}.${row.method}${row.descriptor}(${row.inputs.join(",")}): ${cmp.detail}`;
      }
    }

    // Negative controls: verify mutated expected return/exception rows fail comparison.
    const controlsRejected: string[] = [];
    const firstInt = selected.find((r) => /^-?\d+$/.test(r.expected));
    if (firstInt) {
      const mutated: CompiledCallRow = { ...firstInt, expected: String(Number(firstInt.expected) ^ 1) };
      const res = invoke(firstInt);
      assert(!compareBloodReplayRow(mutated, res).ok, "Negative control wrong-return must be rejected");
      controlsRejected.push("wrong-return");
    }
    const firstThrow = selected.find((r) => r.expected.startsWith("throws:"));
    if (firstThrow) {
      const mutated: CompiledCallRow = { ...firstThrow, expected: "throws:java/lang/UnsupportedOperationException" };
      const res = invoke(firstThrow);
      assert(!compareBloodReplayRow(mutated, res).ok, "Negative control wrong-exception must be rejected");
      controlsRejected.push("wrong-exception");
    }

    return {
      runDir: absRun,
      binary: targets.bloodJvmBin,
      checked: selected.length,
      matched,
      mismatched,
      skipped: rows.length - selected.length,
      controlsRejected,
      firstMismatch,
    };
  } finally {
    rmSync(temp, { recursive: true, force: true });
  }
}

if (import.meta.main) {
  const args = Bun.argv.slice(2);
  if (!args.length || args.includes("--help") || args.includes("-h")) {
    console.log("Usage: mmt dev oracle blood-replay <COMPILED_RUN_DIR> [--server-bin <exe>] [--aot-cache <dir>] [--limit N] [--json]");
    process.exit(0);
  }
  let runDir = "";
  let serverBin: string | undefined;
  let aotCache: string | undefined;
  let limit: number | undefined;
  let json = false;
  for (let i = 0; i < args.length; i++) {
    const a = args[i];
    if (a === "--server-bin") serverBin = args[++i];
    else if (a === "--aot-cache") aotCache = args[++i];
    else if (a === "--limit") limit = Number(args[++i]);
    else if (a === "--json") json = true;
    else if (!runDir) runDir = a;
    else throw Error(`Unexpected argument: ${a}`);
  }
  assert(runDir, "Missing COMPILED_RUN_DIR");
  const summary = replayTranscriptOnBlood(runDir, { serverBin, aotCache, limit });
  if (json) {
    console.log(JSON.stringify(summary, null, 2));
  } else {
    console.log(
      `blood-replay matched=${summary.matched}/${summary.checked} mismatched=${summary.mismatched} skipped=${summary.skipped} controls=[${summary.controlsRejected.join(",")}]`,
    );
    if (summary.firstMismatch) console.error(`first mismatch: ${summary.firstMismatch}`);
  }
  process.exit(summary.mismatched === 0 ? 0 : 1);
}
