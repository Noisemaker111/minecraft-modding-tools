/**
 * The checks a run picks are the ones its changed files can affect, file by file, and every one when that is unsure.
 *
 * CI runs bun bench/run-tests.ts --base HEAD^1: a check skipped wrongly lets a break merge, so each case below is one
 * where a wrong pick would skip a test that reads the change, or run checks that cannot see it.
 * Run: bun test bench/run-tests.test.ts
 */
import { expect, test } from "bun:test";
import { mkdtempSync, mkdirSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { affected, CHECKS, changedFiles, commandsOnly, everything, jarPortTests, namedPaths, QUICK, RUNNER, selfTestFromSource, suites } from "./run-tests.ts";

const names = Object.keys(CHECKS);
const jarWide = names.filter((n) => CHECKS[n].jar && !CHECKS[n].reads);
const set = (s: Set<string> | "all") => (s === "all" ? "all" : [...s].sort());

test("a rule edit runs the rule checks and the tests that read the rules, from the checkout, with no jar to build", () => {
  const plan = affected(["knowledge/fixes.json"], names);
  expect([...plan.checks].sort()).toEqual(["python", "self-test"]);
  expect(set(plan.suites)).toEqual(["port-repair", "rules"]);
  expect(set(plan.python)).toEqual(["bench/test_record.py"]);
  expect(selfTestFromSource(["knowledge/fixes.json"], plan)).toBe(true);
});

test("one python test's edit runs that test alone; a deleted python test is not scheduled", () => {
  const plan = affected(["bench/test_record.py"], names);
  expect([...plan.checks]).toEqual(["python"]);
  expect(set(plan.python)).toEqual(["bench/test_record.py"]);
  const deleted = affected(["bench/test_deleted_legacy.py"], names);
  expect(deleted.checks.has("python")).toBe(false);
});

test("a bench module runs the tests that import it", () => {
  const plan = affected(["bench/portboard/gamereleases.py"], names);
  expect(set(plan.python)).toContain("bench/test_exposure.py");
  expect(set(plan.python)).not.toContain("bench/test_cloud_run.py");
});

test("a doc nothing reads runs nothing", () => {
  const plan = affected(["docs/STATE.md"], names);
  expect(plan.checks.size).toBe(0);
  expect(plan.why[0]).toContain("nothing reads it");
});

test("a porter test runs itself in the porter check, and a helper every test that uses it", () => {
  const one = affected(["tools/tests/JarPortHopsTest.java"], names);
  expect(one.checks.has("jar-port") && !one.checks.has("self-test")).toBe(true);
  expect(set(one.jarTests)).toEqual(["tools/tests/JarPortHopsTest.java"]);
  // JarPortTest is a test and the helper (expect, finish) most porter tests call.
  const helper = set(affected(["tools/tests/JarPortTest.java"], names).jarTests) as string[];
  expect(helper).toContain("tools/tests/JarPortCarryTest.java");
  expect(helper.length).toBeGreaterThan(20);
  expect(helper.length).toBeLessThan(jarPortTests().length + 1);
});

test("a suite's edit runs that suite; a shared fixture the suites that name it", () => {
  const rules = affected(["tools/tests/RulesTest.java"], names);
  expect(set(rules.suites)).toEqual(["rules"]);
  const fixtures = affected(["tools/tests/PackCheckFixtures.java"], names);
  expect(set(fixtures.suites)).toContain("pack-repairs");
  expect(fixtures.suites).not.toBe("all");
});

test("the porter's sources run its tests and self-test's port suites, from the jar", () => {
  const plan = affected(["tools/port/jar/JarPort.java"], names);
  expect(plan.checks.has("jar-port") && plan.jarTests === "all").toBe(true);
  expect(set(plan.suites)).toEqual(["port", "port-repair", "port-scaffold"]);
  expect(plan.checks.has("fast")).toBe(false);
  expect(selfTestFromSource(["tools/port/jar/JarPort.java"], plan)).toBe(false);
});

test("other code the jar carries runs every check of the jar and every suite", () => {
  const plan = affected(["tools/cli/StartCheck.java"], names);
  for (const n of jarWide) expect(plan.checks.has(n)).toBe(true);
  expect(plan.suites).toBe("all");
  expect(selfTestFromSource(["tools/cli/StartCheck.java"], plan)).toBe(false);
});

test("a change to how checks are picked or run runs every check", () => {
  for (const runner of RUNNER) {
    const plan = affected([runner], names);
    expect([...plan.checks].sort()).toEqual([...names].sort());
    expect(plan.suites).toBe("all");
  }
});

test("an experiment's change runs the checks that read the experiments", () => {
  expect(affected(["bench/pipez/experiment.json"], names).checks.has("checkout-data")).toBe(true);
  expect(affected(["coverage/perf-runs.json"], names).checks.has("checkout-data")).toBe(true);
});

test("a path is the checkout's when named whole or from ROOT, not from a test's own temporary folder", () => {
  expect(namedPaths(`x = ROOT / "knowledge" / "fixes.json"`)).toContain("knowledge/fixes.json");
  expect(namedPaths(`x = json.loads((ROOT / "knowledge/fixes.json").read_text())`)).toContain("knowledge/fixes.json");
  expect(namedPaths(`fixes = root / "knowledge" / "fixes.json"`)).not.toContain("knowledge/fixes.json");
});

test("every java and javac the checks start goes without the optimizing compiler", async () => {
  commandsOnly(); // the checks beside this test are building the demo mod's copies
  const plan = everything(names);
  for (const [name, check] of Object.entries(CHECKS)) {
    if (name === "legacy-agent") continue; // prepares by running the jar, which a test can't do without one
    let steps;
    try {
      steps = await check.steps(plan, false);
    } catch {
      continue; // a check whose JDK is not on this machine
    }
    for (const step of steps) {
      for (const command of "together" in step ? step.together : [step]) {
        const tool = command.argv[0].split(/[\\/]/).pop()!.replace(/\.exe$/, "");
        if (tool === "java" || tool === "javac") expect(command.argv.some((a) => a.includes(QUICK))).toBe(true);
      }
    }
  }
});

test("self-test's suites are read from Installation.java", () => {
  expect(suites().get("rules")).toBe("RulesTest");
  expect(suites().size).toBeGreaterThan(20);
});

test("a base that is not here gives no list (every check runs); one that is, the files changed since it", () => {
  expect(changedFiles("0".repeat(40))).toBeNull();
  const repo = mkdtempSync(join(tmpdir(), "run-tests-"));
  const git = (...a: string[]) => Bun.spawnSync(["git", ...a], { cwd: repo, stdout: "pipe" }).stdout.toString().trim();
  try {
    git("init", "-q");
    git("config", "user.email", "t@t");
    git("config", "user.name", "t");
    writeFileSync(join(repo, "a.txt"), "a");
    git("add", ".");
    git("commit", "-qm", "base");
    const base = git("rev-parse", "HEAD");
    mkdirSync(join(repo, "tools"));
    writeFileSync(join(repo, "tools", "B.java"), "class B {}");
    git("add", ".");
    git("commit", "-qm", "change");
    writeFileSync(join(repo, "c.md"), "c");
    expect(changedFiles(base, repo)).toEqual(["c.md", "tools/B.java"]);
    // A move names both paths: a check that still reads the old one runs, and finds it gone.
    const moved = git("rev-parse", "HEAD");
    mkdirSync(join(repo, "bench"));
    git("mv", "tools/B.java", "bench/B.java");
    git("commit", "-qm", "move");
    expect(changedFiles(moved, repo)).toEqual(["bench/B.java", "c.md", "tools/B.java"]);
  } finally {
    rmSync(repo, { recursive: true, force: true, maxRetries: 5 });
  }
}, 30_000);
