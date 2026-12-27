#!/usr/bin/env bun
/**
 * Every offline check, in one list: what CI runs on each pull request and what to run before pushing.
 *
 *     bun bench/run-tests.ts                  the checks this branch's changes can affect
 *     bun bench/run-tests.ts --base REF       the checks the changes since REF can affect (CI: --base HEAD^1)
 *     bun bench/run-tests.ts --all            all of them (builds the jar first)
 *     bun bench/run-tests.ts --only NAME,...  some of them (package runs first when one needs the jar)
 *     bun bench/run-tests.ts --landing        what door runs: a check that builds the demo mod with Gradle (minutes) runs only
 *                                             when its own test changed (nothing runs after a landing: use --all by hand)
 *     bun bench/run-tests.ts --windows        only the checks that can answer differently on Windows (CI's Windows job)
 *     bun bench/run-tests.ts --list           the names
 *
 * A run picks checks file by file, from the files changed against origin/main (committed or not).
 * Without that history, it uses the local parent or, in a depth-one checkout, the working-tree changes:
 * - a test file runs itself: bench/**\/test_*.py, a porter test (tools/tests/JarPort*Test.java, Game*, ...), a self-test
 *   suite, or the check whose command names it; a helper test class runs the tests that name it;
 * - a data file runs the tests that name its path (knowledge/fixes.json: self-test's rules and port-repair suites, and
 *   bench/test_record.py), and a python test also runs for the bench modules it imports and the paths they name;
 * - the porter's sources run the porter's tests and self-test's port suites; any other code the jar carries runs the
 *   jar's checks and every self-test suite, and the checks that cost a Gradle build only when it is on their path
 *   (Check.area); a change to this runner runs every check, with fast as its one Gradle build;
 * - a file nothing reads (a doc) runs nothing, and the run says so.
 * When no code the jar carries changed, self-test runs from the checkout (tools/cli/Bootstrap.java, as ./mmt does)
 * instead of building the jar first. Before (bench/run_tests.py) a check ran when any file of its whole lane changed, so
 * one rule edit ran every jar check and every suite: 200 s and more.
 *
 * The porter's 52 test classes run in one JVM (tools/tests/TestMains.java); they were 52 JVMs, one per core at once,
 * and beside self-test's suites they froze a 24-thread Windows PC (2026-12-08). Checks run side by side, at most one
 * command per core at once (Slots), longest lane first; unbounded, a 4-core runner timed self-test out. The ones that
 * build the demo mod with Gradle share one lane and one warm daemon, and on a machine whose Gradle wrapper is not
 * unpacked yet the first Gradle check runs before the others start Gradle (two at once failed unpacking the same zip on
 * Windows). The self-test runs on Linux with LC_ALL=C so a child's non-ASCII output is read through a non-UTF-8 console.
 * Each check prints its time; the run exits 1 when any check failed. A failed command's block names its root cause first
 * (mmt why, tools/cli/Why.java run from source on its output), then the end of what it printed; when why finds no error
 * or cannot run, the raw output alone is shown.
 */
import { createHash } from "node:crypto";
import { copyFileSync, cpSync, existsSync, mkdirSync, readdirSync, readFileSync, realpathSync, renameSync, rmSync, statSync, writeFileSync } from "node:fs";
import { availableParallelism, homedir, tmpdir } from "node:os";
import { basename, dirname, join, relative, resolve } from "node:path";
import { copySource } from "./copies.ts";
import { emitStage } from "./perf.ts";

export const ROOT = resolve(import.meta.dir, "..");
const WINDOWS = process.platform === "win32";
const SEP = WINDOWS ? ";" : ":";
const JAR = "build/distributions/mmt.jar";
const ZIP = "build/distributions/mmt-portable.zip";
const FIXTURE = "fixtures/prism-lab"; // Prism Lab, the demo mod the mod-project checks run on
/** A JVM that lives seconds goes without HotSpot's optimizing compiler (Runtimes.QUICK). */
export const QUICK = "-XX:TieredStopAtLevel=1";
const PORT = "tools/port";
const PORT_WITH = ["tools/cli/Json.java", "tools/cli/Route.java", "tools/cli/Versions.java"];
export const ASM = ["tools/perf/lib/asm-9.9.jar", "tools/perf/lib/asm-commons-9.9.jar"];
const PYTHON_EXE = process.env.PYTHON ?? (WINDOWS ? "python" : "python3");

export type Command = { argv: string[]; env?: Record<string, string>; onSuccess?: () => void };
/** A step of a check: one command, or commands that share nothing and run side by side. */
type Step = Command | { together: Command[] };
/** What a run does: the checks, and within some of them only part. "all" is every part. */
export type Plan = {
  checks: Set<string>;
  suites: Set<string> | "all"; // self-test's suites
  jarTests: Set<string> | "all"; // the porter's test classes
  python: Set<string> | "all"; // bench/**/test_*.py
  why: string[];
};

// ---------------------------------------------------------------------------------------------- files and sources

function run(argv: string[], cwd = ROOT): string {
  const done = Bun.spawnSync(argv, { cwd, stdout: "pipe", stderr: "pipe" });
  return done.stdout.toString();
}

let filesCache: string[] | null = null;
export function gitFiles(): string[] {
  return (filesCache ??= run(["git", "ls-files"]).split("\n").filter(Boolean));
}

function walk(folder: string, keep: (path: string) => boolean): string[] {
  const out: string[] = [];
  const at = join(ROOT, folder);
  if (!existsSync(at)) return out;
  for (const entry of readdirSync(at, { recursive: true, withFileTypes: true })) {
    if (!entry.isFile()) continue;
    const path = relative(ROOT, join(entry.parentPath, entry.name)).replaceAll("\\", "/");
    if (keep(path)) out.push(path);
  }
  return out.sort();
}

const read = (path: string) => readFileSync(join(ROOT, path), "utf8");

/** The porter's sources: every .java under tools/port and the three tools/cli files compiled with them (bench/port_tools.py). */
export function porterSources(): string[] {
  return [...walk(PORT, (p) => p.endsWith(".java")), ...PORT_WITH];
}

/** The porter's tests, found by name so two pull requests that each add one never touch the same line. */
export function jarPortTests(): string[] {
  return walk("tools/tests", (p) => /^tools\/tests\/(JarPort\w*Test|Game\w*Test|ModNames\w*Test|SourceAnswers\w*Test)\.java$/.test(p));
}

