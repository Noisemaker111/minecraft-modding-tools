/**
 * The checks a run picks are the ones its changed files can affect, file by file, and every one when that is unsure.
 *
 * CI runs bun bench/run-tests.ts --base HEAD^1: a check skipped wrongly lets a break merge, so each case below is one
 * where a wrong pick would skip a test that reads the change, or run checks that cannot see it.
 * Run: bun test bench/run-tests.test.ts
 */
import { expect, test } from "bun:test";
import { mkdtempSync, mkdirSync, readdirSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { affected, CHECKS, changedFiles, commandsOnly, everything, execute, jarPortTests, java, lanesOf, namedPaths, QUICK, runAll, RUNNER, runLanes,
  selfTestFromSource, Slots, suites } from "./run-tests.ts";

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

test("other code the jar carries runs every suite, and only the jar checks it can reach", () => {
  const plan = affected(["tools/cli/StartCheck.java"], names);
  for (const n of jarWide) expect(plan.checks.has(n)).toBe(!CHECKS[n].area);
  for (const n of ["fast", "fastlane-isolation", "port-plan", "build-setup"]) expect(plan.checks.has(n)).toBe(false);
  expect(plan.checks.has("self-test") && plan.checks.has("zip")).toBe(true);
  expect(plan.suites).toBe("all");
  expect(selfTestFromSource(["tools/cli/StartCheck.java"], plan)).toBe(false);
});

test("a change on the Gradle path runs the checks that build through it", () => {
  const demo = affected(["fixtures/prism-lab/build.gradle"], names);
  for (const n of ["fast", "fastlane-isolation", "port-plan", "build-setup"]) expect(demo.checks.has(n)).toBe(true);
  const build = affected(["tools/cli/Build.java"], names);
  for (const n of ["fast", "fastlane-isolation", "build-setup"]) expect(build.checks.has(n)).toBe(true);
  // Dispatch and launchers: proven on the plain Gradle projects, without the demo mod's Minecraft.
  const dispatch = affected(["tools/cli/Mmt.java"], names);
  expect(dispatch.checks.has("fastlane-isolation") && dispatch.checks.has("build-setup")).toBe(true);
  expect(dispatch.checks.has("fast")).toBe(false);
  const fast = affected(["tools/cli/FastLane.java"], names);
  expect(fast.checks.has("fast") && fast.checks.has("fastlane-isolation")).toBe(true);
  expect(fast.checks.has("port-plan") || fast.checks.has("build-setup")).toBe(false);
});

test("any stand-in edit runs jar-port without triggering jar-wide Gradle/package checks", () => {
  const unnamed = "knowledge/standins/1.21.1-1.21.2/net/minecraft/client/gui/GuiGraphics.java";
  const plan = affected([unnamed], names);
  expect([...plan.checks]).toEqual(["jar-port"]);
  expect(plan.jarTests).toBe("all");
  expect(plan.checks.has("fast")).toBe(false);
  expect(plan.checks.has("self-test")).toBe(false);
  expect(selfTestFromSource([unnamed], plan)).toBe(true);
  // Stand-in + fixes.json still runs self-test from source (no mmt.jar rebuild).
  const both = affected([unnamed, "knowledge/fixes.json"], names);
  expect(both.checks.has("jar-port") && both.checks.has("self-test")).toBe(true);
  expect(selfTestFromSource([unnamed, "knowledge/fixes.json"], both)).toBe(true);
});

test("a change to how checks are picked or run runs every check, with one Gradle build", () => {
  for (const runner of RUNNER) {
    const plan = affected([runner], names);
    expect([...plan.checks].sort()).toEqual(names.filter((n) => n === "fast" || !CHECKS[n].area).sort());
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

test.concurrent("a base that is not here gives no list (every check runs); one that is, the files changed since it", async () => {
  expect(changedFiles("0".repeat(40))).toBeNull();
  const repo = mkdtempSync(join(tmpdir(), "run-tests-"));
  const git = async (...a: string[]) => {
    const proc = Bun.spawn(["git", "-c", "user.email=t@t", "-c", "user.name=t", "-c", "commit.gpgsign=false", ...a], { cwd: repo, stdout: "pipe", stderr: "pipe" });
    const [out] = await Promise.all([new Response(proc.stdout).text(), proc.exited]);
    return out.trim();
  };
  try {
    await git("init", "-q");
    writeFileSync(join(repo, "a.txt"), "a");
    await git("add", ".");
    await git("commit", "-qm", "base");
    const base = await git("rev-parse", "HEAD");
    mkdirSync(join(repo, "tools"));
    writeFileSync(join(repo, "tools", "B.java"), "class B {}");
    await git("add", ".");
    await git("commit", "-qm", "change");
    writeFileSync(join(repo, "c.md"), "c");
    expect(changedFiles(base, repo)).toEqual(["c.md", "tools/B.java"]);
    // A move names both paths: a check that still reads the old one runs, and finds it gone.
    const moved = await git("rev-parse", "HEAD");
    mkdirSync(join(repo, "bench"));
    await git("mv", "tools/B.java", "bench/B.java");
    await git("commit", "-qm", "move");
    expect(changedFiles(moved, repo)).toEqual(["bench/B.java", "c.md", "tools/B.java"]);
  } finally {
    rmSync(repo, { recursive: true, force: true, maxRetries: 5 });
  }
}, 30_000);

test.concurrent("a shallow clone without origin/main selects the checks for the local commit and working-tree edits", async () => {
  const dir = mkdtempSync(join(tmpdir(), "run-tests-shallow-"));
  const source = join(dir, "source");
  const gitAsync = async (cwd: string, ...a: string[]) => {
    const proc = Bun.spawn(["git", "-c", "user.email=t@t", "-c", "user.name=t", "-c", "commit.gpgsign=false", ...a], { cwd, stdout: "pipe", stderr: "pipe" });
    const [out, err, code] = await Promise.all([new Response(proc.stdout).text(), new Response(proc.stderr).text(), proc.exited]);
    if (code !== 0) throw new Error(err);
    return out.trim();
  };
  const edited = "bench/test_record.py";
  try {
    await gitAsync(dir, "init", "-q", "-b", "main", source);
    mkdirSync(join(source, "bench"));
    writeFileSync(join(source, edited), "# baseline\n");
    await gitAsync(source, "add", ".");
    await gitAsync(source, "commit", "-qm", "baseline");
    await gitAsync(source, "switch", "-qc", "proof");
    writeFileSync(join(source, edited), "# committed edit\n");
    await gitAsync(source, "commit", "-qam", "edit one test");

    const cloneShallow = async (depth: number) => {
      const target = join(dir, "depth-" + depth);
      await gitAsync(dir, "clone", "-q", "--no-local", "--depth", String(depth), "--branch", "proof", source, target);
      const [shallow, originMain] = await Promise.all([
        gitAsync(target, "rev-parse", "--is-shallow-repository"),
        gitAsync(target, "branch", "-r", "--list", "origin/main"),
      ]);
      expect(shallow).toBe("true");
      expect(originMain).toBe("");
      return target;
    };
    const verify = (root: string) => {
      const files = changedFiles(undefined, root);
      expect(files).toEqual([edited]);
      const plan = affected(files!, names);
      expect([...plan.checks]).toEqual(["python"]);
      expect(set(plan.python)).toEqual([edited]);
    };
    const full = join(dir, "full");
    const [, depth2, headOnly] = await Promise.all([
      gitAsync(dir, "clone", "-q", "--no-local", "--branch", "proof", source, full),
      cloneShallow(2),
      cloneShallow(1),
    ]);
    verify(full);
    verify(depth2);
    expect(changedFiles(undefined, headOnly)).toBeNull();
    writeFileSync(join(headOnly, edited), "# unstaged edit\n");
    verify(headOnly);
    await gitAsync(headOnly, "add", edited);
    verify(headOnly);
    writeFileSync(join(headOnly, "untracked space é.md"), "# untracked\n");
    expect(changedFiles(undefined, headOnly)).toEqual([edited, "untracked space é.md"]);
  } finally {
    rmSync(dir, { recursive: true, force: true, maxRetries: 5 });
  }
}, 30_000);

test("new and deleted paths still schedule the checks that read their source kinds", () => {
  expect([...affected(["bench/new_check.py"], names).checks]).toContain("copies");
  expect([...affected(["bench/new_check.test.ts"], names).checks]).toContain("bun-tests");
  expect([...affected(["tools/tests/Fixture.java"], names).checks]).not.toContain("copies");
});

/** The most intervals [start, end] that overlap at one instant. */
function mostAtOnce(spans: [number, number][]): number {
  const edges = spans.flatMap(([s, e]) => [[s, 1], [e, -1]] as [number, number][]).sort((a, b) => a[0] - b[0] || a[1] - b[1]);
  let now = 0;
  let most = 0;
  for (const [, d] of edges) most = Math.max(most, (now += d));
  return most;
}

// Unbounded, a --all run started every check and every python test at once; on a 4-core Windows runner self-test's perf
// suite passed its 120 s limit twice (run 48439566546). Each command now waits for one of the run's slots.
test("a run with many checks never has more commands running than it has slots, python-style together steps too", async () => {
  const dir = mkdtempSync(join(tmpdir(), "run-tests-slots-"));
  // Each command records when it was running, from inside the process, so a span is never wider than its slot.
  // Hold the first wave until all three slots have started. On a busy host
  // starting the next process can take longer than the entire simulated job.
  const command = (id: string) => ({ argv: [process.execPath, "-e", `
    const fs = require("fs");
    const dir = ${JSON.stringify(dir)};
    const file = ${JSON.stringify(join(dir, id))};
    const s = Date.now();
    fs.writeFileSync(file, "");
    while (fs.readdirSync(dir).length < 3) {
      if (Date.now() - s > 10000) throw Error("three slots never started");
      await Bun.sleep(10);
    }
    await Bun.sleep(35);
    fs.writeFileSync(file, s + " " + Date.now());
  `] });
  const fake = Array.from({ length: 12 }, (_, i) => `slots-demo-${i}`);
  for (const [i, n] of fake.entries()) {
    const steps = i === 0 ? [{ together: Array.from({ length: 8 }, (_, j) => command(`together-${j}`)) }] : [command(`${n}-a`), command(`${n}-b`)];
    CHECKS[n] = { jar: false, steps: async () => steps };
  }
  const log = console.log;
  console.log = () => {};
  try {
    const failed = await runAll(fake, everything(fake), false, 3);
    expect(failed).toEqual([]);
    const spans = readdirSync(dir).map((f) => readFileSync(join(dir, f), "utf8").split(" ").map(Number) as [number, number]);
    expect(spans.length).toBe(8 + 11 * 2);
    expect(mostAtOnce(spans)).toBe(3);
  } finally {
    console.log = log;
    for (const n of fake) delete CHECKS[n];
    rmSync(dir, { recursive: true, force: true });
  }
}, 60_000);

test("the first slots go to the earliest lanes even when they ask a few awaits after later lanes", async () => {
  // A Gradle lane awaits the wrapper before its first command, so it asks after the short lanes; it still starts first.
  const slots = new Slots(2);
  const started: number[] = [];
  const lane = async (rank: number, ticks: number) => {
    for (let i = 0; i < ticks; i++) await null;
    await slots.run(rank, async () => {
      started.push(rank);
      await new Promise((done) => setImmediate(done));
    });
  };
  await Promise.all([lane(0, 3), lane(1, 3), lane(4, 0), lane(5, 0), lane(6, 0)]);
  expect(started.slice(0, 2)).toEqual([0, 1]);
  expect(started).toEqual([0, 1, 4, 5, 6]);
});

test("before the Gradle wrapper is unpacked its leader's lane starts first and no other Gradle check starts before it ends", async () => {
  const rest = ["self-test", "copies", "fast", "port-plan", "hidden-window", "fastlane-isolation", "python", "jar-port", "zip", "build-setup", "bun-tests"];
  const { lanes, leader } = lanesOf(rest, false);
  expect(leader).toBe("build-setup");
  expect(lanes[0]).toEqual(["build-setup"]);
  expect(lanes.find((l) => l.includes("fast"))).toEqual(["fast", "port-plan", "hidden-window"]);
  expect(lanes.flat().sort()).toEqual([...rest].sort());
  const slots = new Slots(2);
  const events: string[] = [];
  let running = 0;
  let most = 0;
  await runLanes(lanes, leader, (name, rank) => slots.run(rank, async () => {
    most = Math.max(most, ++running);
    events.push(`start ${name}`);
    for (let i = 0; i < 5; i++) await null; // the work: other lanes get turns meanwhile
    events.push(`end ${name}`);
    running--;
  }));
  expect(most).toBe(2);
  expect(events[0]).toBe("start build-setup");
  const leaderDone = events.indexOf("end build-setup");
  for (const n of ["fast", "port-plan", "hidden-window", "fastlane-isolation"]) expect(events.indexOf(`start ${n}`)).toBeGreaterThan(leaderDone);
  expect(events.filter((e) => e.startsWith("start")).length).toBe(rest.length);
  // Unpacked already: no leader, and the longest lane starts first: the Gradle checks, which run one after another.
  const free = lanesOf(rest, true);
  expect(free.leader).toBeUndefined();
  expect(free.lanes[0]).toEqual(["fast", "port-plan", "hidden-window"]);
});

// A failed check's block names its root cause first (mmt why, tools/cli/Why.java), above the raw end of its output, so
// a 8 KB tail of Gradle or test chatter is not the first thing read; when why finds nothing or cannot run, the raw
// output alone is shown. Each case is a real failing command of a shape the checks run: Bun, Python, Java.
const noise = (n: number) => Array.from({ length: n }, (_, i) => `step ${i} of the build went fine`).join("\n");

/** The failure block of a real failing command, split into its root-cause part and its raw-output part. */
async function failed(argv: string[], javaExe?: string) {
  const result = await execute("demo", { argv }, javaExe);
  expect(result.ok).toBe(false);
  const lines = result.line.split("\n");
  expect(lines[0]).toStartWith("FAIL demo (");
  const tail = result.line.indexOf("last output:\n");
  return { block: result.line, header: lines[1], cause: tail < 0 ? "" : result.line.slice(0, tail), raw: tail < 0 ? result.line : result.line.slice(tail) };
}

function scratch(name: string, text: string): { dir: string; file: string } {
  const dir = mkdtempSync(join(tmpdir(), "run-tests-why-"));
  const file = join(dir, name);
  writeFileSync(file, text);
  return { dir, file };
}

test.concurrent("a failed Bun check names its thrown error first, above the raw output", async () => {
  const { dir, file } = scratch("fails.ts", `console.log(${JSON.stringify(noise(400))});\nthrow new Error("widget count was 3, wanted 4");\n`);
  try {
    const f = await failed([process.execPath, file]);
    expect(f.header).toBe("root cause (mmt why):");
    expect(f.cause.split("\n")[2]).toContain("widget count was 3, wanted 4");
    expect(f.cause).not.toContain("step 0 of the build");
    expect(f.raw).toContain("step 399 of the build went fine");
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
}, 30_000);

test.concurrent("a failed Java run names the last Caused by, the root, not the wrapper above it", async () => {
  const source = "public class Boom { public static void main(String[] a) {\n" +
    `  for (int i = 0; i < 100; i++) System.out.println("step " + i + " of the build went fine");\n` +
    "  try { throw new IllegalStateException(\"registry froze before item 12\"); }\n" +
    "  catch (Exception e) { throw new RuntimeException(\"setup failed\", e); }\n} }\n";
  const { dir, file } = scratch("Boom.java", source);
  try {
    const f = await failed(java([file]));
    expect(f.header).toBe("root cause (mmt why):");
    const first = f.cause.split("\n")[2];
    expect(first).toContain("IllegalStateException: registry froze before item 12");
    expect(first).not.toContain("setup failed");
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
}, 30_000);

test.concurrent("a failure why finds no error in, or a why that cannot run, shows the raw output alone", async () => {
  const quiet = [process.execPath, "-e", `console.log("all good so far"); process.exit(3)`];
  const none = await failed(quiet);
  expect(none.block).not.toContain("root cause");
  expect(none.header).toBe("all good so far");
  const broken = await failed([process.execPath, "-e", `throw new Error("widget count was 3")`], join(tmpdir(), "no-such-java-here"));
  expect(broken.block).not.toContain("root cause");
  expect(broken.block).toContain("widget count was 3");
}, 30_000);
