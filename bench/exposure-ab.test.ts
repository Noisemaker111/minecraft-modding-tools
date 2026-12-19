/**
 * Checks bench/exposure-ab.ts: A/B jars summary diffs, CLI flags, regression exit codes, bad pair / missing ref errors,
 * detached worktree cleanup, and shallow-checkout isolated fetch fallback.
 * Run: bun test bench/exposure-ab.test.ts
 */
import { expect, test } from "bun:test";
import { existsSync, mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import {
  buildReport,
  CliError,
  diffJarsSummaries,
  formatReport,
  type JarsSummary,
  parseArgs,
  parsePairs,
  parseRelativeRef,
  prepareCheckout,
  ROOT,
  sweepStaleRuns,
  validateJarsSummary,
} from "./exposure-ab.ts";

test("a concurrent sweep preserves an active run before its PID marker is ready", () => {
  const root = mkdtempSync(join(tmpdir(), "exposure-ab-sweep-"));
  try {
    const active = join(root, ".runs", "exposure-ab", `run-${process.pid}-starting`);
    mkdirSync(active, { recursive: true });
    sweepStaleRuns(root);
    expect(existsSync(active)).toBe(true);
    writeFileSync(join(active, "pid"), "");
    sweepStaleRuns(root);
    expect(existsSync(active)).toBe(true);
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
});

function makeSummary(overrides: Partial<JarsSummary> = {}): JarsSummary {
  return {
    loader: "fabric",
    from: "1.21.1",
    to: "1.21.2",
    modsRead: 3,
    modsThatLink: 1,
    modsThatLinkAndData: 1,
    brokenUses: 3,
    loaderUses: 0,
    links: ["keep--keep-1.0.jar"],
    unreadable: {},
    verdicts: {
      "keep--keep-1.0.jar": { left: [], types: [], ported: "aaa1" },
      "gain--gain-1.0.jar": { left: ["call: net.minecraft.Old.foo()V"], types: ["call, game: linked"], ported: "bbb1" },
      "partial--partial-1.0.jar": {
        left: ["call: net.minecraft.Old.foo()V", "field: net.minecraft.Old.x"],
        types: ["call, game: linked", "field, game: gone"],
        ported: "ccc1",
      },
    },
    top: [
      { member: "call: net.minecraft.Old.foo()V", mods: 2, part: "game", game: "linked" },
      { member: "field: net.minecraft.Old.x", mods: 1, part: "game", game: "gone" },
    ],
    types: [
      { type: "call, game: linked", finishes: 1, mods: 2, references: 1, examples: ["call: net.minecraft.Old.foo()V"] },
      { type: "field, game: gone", finishes: 0, mods: 1, references: 1, examples: ["field: net.minecraft.Old.x"] },
    ],
    ...overrides,
  };
}

function runCli(args: string[]): { exitCode: number; stdout: string; stderr: string } {
  const proc = Bun.spawnSync([process.execPath, join(ROOT, "bench", "exposure-ab.ts"), ...args], {
    cwd: ROOT,
    stdout: "pipe",
    stderr: "pipe",
  });
  return {
    exitCode: proc.exitCode,
    stdout: proc.stdout.toString(),
    stderr: proc.stderr.toString(),
  };
}

async function runCliAsync(args: string[]): Promise<{ exitCode: number; stdout: string; stderr: string }> {
  const proc = Bun.spawn([process.execPath, join(ROOT, "bench", "exposure-ab.ts"), ...args], {
    cwd: ROOT,
    stdout: "pipe",
    stderr: "pipe",
  });
  const [stdout, stderr, exitCode] = await Promise.all([new Response(proc.stdout).text(), new Response(proc.stderr).text(), proc.exited]);
  return { exitCode, stdout, stderr };
}

function git(args: string[], cwd: string): string {
  const proc = Bun.spawnSync(["git", "-c", "user.name=Test", "-c", "user.email=test@example.com", "-c", "commit.gpgsign=false", ...args], { cwd, stdout: "pipe", stderr: "pipe" });
  if (proc.exitCode !== 0) {
    throw new Error(`git ${args.join(" ")} failed in ${cwd}: ${proc.stderr.toString()}`);
  }
  return proc.stdout.toString().trim();
}

test("diffJarsSummaries reports newly linked, regressed, broken-ref deltas, and unblocked/remaining blockers", () => {
  const before = makeSummary();
  const after = makeSummary({
    modsThatLink: 1,
    modsThatLinkAndData: 1,
    brokenUses: 2,
    links: ["gain--gain-1.0.jar"],
    verdicts: {
      "keep--keep-1.0.jar": { left: ["call: net.minecraft.Boom.fail()V"], types: ["call, game: gone"], ported: "aaa2" },
      "gain--gain-1.0.jar": { left: [], types: [], ported: "bbb2" },
      "partial--partial-1.0.jar": { left: ["field: net.minecraft.Old.x"], types: ["field, game: gone"], ported: "ccc2" },
    },
    top: [
      { member: "call: net.minecraft.Boom.fail()V", mods: 1, part: "game", game: "gone" },
      { member: "field: net.minecraft.Old.x", mods: 1, part: "game", game: "gone" },
    ],
  });

  const diff = diffJarsSummaries(before, after);
  expect(diff.newlyLinked).toEqual(["gain--gain-1.0.jar"]);
  expect(diff.newlyLinkedSlugs).toEqual(["gain"]);
  expect(diff.regressed).toHaveLength(1);
  expect(diff.regressed[0].slug).toBe("keep");
  expect(diff.regressed[0].newRefs).toEqual(["call: net.minecraft.Boom.fail()V"]);
  expect(diff.brokenUses).toEqual({ before: 3, after: 2, delta: -1 });
  expect(diff.refsChanged).toEqual([{ mod: "partial--partial-1.0.jar", slug: "partial", before: 2, after: 1, delta: -1 }]);
  expect(diff.unblockedBlockers[0]).toMatchObject({ member: "call: net.minecraft.Old.foo()V", before: 2, after: 0, delta: -2 });
  expect(diff.newBlockers[0]).toMatchObject({ member: "call: net.minecraft.Boom.fail()V", before: 0, after: 1, delta: 1 });
  expect(diff.remainingBlockers.map((b) => b.member)).toContain("field: net.minecraft.Old.x");

  const report = buildReport("files", { ref: "a.json", label: "a.json" }, { ref: "b.json", label: "b.json" }, [diff], 0.1);
  const text = formatReport(report);
  expect(text).toContain("REGRESSED (1): keep");
  expect(text).toContain("Newly linked (1): gain");
  expect(text).toContain("FAIL: 1 regressed mod(s) stopped linking");
});

test("a previously linked mod that becomes unreadable counts as a regression", () => {
  const before = makeSummary();
  const after = makeSummary({
    modsRead: 2,
    modsThatLink: 0,
    modsThatLinkAndData: 0,
    links: [],
    unreadable: { "keep--keep-1.0.jar": "ZipException: truncated" },
    verdicts: {
      "gain--gain-1.0.jar": { left: ["call: net.minecraft.Old.foo()V"], types: ["call, game: linked"], ported: "bbb1" },
      "partial--partial-1.0.jar": { left: ["call: net.minecraft.Old.foo()V", "field: net.minecraft.Old.x"], types: [], ported: "ccc1" },
    },
  });
  const diff = diffJarsSummaries(before, after);
  expect(diff.regressed).toHaveLength(1);
  expect(diff.regressed[0].slug).toBe("keep");
  expect(diff.regressed[0].reason).toContain("ZipException");
});

test("CLI --before/--after exits 0 on gains, exits 1 on regressions, and emits valid --json", () => {
  const dir = mkdtempSync(join(tmpdir(), "exposure-ab-files-"));
  try {
    const beforePath = join(dir, "before.json");
    const afterGainPath = join(dir, "after-gain.json");
    const afterRegPath = join(dir, "after-reg.json");
    const outPath = join(dir, "report.json");

    writeFileSync(beforePath, JSON.stringify(makeSummary()));
    writeFileSync(
      afterGainPath,
      JSON.stringify(
        makeSummary({
          modsThatLink: 2,
          modsThatLinkAndData: 2,
          brokenUses: 1,
          links: ["gain--gain-1.0.jar", "keep--keep-1.0.jar"],
          verdicts: {
            "keep--keep-1.0.jar": { left: [], types: [], ported: "aaa1" },
            "gain--gain-1.0.jar": { left: [], types: [], ported: "bbb2" },
            "partial--partial-1.0.jar": { left: ["field: net.minecraft.Old.x"], types: ["field, game: gone"], ported: "ccc2" },
          },
        }),
      ),
    );
    writeFileSync(
      afterRegPath,
      JSON.stringify(
        makeSummary({
          modsThatLink: 0,
          modsThatLinkAndData: 0,
          brokenUses: 4,
          links: [],
          verdicts: {
            "keep--keep-1.0.jar": { left: ["call: net.minecraft.Regressed.x()V"], types: ["call, game: gone"], ported: "aaa2" },
            "gain--gain-1.0.jar": { left: ["call: net.minecraft.Old.foo()V"], types: ["call, game: linked"], ported: "bbb1" },
            "partial--partial-1.0.jar": {
              left: ["call: net.minecraft.Old.foo()V", "field: net.minecraft.Old.x"],
              types: ["call, game: linked", "field, game: gone"],
              ported: "ccc1",
            },
          },
        }),
      ),
    );

    const gain = runCli(["--before", beforePath, "--after", afterGainPath]);
    expect(gain.exitCode).toBe(0);
    expect(gain.stdout).toContain("1/3 -> 2/3 (+1)");
    expect(gain.stdout).toContain("3 -> 1 (-2)");
    expect(gain.stdout).toContain("PASS: +1 newly linked, 0 regressed");

    const gainJson = runCli(["--before", beforePath, "--after", afterGainPath, "--json", "--out", outPath]);
    expect(gainJson.exitCode).toBe(0);
    const parsed = JSON.parse(gainJson.stdout);
    expect(parsed.mode).toBe("files");
    expect(parsed.totals.newlyLinked).toBe(1);
    expect(parsed.totals.regressed).toBe(0);
    expect(parsed.totals.brokenDelta).toBe(-2);
    expect(JSON.parse(readFileSync(outPath, "utf8")).totals.newlyLinked).toBe(1);

    const reg = runCli(["--before", beforePath, "--after", afterRegPath]);
    expect(reg.exitCode).toBe(1);
    expect(reg.stdout).toContain("REGRESSION");
    expect(reg.stdout).toContain("FAIL: 1 regressed mod(s) stopped linking");

    const regNoFail = runCli(["--before", beforePath, "--after", afterRegPath, "--no-fail", "--json"]);
    expect(regNoFail.exitCode).toBe(0);
    expect(JSON.parse(regNoFail.stdout).totals.regressed).toBe(1);

    // Non-jars JSON fails cleanly with exit 2.
    const loadPath = join(dir, "load.json");
    writeFileSync(loadPath, JSON.stringify({ loader: "fabric", from: "1.21.1", to: "1.21.2", verdicts: { "a.jar": "loaded" }, client: {} }));
    const wrong = runCli(["--before", beforePath, "--after", loadPath]);
    expect(wrong.exitCode).toBe(2);
    expect(wrong.stderr).toContain("load/start-check summary");
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
});

test("parseArgs supports --only alias and parsePairs validates loaders, releases, and pins", () => {
  const opts = parseArgs(["--base", "HEAD~1", "--only", "fabric:1.21.1:1.21.2", "--mods", "creativecore,modmenu", "--json"]);
  expect(opts.base).toBe("HEAD~1");
  expect(opts.pairsRaw).toEqual(["fabric:1.21.1:1.21.2"]);
  expect(opts.mods).toBe("creativecore,modmenu");
  expect(opts.json).toBe(true);

  expect(parsePairs(["fabric:1.21.1:1.21.2,neoforge:1.21.1:1.21.2"])).toEqual([
    { loader: "fabric", from: "1.21.1", to: "1.21.2" },
    { loader: "neoforge", from: "1.21.1", to: "1.21.2" },
  ]);
  // LOADER:FROM resolves to the next indexed release.
  expect(parsePairs(["fabric:1.21.1"])).toEqual([{ loader: "fabric", from: "1.21.1", to: "1.21.2" }]);

  for (const bad of ["forge:1.21.1:1.21.2", "fabric:1.21.1:99.9", "fabric:1.21.1:1.21.1", "garbage", "fabric:0.1:1.21.2"]) {
    expect(() => parsePairs([bad])).toThrow(CliError);
  }
  expect(() => validateJarsSummary({ total: {}, updates: [] }, "all.json")).toThrow(CliError);
  // A receipt is the base; --affected runs only against one (a base commit's porter has no --affected).
  expect(parseArgs(["--base-receipt", "r", "--affected"]).affected).toBe(true);
  for (const bad of [["--base-receipt", "r", "--base", "x"], ["--pairs", "fabric:1.21.1", "--affected"], ["--base-receipt", "r", "--affected", "--mods", "a"],
    ["--before", "a", "--after", "b", "--base-receipt", "r"]]) {
    expect(() => parseArgs(bad)).toThrow(CliError);
  }
  expect(parseRelativeRef("HEAD~1")).toEqual({ base: "HEAD", steps: 1 });
  expect(parseRelativeRef("HEAD^^~2")).toEqual({ base: "HEAD", steps: 4 });
  expect(parseRelativeRef("origin/main")).toBeNull();
});

test("worktree lifecycle, missing ref error, shallow fallback, and end-to-end A/B run leave zero temp worktrees", async () => {
  const root = mkdtempSync(join(tmpdir(), "exposure-ab-git-"));
  const repo = join(root, "repo");
  const shallow = join(root, "shallow");
  mkdirSync(repo, { recursive: true });
  try {
    git(["init", "--quiet", "-b", "main"], repo);

    // Minimal repo structure with a stub bench/exposure.py whose output depends on a committed state file.
    mkdirSync(join(repo, "bench", "exposure", "mods"), { recursive: true });
    mkdirSync(join(repo, "coverage", "changes"), { recursive: true });
    writeFileSync(
      join(repo, "coverage", "changes", "index.json"),
      JSON.stringify({ allVersions: [{ id: "1.21.1", status: "indexed" }, { id: "1.21.2", status: "indexed" }] }),
    );
    writeFileSync(join(repo, "bench", "exposure", "mods", "fabric-1.21.1.json"), JSON.stringify({ mods: [{ slug: "a" }, { slug: "b" }] }));
    writeFileSync(
      join(repo, "bench", "exposure.py"),
      [
        "import argparse, json, sys",
        "from pathlib import Path",
        "p = argparse.ArgumentParser()",
        "sub = p.add_subparsers(dest='cmd', required=True)",
        "j = sub.add_parser('jars')",
        "j.add_argument('--loader', required=True)",
        "j.add_argument('--from', dest='frm', required=True)",
        "j.add_argument('--to', required=True)",
        "j.add_argument('--out', required=True)",
        "j.add_argument('--mods')",
        "j.add_argument('--type')",
        "j.add_argument('--affected', action='store_true')",
        "a = p.parse_args()",
        "state = (Path(__file__).resolve().parent.parent / 'state.txt').read_text().strip()",
        "sys.stderr.write(f'[  0.1 s] stub state={state}\\n')",
        "only = sorted(a.mods.split(',')) if a.mods else None",
        "mods = [m for m in ['a', 'b'] if not only or m in only]",
        "linked = [f'{m}--{m}.jar' for m in mods] if state == 'after' else []",
        "verdicts = {f'{m}--{m}.jar': {'left': [] if state == 'after' else [f'call: X.{m}()V'], 'types': [], 'ported': state,",
        "                              'codeLeft': 0 if state == 'after' else 1} for m in mods}",
        "summary = {'loader': a.loader, 'from': a.frm, 'to': a.to, 'modsRead': len(mods), 'modsThatLink': len(linked),",
        "           'modsThatLinkAndData': len(linked), 'brokenUses': 0 if state == 'after' else len(mods), 'loaderUses': 0,",
        "           'links': linked, 'unreadable': {}, 'verdicts': verdicts, 'types': [], 'top': [], **({'only': only} if only else {})}",
        "Path(a.out).write_text(json.dumps(summary), encoding='utf-8')",
      ].join("\n") + "\n",
    );
    writeFileSync(join(repo, "state.txt"), "before\n");
    git(["add", "."], repo);
    git(["commit", "-m", "before state"], repo);
    const shaBefore = git(["rev-parse", "HEAD"], repo);

    writeFileSync(join(repo, "state.txt"), "after\n");
    git(["add", "state.txt"], repo);
    git(["commit", "-m", "after state"], repo);

    // 1. Full repo: end-to-end CLI with --base HEAD~1 creates detached worktree, diffs +2, cleans up completely.
    const outJson = join(root, "e2e.json");
    const e2eRun = runCli(["--root", repo, "--base", "HEAD~1", "--pairs", "fabric:1.21.1:1.21.2", "--json", "--out", outJson]);
    expect(e2eRun.exitCode).toBe(0);
    const e2e = JSON.parse(readFileSync(outJson, "utf8"));
    expect(e2e.base.sha).toBe(shaBefore);
    expect(e2e.totals.newlyLinked).toBe(2);
    expect(e2e.totals.regressed).toBe(0);
    expect(e2e.totals.brokenDelta).toBe(-2);
    // Zero leftover temp worktrees in git worktree list or .runs/exposure-ab/.
    const wtList = git(["worktree", "list", "--porcelain"], repo);
    expect(wtList.split(/\r?\n/).filter((l) => l.startsWith("worktree "))).toHaveLength(1);
    const abRuns = join(repo, ".runs", "exposure-ab");
    expect(!existsSync(abRuns) || Bun.spawnSync(["git", "worktree", "list"], { cwd: repo }).stdout.toString().includes("wt-base") === false).toBe(true);

    // 1b. Git mode kept the base as a receipt; --base-receipt reads it and runs only the head: the working tree as it is,
    // an unstaged edit included, and no base worktree.
    const receiptDir = join(repo, ".runs", "exposure-ab", "receipts", `${shaBefore.slice(0, 12)}-all`);
    const kept = JSON.parse(readFileSync(join(receiptDir, "receipt.json"), "utf8"));
    expect(kept.base.sha).toBe(shaBefore);
    expect(kept.files).toEqual({ "fabric:1.21.1:1.21.2": "fabric-1.21.1-1.21.2.json" });
    expect(e2eRun.stderr).toContain(`--base-receipt ${receiptDir}`);
    const someDir = join(root, "receipt-a");
    const fileUrl = `file://${repo.replaceAll("\\", "/")}`;
    // Independent read-only receipt checks + missing-ref check + shallow clone run in parallel.
    const [fromReceipt, fewer, badRun] = await Promise.all([
      runCliAsync(["--root", repo, "--base-receipt", receiptDir, "--json"]),
      runCliAsync(["--root", repo, "--base-receipt", receiptDir, "--mods", "a", "--json"]),
      runCliAsync(["--root", repo, "--base", "no-such-ref-xyz", "--pairs", "fabric:1.21.1:1.21.2"]),
      (async () => {
        const proc = Bun.spawn(["git", "clone", "--quiet", "--depth=1", fileUrl, shallow], { cwd: root, stdout: "pipe", stderr: "pipe" });
        if ((await proc.exited) !== 0) throw new Error(await new Response(proc.stderr).text());
      })(),
    ]);
    expect(fromReceipt.exitCode, fromReceipt.stderr).toBe(0);
    const viaReceipt = JSON.parse(fromReceipt.stdout);
    expect(viaReceipt.mode).toBe("receipt");
    expect(viaReceipt.base.sha).toBe(shaBefore);
    expect(viaReceipt.totals.newlyLinked).toBe(2);
    expect(viaReceipt.pairs[0].seconds.base).toBeUndefined();
    expect(fromReceipt.stderr).not.toContain("creating detached worktree");
    expect(fromReceipt.stderr).toContain("stub state=after");
    // A head run of fewer mods than the receipt holds counts over the mods both ran.
    expect(fewer.exitCode, fewer.stderr).toBe(0);
    const scoped = JSON.parse(fewer.stdout).pairs[0];
    expect(scoped.scoped).toEqual({ before: 2, after: 1 });
    expect(scoped.modsThatLink).toEqual({ before: 0, after: 1, delta: 1 });
    expect(scoped.brokenUses).toEqual({ before: 1, after: 0, delta: -1 });
    expect(scoped.newlyLinked).toEqual(["a--a.jar"]);
    // 2. Missing ref fails cleanly with exit 2 and leaves no worktree.
    expect(badRun.exitCode).toBe(2);
    expect(badRun.stderr).toContain("no-such-ref-xyz");
    expect(git(["worktree", "list", "--porcelain"], repo).split(/\r?\n/).filter((l) => l.startsWith("worktree "))).toHaveLength(1);

    // A receipt of some mods has no base for others; a receipt names its pairs.
    expect(runCli(["--root", repo, "--base", "HEAD~1", "--pairs", "fabric:1.21.1:1.21.2", "--mods", "a", "--save-base", someDir]).exitCode).toBe(0);
    expect(JSON.parse(readFileSync(join(someDir, "receipt.json"), "utf8")).mods).toBe("a");
    const [outside, otherPair, single] = await Promise.all([
      runCliAsync(["--root", repo, "--base-receipt", someDir, "--mods", "b"]),
      runCliAsync(["--root", repo, "--base-receipt", someDir, "--pairs", "fabric:1.21.1:1.21.2,neoforge:1.21.1:1.21.2"]),
      runCliAsync(["--root", repo, "--base-receipt", join(someDir, "fabric-1.21.1-1.21.2.json"), "--json"]),
    ]);
    expect(outside.exitCode).toBe(2);
    expect(outside.stderr).toContain("no base for b");
    expect(otherPair.exitCode).toBe(2);
    // One saved jars summary is a receipt of its pair and mods.
    expect(single.exitCode).toBe(0);
    expect(JSON.parse(single.stdout).pairs[0].newlyLinked).toEqual(["a--a.jar"]);

    // Unstaged edit: the head is the working tree as it is.
    writeFileSync(join(repo, "state.txt"), "before\n");
    const unstaged = runCli(["--root", repo, "--base-receipt", receiptDir, "--json"]);
    expect(unstaged.exitCode).toBe(0);
    expect(JSON.parse(unstaged.stdout).totals.newlyLinked).toBe(0);
    writeFileSync(join(repo, "state.txt"), "after\n");

    // 3. Shallow clone fallback: HEAD~1 cannot rev-parse locally, so prepareCheckout fetches parent into isolated dir.
    const runDir = join(shallow, ".runs", "exposure-ab", "run-test-shallow");
    const prepared = prepareCheckout("HEAD~1", "base", shallow, runDir, () => {});
    try {
      expect(prepared.strategy).toBe("isolated-fetch");
      expect(prepared.sha).toBe(shaBefore);
      expect(readFileSync(join(prepared.dir, "state.txt"), "utf8").trim()).toBe("before");
    } finally {
      prepared.cleanup();
      rmSync(runDir, { recursive: true, force: true });
    }
    expect(existsSync(runDir)).toBe(false);

    // 4. Stale run cleanup removes dead-PID runs and keeps live-PID runs.
    const deadRun = join(repo, ".runs", "exposure-ab", "run-999999-dead");
    const liveRun = join(repo, ".runs", "exposure-ab", `run-${process.pid}-live`);
    mkdirSync(deadRun, { recursive: true });
    mkdirSync(liveRun, { recursive: true });
    writeFileSync(join(deadRun, "pid"), "999999\n");
    writeFileSync(join(liveRun, "pid"), `${process.pid}\n`);
    sweepStaleRuns(repo);
    expect(existsSync(deadRun)).toBe(false);
    expect(existsSync(liveRun)).toBe(true);
    rmSync(liveRun, { recursive: true, force: true });
  } finally {
    rmSync(root, { recursive: true, force: true, maxRetries: 5, retryDelay: 50 });
  }
}, 30_000);