/** self-test's suites, name -> main class, as tools/cli/Installation.java lists them. */
export function suites(): Map<string, string> {
  const out = new Map<string, string>();
  for (const m of read("tools/cli/Installation.java").matchAll(/new Suite\("([\w-]+)", "(\w+)"/g)) out.set(m[1], m[2]);
  return out;
}

export function pythonTests(): string[] {
  return walk("bench", (p) => /(^|\/)test_[^/]*\.py$/.test(p));
}

// ---------------------------------------------------------------------------------------------- JDKs

function jdkFeature(home: string): number | null {
  try {
    const line = readFileSync(join(home, "release"), "utf8").split(/\r?\n/).find((l) => l.startsWith("JAVA_VERSION="));
    if (!line) return null;
    const version = line.split("=", 2)[1].replaceAll('"', "");
    const n = Number(version.startsWith("1.") ? version.split(".")[1] : version.split(/[.+-]/)[0]);
    return Number.isFinite(n) ? n : null;
  } catch {
    return null;
  }
}

export class Unavailable extends Error {}

/** The home of a JDK of feature or newer, looked for where mmt looks (Runtimes.installed). */
export function jdk(feature: number): string {
  const env = process.env;
  const candidates = ["JAVA_HOME", "JDK_HOME", `JAVA${feature}_HOME`].map((k) => env[k]).filter(Boolean) as string[];
  const onPath = Bun.which("javac");
  if (onPath) {
    try {
      candidates.push(resolve(realpathSync(onPath), "..", ".."));
    } catch {}
  }
  // actions/setup-java names each JDK it installs JAVA_HOME_<feature>_<arch>.
  for (const [k, v] of Object.entries(env).sort()) if (/^JAVA_HOME_\d+_/.test(k) && v) candidates.push(v);
  const user = homedir();
  const folders = [join(user, ".mmt", "jdks"), join(ROOT, ".tools"), join(user, ".gradle", "jdks"), join(user, ".jdks"), join(user, "tools"),
    "/usr/lib/jvm", "/Library/Java/JavaVirtualMachines"];
  if (WINDOWS) for (const v of ["Eclipse Adoptium", "Java", "Microsoft", "JetBrains"]) folders.push(join(env.ProgramFiles ?? "C:/Program Files", v));
  for (const folder of folders) {
    if (!existsSync(folder)) continue;
    for (const child of readdirSync(folder).sort()) candidates.push(join(folder, child), join(folder, child, "Contents", "Home"));
  }
  for (const home of candidates) {
    if (existsSync(join(home, "bin", WINDOWS ? "javac.exe" : "javac")) && (jdkFeature(home) ?? 0) >= feature) return home;
  }
  throw new Unavailable(`needs JDK ${feature} or newer, and none was found in JAVA_HOME, JAVA${feature}_HOME, the javac on PATH, ~/.mmt/jdks or the usual install folders. Install one (any Temurin ${feature}+), or set JAVA${feature}_HOME to it.`);
}

let fallbackHome: string | undefined | null = null;
/** No JDK on PATH (a compute job's shell on the VPS): the one mmt itself would use, found as jdk() finds one, and put on
 * this run's PATH (and JAVA_HOME when unset) so the tests' own java and javac find it too; else PATH's name, which fails
 * to start with a clear message. */
export function defaultHome(): string | undefined {
  if (fallbackHome !== null) return fallbackHome;
  fallbackHome = undefined;
  if (!Bun.which("java") || !Bun.which("javac")) {
    try {
      fallbackHome = jdk(17);
      process.env.PATH = join(fallbackHome, "bin") + SEP + (process.env.PATH ?? "");
      process.env.JAVA_HOME ||= fallbackHome;
    } catch {}
  }
  return fallbackHome;
}

export const java = (args: string[], home = defaultHome()): string[] => [home ? join(home, "bin", "java") : "java", QUICK, ...args];
export const javac = (args: string[], home = defaultHome()): string[] => [home ? join(home, "bin", "javac") : "javac", "-J" + QUICK, ...args];

// ---------------------------------------------------------------------------------------------- checks

/** The demo mod's build output, kept in each copy so a rerun of the same check builds incrementally. */
const BUILT = new Set([".gradle", "build", ".mmt", ".runs"]);
/** These build the demo mod with Gradle one after another, in this order, so one Gradle daemon and one Fabric Loom
 * Minecraft split serve them (two Loom runs at once race on ~/.gradle/caches/fabric-loom/). The first three run mmt
 * on one shared copy of the demo mod: they would refuse each other's project lock. */
const GRADLE = ["fast", "port-plan", "legacy-agent", "hidden-window", "runtime-natives"];
const SHARED = new Set(["fast", "port-plan", "legacy-agent"]);
/** Checks that start fixtures/prism-lab's Gradle wrapper (so unpack its distribution zip on a fresh machine). */
const STARTS_GRADLE = new Set([...GRADLE, "fastlane-isolation", "build-setup"]);

/** Off when only the commands are wanted (bench/run-tests.test.ts): the test runs beside the checks building the copies. */
let copyFixtures = true;
export function commandsOnly() {
  copyFixtures = false;
}

function fixture(check: string): string {
  const copy = join(ROOT, ".runs", "checks", SHARED.has(check) ? "shared" : check, "prism-lab");
  if (!copyFixtures) return relative(ROOT, copy).replaceAll("\\", "/");
  mkdirSync(copy, { recursive: true });
  for (const entry of readdirSync(copy)) if (!BUILT.has(entry)) rmSync(join(copy, entry), { recursive: true, force: true });
  const source = join(ROOT, FIXTURE);
  for (const entry of readdirSync(source)) {
    if (BUILT.has(entry)) continue;
    const from = join(source, entry);
    if (statSync(from).isDirectory()) cpSync(from, join(copy, entry), { recursive: true });
    else copyFileSync(from, join(copy, entry));
  }
  return relative(ROOT, copy).replaceAll("\\", "/");
}

const onFixture = (check: string, command: (root: string) => string[]) => async (): Promise<Step[]> => [{ argv: command(fixture(check)) }];

const PREFLIGHT_TESTS = ["tools/tests/PortPreflightTest.java", "tools/tests/ChainMapTest.java", "tools/tests/LegacyMapTest.java"];
const selfTestEnv = WINDOWS ? {} : { LC_ALL: "C" };

type Check = {
  jar: boolean; // uses the packaged jar
  systems?: ("nt" | "posix")[];
  steps: (plan: Plan, fromSource: boolean) => Promise<Step[]>;
  /** The test sources it runs, so a change to one runs it. */
  tests?: string[];
  /** Set on a check that costs a Gradle build or more: the code it exercises. Other code the jar carries cannot change
   * what it sees, so only a match runs it (package compiles the whole jar and self-test runs every suite either way). */
  area?: RegExp;
  /** Files it compiles or reads itself; a check without reads uses the jar, and runs for any change the jar carries. */
  reads?: (changed: string[]) => string[];
};

/** The code a mod project's build goes through: the project model, Gradle and the demo mod. GENERIC is what every
 * command starts through (launchers, dispatch, JDKs): a break there shows on any Gradle build, so fastlane-isolation's
 * plain project and build-setup prove it without also building the demo mod's Minecraft. */
const BUILD_PATH = ["fixtures/prism-lab/", "tools/cli/(Build|ProjectModel|GradleWrapper)\\.java$", "tools/cli/gradle\\."];
const GENERIC = ["mmt(\\.cmd)?$", "tools/launcher/", "tools/bootstrap-jre",
  "tools/cli/(Bootstrap|Mmt|Support|Run|Runtimes|JdkDownloads|JavaTools|ProjectLock|Json)\\.java$"];
const area = (...paths: string[]) => new RegExp(`^(${paths.join("|")})`);
const AGENT = /^(tools\/agent\/|tools\/cli\/(Bootstrap|Mmt|Game|Runtimes|Run)\.java$|tools\/perf\/lib\/asm|fixtures\/prism-lab\/)/;

/** The checks that can answer differently on Windows: the .cmd launcher, the extracted ZIP, and the two agents injected
 * into a game. CI's Windows job runs these (--windows); its Linux job runs every other check. */
export const WINDOWS_CHECKS = ["package", "zip", "launcher", "legacy-agent", "hidden-window"];

const MMT_HOME = join(homedir(), ".mmt");

function hashInputs(paths: string[], extra: string[]): string {
  const hash = createHash("sha256");
  for (const item of extra) hash.update(item).update("\0");
  for (const rel of paths) {
    hash.update(rel).update("\0");
    hash.update(readFileSync(join(ROOT, rel)));
    hash.update("\0");
  }
  return hash.digest("hex").slice(0, 16);
}

/** Uses the precompiled Bootstrap.class from ~/.mmt/cli/boot when its source hash matches, skipping source-mode javac. */
function bootstrapArgs(): string[] {
  const bootSrc = join(ROOT, "tools", "cli", "Bootstrap.java");
  const bootDir = join(MMT_HOME, "cli", "boot");
  const shaFile = join(bootDir, "Bootstrap.sha256");
  if (existsSync(join(bootDir, "Bootstrap.class")) && existsSync(shaFile)) {
    const want = createHash("sha256").update(readFileSync(bootSrc)).digest("hex");
    if (readFileSync(shaFile, "utf8").trim() === want) return ["-cp", bootDir, "Bootstrap", "."];
  }
  return ["tools/cli/Bootstrap.java", "."];
}

let cachedWhyDir: string | null | undefined;
/** Compiles tools/cli/Why.java once into ~/.mmt/cli/why/<hash> so rootCause() skips source-mode javac (~10x faster). */
function compiledWhyDir(): string | null {
  if (cachedWhyDir !== undefined) return cachedWhyDir;
  const whySrc = join(ROOT, "tools", "cli", "Why.java");
  if (!existsSync(whySrc)) return (cachedWhyDir = null);
  const home = defaultHome();
  const feature = home ? String(jdkFeature(home) ?? "0") : "0";
  const hash = createHash("sha256").update(feature).update("\0").update(readFileSync(whySrc)).digest("hex").slice(0, 16);
  const dir = join(MMT_HOME, "cli", "why", hash);
  const stamp = join(dir, ".stamp");
  if (existsSync(stamp) && existsSync(join(dir, "Why.class"))) return (cachedWhyDir = dir);
  const tmp = `${dir}.tmp.${process.pid}.${Date.now()}`;
  try {
    mkdirSync(tmp, { recursive: true });
    const done = Bun.spawnSync(javac(["-nowarn", "-encoding", "UTF-8", "-d", tmp, whySrc], home), { cwd: ROOT, stdout: "pipe", stderr: "pipe" });
    if (done.exitCode !== 0 || !existsSync(join(tmp, "Why.class"))) {
      rmSync(tmp, { recursive: true, force: true });
      return (cachedWhyDir = null);
    }
    writeFileSync(join(tmp, ".stamp"), hash);
    mkdirSync(dirname(dir), { recursive: true });
    try {
      renameSync(tmp, dir);
    } catch {
      rmSync(tmp, { recursive: true, force: true });
    }
    return (cachedWhyDir = existsSync(join(dir, "Why.class")) ? dir : null);
  } catch {
    rmSync(tmp, { recursive: true, force: true });
    return (cachedWhyDir = null);
  }
}

/** Content-addressed compiled porter classes under ~/.mmt/exposure/test-porter/<hash>, shared by jar-port & port-preflight. */
export function compiledPorterStep(home: string): { dir: string; hash: string; step?: Command } {
  const sources = porterSources();
  const hash = hashInputs(sources, [String(jdkFeature(home) ?? 25), ...ASM]);
  const dir = join(MMT_HOME, "exposure", "test-porter", hash);
  const stamp = join(dir, ".stamp");
  if (copyFixtures && existsSync(stamp)) return { dir, hash };
  const tmp = copyFixtures ? `${dir}.tmp.${process.pid}.${Date.now()}` : dir;
  if (copyFixtures) mkdirSync(tmp, { recursive: true });
  return {
    dir,
    hash,
    step: {
      argv: javac(["--release", "25", "-encoding", "UTF-8", "-nowarn", "-cp", ASM.join(SEP), "-d", tmp, ...sources], home),
      onSuccess: () => {
        writeFileSync(join(tmp, ".stamp"), hash);
        mkdirSync(dirname(dir), { recursive: true });
        try {
          if (!existsSync(stamp)) renameSync(tmp, dir);
          else rmSync(tmp, { recursive: true, force: true });
        } catch {
          rmSync(tmp, { recursive: true, force: true });
        }
      },
    },
  };
}

export const CHECKS: Record<string, Check> = {
  package: { jar: false, steps: async () => [{ argv: java([...bootstrapArgs(), "package", "--json"]) }] },
  "self-test": {
    jar: true,
    steps: async (plan, fromSource) => {
      const only = plan.suites === "all" ? [] : ["--only", [...plan.suites].join(",")];
      // From the checkout when no code the jar carries changed: Bootstrap compiles it as ./mmt does.
      const start = fromSource ? bootstrapArgs() : ["-jar", JAR];
      return [{ argv: java([...start, "self-test", "--root", ".", ...only]), env: selfTestEnv }];
    },
  },
  fast: { jar: true, area: area(...BUILD_PATH, "tools/cli/(FastLane|TestResults)\\.java$"), steps: onFixture("fast", (root) => java(["-jar", JAR, "fast", "--root", root, "--json"])) },
  "port-plan": { jar: true, area: area("fixtures/prism-lab/", "tools/cli/(PortPlan|LibraryPort)\\.java$"), tests: ["tools/tests/PortPlanCacheTest.java"], steps: onFixture("port-plan", (root) => java(["tools/tests/PortPlanCacheTest.java", root, JAR])) },
  "legacy-agent": {
    jar: true,
    area: AGENT,
    systems: ["nt"],
    tests: ["tools/tests/LegacyAgentPropertiesTest.java"],
    // Windows: the legacy launch agent in JAVA_TOOL_OPTIONS keeps every system property a string (Gradle fails on one
    // that is not, which is how this broke; the property check says so in a second, so no Gradle build runs here).
    steps: async () => {
      const root = fixture("legacy-agent");
      const prepared = Bun.spawnSync(java(["-jar", JAR, "legacy-agent", "--root", root, "--json"]), { cwd: ROOT, stdout: "pipe" });
      const lines = prepared.stdout.toString().trim().split(/\r?\n/);
      const agent = JSON.parse(lines[lines.length - 1]).result.agent;
      const env = { JAVA_TOOL_OPTIONS: `"-javaagent:${agent}=legacy" -Dmmt.background=true -Dmmt.quiet=true` };
      return [{ argv: java(["tools/tests/LegacyAgentPropertiesTest.java"]), env }];
    },
  },
  "fastlane-isolation": { jar: true, area: area(...BUILD_PATH, ...GENERIC, "tools/cli/(FastLane|TestResults)\\.java$"), tests: ["tools/tests/FastLaneIsolationTest.java"], steps: async () => [{ argv: java(["tools/tests/FastLaneIsolationTest.java", ".", JAR]) }] },
  "build-setup": { jar: true, area: area(...BUILD_PATH, ...GENERIC, "tools/cli/BuildSecrets\\.java$"), tests: ["tools/tests/BuildSetupTest.java"], steps: async () => [{ argv: java(["tools/tests/BuildSetupTest.java", ".", JAR]) }] },
  "jar-port": {
    jar: false,
    tests: ["tools/tests/TestMains.java"],
    steps: async (plan) => {
      const out = join(ROOT, ".runs", "jarport-tests");
      const asm = ASM.join(SEP);
      const home = jdk(25);
      const tests = plan.jarTests === "all" ? jarPortTests() : jarPortTests().filter((t) => (plan.jarTests as Set<string>).has(t));
      const porter = compiledPorterStep(home);
      const cp = porter.dir + SEP + asm;
      const allTestJava = walk("tools/tests", (p) => p.endsWith(".java"));
      const testHash = hashInputs(allTestJava, ["v2", porter.hash, ...tests]);
      const testStamp = join(out, ".stamp");
      const steps: Step[] = [];
      if (porter.step) steps.push(porter.step);
      if (!copyFixtures || !existsSync(testStamp) || readFileSync(testStamp, "utf8").trim() !== testHash) {
        if (copyFixtures) {
          rmSync(out, { recursive: true, force: true });
          mkdirSync(out, { recursive: true });
        }
        // A test class compiles with every helper class it names (JarPortTest), found on the source path.
        steps.push({
          argv: javac(["--release", "25", "-encoding", "UTF-8", "-nowarn", "-cp", cp, "-sourcepath", "tools/tests", "-d", out,
            ...tests, "tools/tests/TestMains.java"], home),
          onSuccess: () => writeFileSync(testStamp, testHash),
        });
      }
      const runCp = out + SEP + cp;
      steps.push({ argv: java(["-cp", runCp, "TestMains", join(out, "scratch"), runCp, ...tests.map((t) => basename(t, ".java"))], home) });
      return steps;
    },
  },
  fingerprint: { jar: true, area: /^tools\/cli\/(Fingerprint|Bootstrap|Mmt)/, tests: ["bench/test_fingerprint.py"], steps: async () => [{ argv: [PYTHON_EXE, "bench/test_fingerprint.py", JAR] }] },
  "runtime-natives": { jar: true, area: area(...BUILD_PATH), systems: ["posix"], tests: ["tools/tests/RuntimeNativesTest.java"], steps: async () => [{ argv: java(["tools/tests/RuntimeNativesTest.java", ".", JAR]) }] },
  "hidden-window": { jar: true, area: AGENT, systems: ["nt"], tests: ["tools/tests/BackgroundWindowsTest.java"], steps: onFixture("hidden-window", (root) => java(["tools/tests/BackgroundWindowsTest.java", root, JAR])) },
  python: {
    jar: false,
    steps: async (plan) => {
      const tests = plan.python === "all" ? pythonTests().filter((p) => !p.endsWith("test_fingerprint.py")) : [...plan.python].sort();
      return tests.length ? [{ together: tests.map((t) => ({ argv: [PYTHON_EXE, t] })) }] : [];
    },
  },
  "bun-tests": {
    jar: false,
    // TypeScript, the launchers bench/dev.test.ts drives, and the CI files bench/smallest-first.test.ts checks.
    reads: (changed) => changed.filter((f) => f === "mmt" || f === "mmt.cmd" || f.startsWith("bench/oracle/parity/") || f.endsWith(".ts") || f.startsWith(".github/workflows/") || f.startsWith(".github/actions/")),
    // Each .test.ts file is independent; running them side-by-side in Slots cuts wall time from sum to max.
    steps: async () => [{ together: walk("bench", (p) => p.endsWith(".test.ts")).map((p) => ({ argv: [process.execPath, "test", "--timeout=30000", "./" + p] })) }],
  },
  copies: {
    jar: false,
    reads: (changed) => ["bench/copies.ts", "bench/copies.json", ...changed.filter(copySource)],
    steps: async () => [{ argv: [process.execPath, "bench/copies.ts"] }],
  },
  "port-preflight": {
    jar: false,
    tests: PREFLIGHT_TESTS,
    reads: () => [...porterSources(), ...PREFLIGHT_TESTS, ...ASM],
    steps: async () => {
      const out = join(ROOT, ".runs", "preflight-tests");
      const asm = ASM.join(SEP);
      const home = jdk(25);
      const porter = compiledPorterStep(home);
      const cp = porter.dir + SEP + asm;
      const testHash = hashInputs(PREFLIGHT_TESTS, ["v2", porter.hash]);
      const testStamp = join(out, ".stamp");
      const steps: Step[] = [];
      if (porter.step) steps.push(porter.step);
      if (!copyFixtures || !existsSync(testStamp) || readFileSync(testStamp, "utf8").trim() !== testHash) {
        if (copyFixtures) {
          rmSync(out, { recursive: true, force: true });
          mkdirSync(out, { recursive: true });
        }
        steps.push({
          argv: javac(["--release", "25", "-encoding", "UTF-8", "-cp", cp, "-d", out, ...PREFLIGHT_TESTS], home),
          onSuccess: () => writeFileSync(testStamp, testHash),
        });
      }
      const runCp = out + SEP + cp;
      steps.push(...PREFLIGHT_TESTS.map((t) => ({ argv: java(["-cp", runCp, basename(t, ".java")], home) })));
      return steps;
    },
  },
  "console-accessor": {
    jar: false,
    tests: ["tools/tests/ConsoleAccessorTest.java"],
    reads: () => ["tools/agent/Console.java", "tools/tests/ConsoleAccessorTest.java"],
    steps: async () => {
      const out = join(ROOT, ".runs", "console-tests");
      // Console is compiled by the game's own Java 8 JVM, so its source must stay at that level.
      return [{ argv: javac(["--release", "8", "-encoding", "UTF-8", "-d", out, "tools/agent/Console.java", "tools/tests/ConsoleAccessorTest.java"]) },
        { argv: java(["-cp", out, "ConsoleAccessorTest", "."]) }];
    },
  },
  "agent-world-open": {
    jar: false,
    tests: ["tools/tests/AgentWorldOpenTest.java"],
    // Compiled with tools/agent, tools/cli and tools on its source path: any of them may be compiled in.
    reads: () => [...gitFiles().filter((f) => /^tools\/(agent|cli)\//.test(f) || (/^tools\/[^/]+\.java$/.test(f))), "tools/tests/AgentWorldOpenTest.java", ...ASM],
    steps: async () => {
      const out = join(ROOT, ".runs", "agent-world-open-tests");
      const asm = ASM.join(SEP);
      return [{ argv: javac(["-nowarn", "-encoding", "UTF-8", "-cp", asm, "-sourcepath", ["tools/agent", "tools/cli", "tools"].join(SEP), "-d", out,
        "tools/agent/PortableAgent.java", "tools/tests/AgentWorldOpenTest.java"]) },
        { argv: java(["-cp", out + SEP + asm, "AgentWorldOpenTest"]) }];
    },
  },
  launcher: { jar: false, systems: ["nt"], tests: ["tools/ci/launcher_experiments.py"], reads: () => experimentFiles(), steps: async () => [{ argv: [PYTHON_EXE, "tools/ci/launcher_experiments.py"] }] },
  "checkout-data": {
    jar: true,
    tests: ["tools/tests/CheckoutDataTest.java"],
    steps: async () => {
      const out = join(ROOT, ".runs", "checkout-tests");
      mkdirSync(out, { recursive: true });
      return [{ argv: javac(["-encoding", "UTF-8", "-cp", JAR, "-d", out, "tools/tests/CheckoutDataTest.java"]) }, { argv: java(["-cp", JAR + SEP + out, "CheckoutDataTest", "."]) }];
    },
  },
  zip: { jar: true, tests: ["tools/tests/PackageAcceptanceTest.java"], steps: async () => [{ argv: java(["tools/tests/PackageAcceptanceTest.java", ZIP, ZIP + ".sha256", tmpdir()]) }] },
  // The Release workflow's last gate: it publishes only files a check ran on. Proven here, not first on a release day.
  "release-files": {
    jar: false,
    tests: ["tools/tests/ReleaseFilesTest.java"],
    reads: () => ["tools/tests/ReleaseFilesTest.java"],
    steps: async () => [{ argv: java(["tools/tests/ReleaseFilesTest.java", "--self-test", join(ROOT, ".runs", "release-files-test")]) }],
  },
};

/** The performance experiments (each folder of bench/ holding an experiment*.json) and the kept runs: read beside the jar. */
function experimentFiles(): string[] {
  const folders = new Set(gitFiles().filter((f) => /^bench\/[^/]+\/experiment[^/]*$/.test(f)).map((f) => f.slice(0, f.lastIndexOf("/") + 1)));
  return [...gitFiles().filter((f) => [...folders].some((d) => f.startsWith(d))), "coverage/perf-runs.json"];
}
const ALSO_READS: Record<string, () => string[]> = { "checkout-data": experimentFiles };

/** What decides which checks run and how: a change to these runs every check. */
export const RUNNER = ["bench/run-tests.ts", ".github/workflows/portable.yml", ".tool-versions"];
/** Files no packaged jar carries. */
const NOT_IN_JAR = ["docs/", "bench/", ".github/", ".claude/", "app/", "crates/", "tools/cloud-run", "tools/ci/", "coverage/roadmap", "coverage/ledger.json",
  "coverage/measures.json", "coverage/perf-runs.json", "ROADMAP.md", "skills/"];

export function inJar(path: string): boolean {
  return !NOT_IN_JAR.some((p) => path.startsWith(p)) && !(path.endsWith(".md") && path !== "PERFORMANCE.md") && !path.startsWith(".");
}

// ---------------------------------------------------------------------------------------------- what a python test reads

/** The bench modules a python file imports, as paths. */
function pythonImports(text: string, present: (file: string) => boolean): string[] {
  const out: string[] = [];
  const add = (dotted: string) => {
    const parts = dotted.split(".");
    for (let i = parts.length; i > 0; i--) {
      for (const candidate of [`bench/${parts.slice(0, i).join("/")}.py`, `bench/${parts.slice(0, i).join("/")}/__init__.py`]) {
        if (present(candidate)) out.push(candidate);
      }
    }
  };
  for (const m of text.matchAll(/^\s*import\s+([\w.]+(?:\s*,\s*[\w.]+)*)/gm)) for (const d of m[1].split(",")) add(d.trim().split(/\s+/)[0]);
  for (const m of text.matchAll(/^\s*from\s+([\w.]+)\s+import\s+([\w, ]+)/gm)) {
    add(m[1]);
    for (const name of m[2].split(",")) add(`${m[1]}.${name.trim()}`);
  }
  return out;
}

/** The repository paths a source file names: a literal path ("knowledge/fixes.json"), or a chain of literals from the
 * checkout's root (ROOT / "tools" / "cli"). A chain from another folder (a test's own temporary root / "knowledge") is
 * not the checkout's file. */
export function namedPaths(text: string): string[] {
  const out = new Set<string>();
  for (const m of text.matchAll(/["']([\w.\-]+(?:\/[\w.\-*]+)+)["']/g)) out.add(m[1].replace(/\/[^/]*\*.*$/, ""));
  for (const m of text.matchAll(/\bROOT\s*((?:\/\s*["'][\w.\-*/]+["']\s*)+)/g)) {
    const joined = [...m[1].matchAll(/["']([^"']+)["']/g)].map((x) => x[1]).join("/");
    out.add(joined.replace(/\/?[^/]*\*.*$/, ""));
  }
  return [...out].filter(Boolean);
}

let readsCache: Map<string, Set<string>> | null = null;
/** What each python test reads: itself, the bench modules it imports (followed), and the files and folders the test itself
 * names. A path only an imported module names is not followed: bench/exposure.py names knowledge/fixes.json among the
 * inputs of its cache keys, and following it ran the 20 s scoreboard test for every rule edit. */
export function pythonReads(): Map<string, Set<string>> {
  if (readsCache) return readsCache;
  const files = new Set(gitFiles());
  const folders = new Set<string>();
  for (const f of files) for (let i = f.indexOf("/"); i > 0; i = f.indexOf("/", i + 1)) folders.add(f.slice(0, i));
  const paths = new Map<string, boolean>();
  const present = (file: string) => {
    if (!paths.has(file)) paths.set(file, existsSync(join(ROOT, file)));
    return paths.get(file)!;
  };
  const imports = new Map<string, string[]>();
  readsCache = new Map();
  for (const test of pythonTests()) {
    const reads = new Set<string>();
    const open = [test];
    while (open.length) {
      const file = open.pop()!;
      if (reads.has(file)) continue;
      reads.add(file);
      const text = file === test || !imports.has(file) ? read(file) : "";
      if (!imports.has(file)) imports.set(file, pythonImports(text, present));
      open.push(...imports.get(file)!);
      if (file !== test) continue;
      for (const path of namedPaths(text)) {
        if (files.has(path)) reads.add(path);
        else if (folders.has(path)) reads.add(path + "/");
      }
    }
    readsCache.set(test, reads);
  }
  return readsCache;
}

/** The python tests that read file. A python test is read only by itself: a test that names its folder (to import from
 * it, or to read its modules) does not run another test. */
function readers(file: string): string[] {
  if (/(^|\/)test_[^/]*\.py$/.test(file)) {
    return file.startsWith("bench/") && existsSync(join(ROOT, file)) ? [file] : [];
  }
  const out: string[] = [];
  for (const [t, reads] of pythonReads()) {
    if (reads.has(file) || [...reads].some((r) => r.endsWith("/") && file.startsWith(r))) out.push(t);
  }
  return out;
}

// ---------------------------------------------------------------------------------------------- choosing

function emptyPlan(): Plan {
  return { checks: new Set(), suites: new Set(), jarTests: new Set(), python: new Set(), why: [] };
}

function addAll<T>(into: Set<T> | "all", items: Iterable<T>): Set<T> | "all" {
  if (into === "all") return into;
  for (const i of items) into.add(i);
  return into;
}

/** Every check of names, every part. */
export function everything(names: string[]): Plan {
  return { checks: new Set(names), suites: "all", jarTests: "all", python: "all", why: [] };
}

const javaClass = (path: string) => basename(path, ".java");

/** The checks of names that changed files can affect, file by file. */
export function affected(changed: string[], names: string[]): Plan {
  const runner = changed.find((f) => RUNNER.includes(f));
  if (runner) {
    // Every check the runner could have broken, with one Gradle build (fast: the fixture copy, the lanes, the daemon
    // stop). The other Gradle checks each start one test file; all of them at once took over 3 minutes.
    const kept = names.filter((n) => n === "fast" || !CHECKS[n].area);
    return { ...everything(kept), why: [`${runner} decides what runs: every check, with fast as its one Gradle build`] };
  }
  const plan = emptyPlan();
  const suiteOf = new Map([...suites()].map(([name, main]) => [`tools/tests/${main}.java`, name]));
  const porterTests = new Set(jarPortTests());
  let testTexts: Map<string, string> | undefined;
  const javaTests = () => testTexts ??= new Map(walk("tools/tests", (p) => p.endsWith(".java")).map((p) => [p, read(p)]));
  const jarWide = (file: string) => {
    for (const n of names) if (CHECKS[n].jar && !CHECKS[n].reads && (CHECKS[n].area?.test(file) ?? true)) plan.checks.add(n);
    plan.suites = "all";
  };
  const reads = names.flatMap((n) => {
    const paths = CHECKS[n].reads?.(changed);
    return paths ? [[n, new Set(paths)] as const] : [];
  });
  const also = Object.fromEntries(Object.entries(ALSO_READS).map(([n, r]) => [n, new Set(r())]));

  /** Runs what a test file is: a check's, a suite, a porter test or a python test. True when something ran it. */
  const runTest = (test: string, seen = new Set<string>()): boolean => {
    if (seen.has(test)) return false;
    seen.add(test);
    let found = false;
    if (porterTests.has(test)) {
      plan.checks.add("jar-port");
      plan.jarTests = addAll(plan.jarTests, [test]);
      found = true;
    }
    const suite = suiteOf.get(test);
    if (suite) {
      plan.checks.add("self-test");
      plan.suites = addAll(plan.suites, [suite]);
      found = true;
    }
    for (const [n, c] of Object.entries(CHECKS)) if (c.tests?.includes(test) && names.includes(n)) (plan.checks.add(n), (found = true));
    if (/(^|\/)test_[^/]*\.py$/.test(test) && !test.endsWith("test_fingerprint.py") && existsSync(join(ROOT, test))) {
      plan.python = addAll(plan.python, [test]);
      found = true;
    }
    if (test.startsWith("tools/tests/")) {
      // A class other tests use (JarPortTest's expect, PackCheckFixtures): the tests that name it.
      const word = new RegExp(`\\b${javaClass(test)}\\b`);
      for (const [other, text] of javaTests()) if (other !== test && word.test(text)) found = runTest(other, seen) || found;
    }
    return found;
  };

  for (const f of changed) {
    const before = plan.why.length;
    const py = readers(f);
    if (py.length) {
      for (const t of py) runTest(t);
      plan.why.push(`${f}: ${py.length} python test(s) read it`);
    }
    for (const [n, r] of reads) if (r.has(f)) (plan.checks.add(n), plan.why.push(`${f}: ${n} compiles or reads it`));
    for (const [n, r] of Object.entries(also)) if (names.includes(n) && r.has(f)) (plan.checks.add(n), plan.why.push(`${f}: ${n} reads it`));
    if (f.startsWith("tools/tests/") && f.endsWith(".java")) {
      if (!runTest(f)) {
        // Named by no check: self-test compiles every file of tools/tests on its source path.
        plan.checks.add("self-test");
        plan.suites = "all";
        plan.why.push(`${f}: no check names it; every self-test suite compiles with tools/tests on its source path`);
      } else plan.why.push(`${f}: runs itself`);
      continue;
    }
    if (/\.py$/.test(f) && runTest(f)) {
      plan.why.push(`${f}: runs itself`);
      continue;
    }
    if ((f.startsWith(PORT + "/") && f.endsWith(".java")) || ASM.includes(f)) {
      plan.checks.add("jar-port");
      plan.jarTests = "all";
      if (inJar(f)) (plan.checks.add("self-test"), (plan.suites = addAll(plan.suites, ["port", "port-scaffold", "port-repair"])));
      plan.why.push(`${f}: the porter: its tests and self-test's port suites`);
      continue;
    }
    if (f.startsWith("knowledge/standins/")) {
      plan.checks.add("jar-port");
      plan.jarTests = "all";
      plan.why.push(`${f}: stand-in source: runs jar-port`);
      continue;
    }
    if (!inJar(f)) {
      if (plan.why.length === before) plan.why.push(`${f}: nothing reads it`);
      continue;
    }
    if (!f.endsWith(".java")) {
      // Data the jar carries: the tests that name its path.
      const named = [...javaTests()].filter(([, text]) => text.includes(`"${f}"`) || text.includes(`/${f}"`)).map(([test]) => test);
      let found = false;
      for (const t of named) found = runTest(t) || found;
      if (found || py.length) {
        plan.why.push(`${f}: ${named.map(javaClass).join(", ") || "no java test"} name it`);
        continue;
      }
    }
    jarWide(f);
    plan.why.push(`${f}: code or data the jar carries, which no test names: the jar's checks that reach it`);
  }
  if (plan.python === "all" || plan.python.size) plan.checks.add("python");
  for (const n of [...plan.checks]) if (!names.includes(n)) plan.checks.delete(n);
  return plan;
}

/** Whether the run can use the checkout's code for self-test instead of a jar built first: no code the jar carries changed. */
export function selfTestFromSource(changed: string[] | null, plan: Plan): boolean {
  if (changed === null) return false;
  if ([...plan.checks].some((n) => n !== "self-test" && CHECKS[n].jar)) return false;
  return !changed.some((f) => inJar(f) && f.endsWith(".java") && !f.startsWith("tools/tests/") && !f.startsWith("knowledge/standins/"));
}

/** The available comparison and the files changed, including staged, unstaged and new files. */
function changes(base?: string, root = ROOT): { base: string; files: string[] } | null {
  const git = (...a: string[]) => Bun.spawnSync(["git", ...a], { cwd: root, stdout: "pipe", stderr: "pipe" });
  const commit = (ref: string) => git("rev-parse", "--verify", "--quiet", ref + "^{commit}").exitCode === 0;
  let label = base ?? "origin/main";
  if (base === undefined) {
    base = git("merge-base", "HEAD", "origin/main").stdout.toString().trim();
    if (!base) {
      base = commit("HEAD^") ? "HEAD^" : "HEAD";
      label = base === "HEAD" ? "HEAD (working tree only)" : base;
    }
  }
  if (!commit(base)) return null;
  const listed = git("diff", "--no-renames", "--name-only", "-z", base, "HEAD", "--");
  const status = git("status", "--porcelain=v1", "-z", "--no-renames", "--untracked-files=all");
  if (listed.exitCode !== 0 || status.exitCode !== 0) return null;
  const committed = listed.stdout.toString().split("\0").filter(Boolean);
  const working = status.stdout.toString().split("\0").filter(Boolean).map((line) => line.slice(3));
  const files = [...new Set([...committed, ...working])].sort();
  // With no visible parent and no edits, Git cannot tell what the checked-out commit changed.
  if (label === "HEAD (working tree only)" && files.length === 0) return null;
  return { base: label, files };
}

export function changedFiles(base?: string, root = ROOT): string[] | null {
  return changes(base, root)?.files ?? null;
}

// ---------------------------------------------------------------------------------------------- running

type Result = { line: string; ok: boolean };

/** The first real error in a failed command's output, as mmt why names it (tools/cli/Why.java, run from source: it needs
 * only the JDK); null when it finds none or cannot run, and the raw output alone is shown. */
export async function rootCause(output: string, javaExe?: string): Promise<string | null> {
  if (!output.trim()) return null;
  const whyDir = compiledWhyDir();
  const why = whyDir ? ["-cp", whyDir, "Why", "-"] : [join(ROOT, "tools", "cli", "Why.java"), "-"];
  try {
    const proc = Bun.spawn(javaExe ? [javaExe, QUICK, ...why] : java(why), { cwd: ROOT, stdin: "pipe", stdout: "pipe", stderr: "pipe" });
    proc.stdin.write(output);
    proc.stdin.end();
    const [said, code] = await Promise.all([new Response(proc.stdout).text(), proc.exited]);
    // 0: an error was found; 1: none was; 2 or a JVM that failed: no verdict.
    if (code !== 0 || !said.trim()) return null;
    // Why labels each verdict with its source; here that is always standard input.
    return said.trimEnd().replace(/^stdin: /gm, "");
  } catch {
    return null;
  }
}

/** A failed command's block: its root cause first when mmt why names one, then the end of what it printed. */
export async function failure(name: string, took: string, shown: string, out: string, err: string, javaExe?: string): Promise<string> {
  const tail = `${out.slice(-4000)}${err.slice(-4000)}`;
  const cause = await rootCause(`${out}\n${err}`, javaExe);
  if (!cause) return `FAIL ${name} (${took} s): ${shown}\n${tail}`;
  return `FAIL ${name} (${took} s): ${shown}\n` +
    `root cause (mmt why):\n${cause.replace(/^/gm, "  ")}\n` +
    `last output:\n${tail}`;
}

export async function execute(name: string, command: Command, javaExe?: string): Promise<Result> {
  const started = performance.now();
  let proc;
  try {
    proc = Bun.spawn(command.argv, { cwd: ROOT, env: { ...process.env, ...command.env }, stdout: "pipe", stderr: "pipe" });
  } catch (error) {
    return { line: `FAIL ${name}: ${command.argv[0]} could not start: ${error}`, ok: false };
  }
  const [out, err, code] = await Promise.all([new Response(proc.stdout).text(), new Response(proc.stderr).text(), proc.exited]);
  const took = ((performance.now() - started) / 1000).toFixed(0);
  const shown = command.argv.join(" ");
  if (code !== 0) return { line: await failure(name, took, shown, out, err, javaExe), ok: false };
  command.onSuccess?.();
  const last = out.trim().split(/\r?\n/).pop()?.slice(0, 160) ?? "";
  return { line: `ok   ${name} (${took} s): ${shown.slice(-90)}  ${last.startsWith("{") ? "" : last}`, ok: true };
}

/** Runs work once a slot is free (Slots.run with the check's lane rank). */
type Gate = <T>(work: () => Promise<T>) => Promise<T>;

async function runCheck(name: string, plan: Plan, fromSource: boolean, gate: Gate): Promise<Result> {
  const started = performance.now();
  const lines: string[] = [];
  let ok = true;
  try {
    for (const step of await CHECKS[name].steps(plan, fromSource)) {
      const results = "together" in step ? await Promise.all(step.together.map((c) => gate(() => execute(name, c)))) : [await gate(() => execute(name, step))];
      lines.push(...results.map((r) => r.line));
      if (!results.every((r) => r.ok)) {
        ok = false;
        // A failed compile stops the check: its tests cannot run.
        if (!("together" in step) && basename(step.argv[0]).startsWith("javac")) break;
      }
    }
  } catch (error) {
    lines.push(`FAIL ${name}: ${error instanceof Error ? error.message : error}`);
    ok = false;
  }
  lines.push(`${ok ? "ok  " : "FAIL"} ${name} done in ${((performance.now() - started) / 1000).toFixed(0)} s`);
  return { line: lines.join("\n"), ok };
}

/** Whether the demo mod's Gradle wrapper distribution is unpacked in this user's Gradle home. */
function gradleUnpacked(): boolean {
  const props = readFileSync(join(ROOT, FIXTURE, "gradle/wrapper/gradle-wrapper.properties"), "utf8");
  const url = props.match(/distributionUrl=(.*)/)?.[1]?.replaceAll("\\:", ":").trim() ?? "";
  const dist = join(process.env.GRADLE_USER_HOME ?? join(homedir(), ".gradle"), "wrapper", "dists", basename(url).replace(/\.zip$/, ""));
  return existsSync(dist) && readdirSync(dist).some((hash) => readdirSync(join(dist, hash)).some((f) => f.endsWith(".ok")));
}

async function stopFixtureDaemons() {
  const checks = join(ROOT, ".runs", "checks");
  if (!existsSync(checks) || !existsSync(join(ROOT, JAR))) return;
  const copies = readdirSync(checks).map((c) => join(checks, c, "prism-lab")).filter((c) => existsSync(join(c, ".mmt", "portable", "gradle-daemons")));
  await Promise.all(copies.map((c) => Bun.spawn(java(["-jar", JAR, "game-stop", "--root", c, "--json"]), { cwd: ROOT, stdout: "ignore", stderr: "ignore" }).exited));
}

/** How many commands the checks run at once: one per core this process may use. Unbounded, a --all run started every
 * check and every python test at once (about 35 processes); on a 4-core Windows runner self-test's perf suite then
 * passed its 120 s limit twice in a row (run 48439566546). */
export const PARALLEL = availableParallelism();

/** At most size commands at once. A waiting command of a lower rank (an earlier lane) goes first, so a lane that has
 * started runs its next command before a later lane starts; equal ranks go in the order they asked. Slots are handed
 * out once the current turn's work is done (setImmediate), never on the spot: a lane that asked a few awaits later
 * (a Gradle lane awaits the wrapper first) took its slot after short lanes had taken them all, and the longest lanes
 * started 30 s late. */
export class Slots {
  private free: number;
  private pumping = false;
  private readonly waiting: { rank: number; go: () => void }[] = [];
  constructor(readonly size: number) {
    this.free = Math.max(1, size);
  }

  async run<T>(rank: number, work: () => Promise<T>): Promise<T> {
    await new Promise<void>((go) => {
      const at = this.waiting.findIndex((w) => w.rank > rank);
      this.waiting.splice(at < 0 ? this.waiting.length : at, 0, { rank, go });
      this.pump();
    });
    try {
      return await work();
    } finally {
      this.free++;
      this.pump();
    }
  }

  private pump() {
    if (this.pumping) return;
    this.pumping = true;
    setImmediate(() => {
      this.pumping = false;
      while (this.free > 0 && this.waiting.length) {
        this.free--;
        this.waiting.shift()!.go();
      }
    });
  }
}

/** About how long each check takes on a 4-core Windows runner beside the others (run 48444435042): lanes start longest
 * first, so the run does not end on a long check started last. The Gradle lane runs its checks one after another and
 * was the last to finish in every run measured; started late, it made the run 90 s longer. A check not listed counts as
 * 30 s. */
const SECONDS: Record<string, number> = {
  fast: 100, "port-plan": 30, "legacy-agent": 10, "hidden-window": 12, "runtime-natives": 7, "fastlane-isolation": 140,
  "self-test": 125, "build-setup": 100, "bun-tests": 80, python: 75, fingerprint: 65, "jar-port": 60, launcher: 60, zip: 50,
  "port-preflight": 45, "console-accessor": 30, "checkout-data": 10, "agent-world-open": 10,
};
const seconds = (lane: string[]) => lane.reduce((sum, n) => sum + (SECONDS[n] ?? 30), 0);

/** The checks of rest as lanes, in the order they start: the Gradle checks share one lane (one warm daemon); the lane of
 * the Gradle leader, when the wrapper still has to be unpacked, goes first, then the longest. */
export function lanesOf(rest: string[], unpacked: boolean): { lanes: string[][]; leader?: string } {
  const gradle = GRADLE.filter((n) => rest.includes(n));
  const lanes: string[][] = rest.filter((n) => !gradle.slice(1).includes(n)).map((n) => (gradle.length && n === gradle[0] ? gradle : [n]));
  // On a machine whose Gradle wrapper is not unpacked yet, one Gradle check unpacks it before the others start:
  // two at once failed unpacking the same zip on Windows ("another program has it open"). Prefer build-setup.
  const leader = unpacked ? undefined : (["build-setup", "fast", "fastlane-isolation"].find((n) => rest.includes(n)) ??
    lanes.flat().find((n) => STARTS_GRADLE.has(n)));
  const first = (lane: string[]) => (leader && lane.includes(leader) ? 1 : 0);
  lanes.sort((a, b) => first(b) - first(a) || seconds(b) - seconds(a));
  return { lanes, leader };
}

/** Runs each lane's checks in order, lanes side by side; one gets the check and its lane's rank (0 starts first). A
 * Gradle check other than the leader waits, holding no slot, until the leader is done. */
export async function runLanes(lanes: string[][], leader: string | undefined, one: (name: string, rank: number) => Promise<unknown>) {
  let unpack = () => {};
  const unpacked = leader ? new Promise<void>((done) => (unpack = done)) : Promise.resolve();
  await Promise.all(lanes.map(async (lane, rank) => {
    for (const n of lane) {
      if (STARTS_GRADLE.has(n) && n !== leader) await unpacked;
      try {
        await one(n, rank);
      } finally {
        if (n === leader) unpack();
      }
    }
  }));
}

/** Runs package first, alone, then the other checks side by side, at most parallel commands at once, printing each
 * check's block whole; the failed names. */
export async function runAll(names: string[], plan: Plan, fromSource: boolean, parallel = PARALLEL): Promise<string[]> {
  const failed: string[] = [];
  const slots = new Slots(parallel);
  const one = async (name: string, rank = 0) => {
    const result = await runCheck(name, plan, fromSource, (work) => slots.run(rank, work));
    console.log(result.line);
    if (!result.ok) failed.push(name);
    return result.ok;
  };
  let rest = names.filter((n) => n !== "package");
  if (names.includes("package") && !(await one("package"))) {
    const jar = rest.filter((n) => CHECKS[n].jar && !(n === "self-test" && fromSource));
    if (jar.length) console.log(`FAIL not run, as package failed: ${jar.join(", ")}`);
    failed.push(...jar);
    rest = rest.filter((n) => !jar.includes(n));
  }
  const starts = rest.some((n) => STARTS_GRADLE.has(n));
  const { lanes, leader } = lanesOf(rest, !starts || gradleUnpacked());
  await runLanes(lanes, leader, one);
  return names.filter((n) => failed.includes(n));
}

export async function main(argv: string[]): Promise<number> {
  const args = { only: "", landing: false, all: false, base: "", list: false, windows: false };
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    if (a === "--only") args.only = argv[++i] ?? "";
    else if (a === "--base") args.base = argv[++i] ?? "";
    else if (a === "--landing") args.landing = true;
    else if (a === "--all") args.all = true;
    else if (a === "--list") args.list = true;
    else if (a === "--windows") args.windows = true;
    else if (a === "-h" || a === "--help") {
      console.log(readFileSync(import.meta.path, "utf8").match(/\/\*\*([\s\S]*?)\*\//)![1].replace(/^ \* ?/gm, ""));
      return 0;
    } else {
      console.error(`Unknown argument ${a}; --help lists them`);
      return 2;
    }
  }
  const here = WINDOWS ? "nt" : "posix";
  let names = Object.entries(CHECKS).filter(([, c]) => !c.systems || c.systems.includes(here)).map(([n]) => n);
  if (args.windows) names = names.filter((n) => WINDOWS_CHECKS.includes(n));
  if (args.list) {
    console.log(names.join("\n"));
    return 0;
  }
  let plan = everything(names);
  if (args.only) {
    const wanted = args.only.split(",").map((s) => s.trim());
    const unknown = wanted.filter((w) => !(w in CHECKS));
    if (unknown.length) {
      console.error(`No check ${unknown.join(", ")}. Checks: ${Object.keys(CHECKS).join(", ")}`);
      return 2;
    }
    if (wanted.some((w) => CHECKS[w].jar) && !wanted.includes("package")) wanted.unshift("package");
    names = names.filter((n) => wanted.includes(n));
    plan = everything(names);
  }
  const selection = args.only || args.all ? null : changes(args.base || undefined);
  if (selection === null && !(args.only || args.all)) {
    console.log(`${args.base ? `Cannot compare with ${args.base}` : "No comparable history or working-tree edits"}: running every check`);
  }
  let fromSource = false;
  if (selection !== null) {
    const { base, files: changed } = selection;
    plan = affected(changed, names);
    fromSource = selfTestFromSource(changed, plan);
    if ([...plan.checks].some((n) => CHECKS[n].jar && !(n === "self-test" && fromSource))) plan.checks.add("package");
    names = names.filter((n) => plan.checks.has(n));
    const parts = [
      plan.suites !== "all" && plan.checks.has("self-test") ? `self-test: ${[...plan.suites].join(", ")}${fromSource ? ", from the checkout" : ""}` : "",
      plan.jarTests !== "all" && plan.checks.has("jar-port") ? `jar-port: ${[...plan.jarTests].map(javaClass).join(", ")}` : "",
      plan.python !== "all" && plan.checks.has("python") ? `python: ${[...plan.python].map((p) => basename(p)).join(", ")}` : "",
    ].filter(Boolean);
    console.log(`${changed.length} files changed against ${base}: running ${names.join(", ") || "nothing"}` +
      (parts.length ? ` (${parts.join("; ")})` : "") + "; --all runs every check");
    for (const why of plan.why.slice(0, 12)) console.log(`  ${why}`);
    if (plan.why.length > 12) console.log(`  ... and ${plan.why.length - 12} more`);
  }
  const edited = new Set(selection?.files ?? []);
  const later = args.landing ? names.filter((n) => STARTS_GRADLE.has(n) && !CHECKS[n].tests?.some((t) => edited.has(t))) : [];
  if (later.length) console.log(`Not run here (they build the demo mod with Gradle; use --all by hand): ${later.join(", ")}`);
  names = names.filter((n) => !later.includes(n));
  defaultHome();
  const started = performance.now();
  const runId = `dev-test-${Date.now().toString(36)}-${process.pid}`;
  let failed: string[];
  const checkTimings: { name: string; ms: number }[] = [];
  const origRunAll = runAll;
  try {
    const slots = new Slots(PARALLEL);
    const failedList: string[] = [];
    const one = async (name: string, rank = 0) => {
      const t0 = performance.now();
      const result = await runCheck(name, plan, fromSource, (work) => slots.run(rank, work));
      const ms = performance.now() - t0;
      checkTimings.push({ name, ms });
      emitStage({ run: runId, cmd: "dev-test", stage: name, parent: "total", ms, bytes_in: 0, bytes_out: 0, items: 1, cpu_s: 0, peak_mb: Math.round(process.memoryUsage().rss / 1e6 * 10) / 10 });
      console.log(result.line);
      if (!result.ok) failedList.push(name);
      return result.ok;
    };
    let rest = names.filter((n) => n !== "package");
    if (names.includes("package") && !(await one("package"))) {
      const jar = rest.filter((n) => CHECKS[n].jar && !(n === "self-test" && fromSource));
      if (jar.length) console.log(`FAIL not run, as package failed: ${jar.join(", ")}`);
      failedList.push(...jar);
      rest = rest.filter((n) => !jar.includes(n));
    }
    const starts = rest.some((n) => STARTS_GRADLE.has(n));
    const { lanes, leader } = lanesOf(rest, !starts || gradleUnpacked());
    await runLanes(lanes, leader, one);
    failed = names.filter((n) => failedList.includes(n));
    void origRunAll;
  } finally {
    // Only the checks that build a copy of the demo mod leave its Gradle daemons running.
    if (names.some((n) => GRADLE.includes(n) || n === "hidden-window")) await stopFixtureDaemons();
  }
  const totalMs = performance.now() - started;
  const cpu = process.cpuUsage();
  emitStage({ run: runId, cmd: "dev-test", stage: "total", ms: totalMs, bytes_in: 0, bytes_out: 0, items: names.length, cpu_s: (cpu.user + cpu.system) / 1e6, peak_mb: Math.round(process.memoryUsage().rss / 1e6 * 10) / 10 });
  console.log(`${names.length - failed.length} of ${names.length} checks passed in ${(totalMs / 1000).toFixed(0)} s` +
    (failed.length ? `; failed: ${failed.join(", ")}` : ""));
  return failed.length ? 1 : 0;
}

if (import.meta.main) process.exit(await main(process.argv.slice(2)));
