#!/usr/bin/env bun
/**
 * `mmt diff-trace`: run the same code on HotSpot and on a Blood runtime and name the first thing Blood saw differently.
 *
 *   mmt diff-trace [--version 1.21.1] [--runtime client|server]
 *                  [--main a.b.Main | --call a.b.Class.method] [--jar extra.jar]...
 *                  [--into owner|package/]... [--depth N] [--max-steps N] [--out DIR]
 *
 * The game's classes (and --jar) are rewritten to report every call's result; both VMs run those same bytes. Blood
 * runs under a step budget that grows until the difference is inside it, so early differences answer in seconds.
 * A difference at a call into code that was not rewritten (a library, the JDK) reruns with that class rewritten too.
 */
import { createHash } from "node:crypto";
import { closeSync, copyFileSync, cpSync, existsSync, linkSync, mkdirSync, openSync, readdirSync, readFileSync, readSync, rmSync, statSync, writeFileSync } from "node:fs";
import { basename, join, relative, resolve } from "node:path";
import { findBlood } from "./bindings/verify.ts";
import { compare, describe, parseSites, type Comparison, type Site } from "./difftrace/compare.ts";
import { runGame } from "./hidden-game.ts";
import { cacheRoot, findJdk, mcInputs, type McInputs } from "./mc-inputs.ts";
import { findJmods, workspace } from "./workspace.ts";

const here = join(import.meta.dir, "difftrace");
const SINK = "java/lang/MmtTrace";

interface Options {
  version: string;
  runtime: "client" | "server";
  main: string;
  call: string | null;
  jars: string[];
  into: string[];
  depth: number;
  maxSteps: number | null;
  out: string;
}

function parse(argv: string[]): Options {
  const o: Options = {
    version: "1.21.1", runtime: "client", main: "net.minecraft.client.main.Main", call: null, jars: [], into: [],
    depth: 12, maxSteps: null, out: join(workspace.mmt, ".runs", "diff-trace"),
  };
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    const v = () => {
      if (++i >= argv.length) throw new Error(`${a} needs a value`);
      return argv[i];
    };
    if (a === "--version") o.version = v();
    else if (a === "--runtime") o.runtime = v() as Options["runtime"];
    else if (a === "--main") o.main = v();
    else if (a === "--call") o.call = v();
    else if (a === "--jar") o.jars.push(resolve(v()));
    else if (a === "--into") o.into.push(v().replaceAll(".", "/"));
    else if (a === "--depth") o.depth = Number(v());
    else if (a === "--max-steps") o.maxSteps = Number(v());
    else if (a === "--out") o.out = resolve(v());
    else throw new Error(`unknown option ${a}`);
  }
  if (!["client", "server"].includes(o.runtime)) throw new Error("--runtime is client or server");
  if (o.runtime === "server" && !o.call) throw new Error("--runtime server needs --call: blood-jvm starts at a static method");
  return o;
}

function sh(argv: string[], cwd?: string) {
  const r = Bun.spawnSync(argv, { cwd, stdout: "pipe", stderr: "pipe" });
  if (r.exitCode !== 0) throw new Error(`${basename(argv[0])} failed:\n${(r.stdout.toString() + r.stderr.toString()).slice(-4000)}`);
  return r.stdout.toString();
}

const hashOf = (parts: (string | Uint8Array)[]) => {
  const h = createHash("sha256");
  for (const p of parts) h.update(p);
  return h.digest("hex").slice(0, 16);
};

function sourceFiles(dir: string): string[] {
  return readdirSync(dir, { withFileTypes: true }).flatMap((e) => {
    if (e.name === ".blood" || e.name === "build") return [];
    const path = join(dir, e.name);
    return e.isDirectory() ? sourceFiles(path) : [path];
  }).sort();
}

/** The runtime built from its checkout, once per source state. */
export function runtimeBinary(runtime: "client" | "server", out: string): string {
  const env = runtime === "client" ? process.env.MC_CLIENT_BLOOD_RUNTIME : process.env.MC_HYPER_BLOOD_JVM;
  if (env) return env;
  const dir = runtime === "client" ? join(workspace.client, "blood-client-runtime") : join(workspace.server, "blood-jvm");
  if (!existsSync(dir)) throw new Error(`no ${dir}; set ${runtime === "client" ? "MC_CLIENT_HYPER_ROOT" : "MC_HYPER_ROOT"}`);
  const files = sourceFiles(dir);
  if (!files.some((f) => f.endsWith(".blood") && readFileSync(f, "utf8").includes(SINK)))
    throw new Error(`${dir} has no ${SINK} sink; update that checkout`);
  const binary = join(out, "bin", `${runtime}-${hashOf(files.flatMap((f) => [relative(dir, f), readFileSync(f)]))}`);
  if (!existsSync(binary)) {
    const blood = findBlood();
    if (!blood) throw new Error("no Blood compiler; set BLOOD");
    mkdirSync(join(out, "bin"), { recursive: true });
    console.log(`building ${basename(dir)} ...`);
    sh([blood, "build", "-o", binary, "."], dir);
  }
  return binary;
}

/** Entry points around the target: MmtMain starts it and is never rewritten, so both runtimes begin at MmtHarness.run. */
const harnessSources = (call: string) => ({
  "MmtHarness.java": `public class MmtHarness {\n  public static void run() throws Throwable { ${call}(); }\n}\n`,
  "MmtMain.java": "public class MmtMain {\n  public static void main(String[] args) throws Throwable { MmtHarness.run(); }\n}\n",
});

/** A static no-argument method wrapped so both runtimes can start it. */
function harness(call: string, inputs: McInputs, jars: string[], out: string): string {
  const dot = call.replace(/\(.*/, "").lastIndexOf(".");
  if (dot < 0) throw new Error("--call takes a.b.Class.method");
  const owner = call.slice(0, dot).replaceAll("/", ".").replaceAll("$", ".");
  // A call statement compiles for void and non-void alike; the rewritten call site reports what it returned.
  const sources = harnessSources(`${owner}.${call.slice(dot + 1).replace(/\(.*/, "")}`);
  const src = join(out, "harness", hashOf([...Object.values(sources), inputs.version, ...jars.map((p) => hashOf([readFileSync(p)]))]));
  const jar = join(src, "harness.jar");
  if (existsSync(jar)) return jar;
  mkdirSync(join(src, "classes"), { recursive: true });
  for (const [file, text] of Object.entries(sources)) writeFileSync(join(src, file), text);
  sh([join(inputs.javaHome, "bin", "javac"), "-d", join(src, "classes"), "-cp", [...jars, inputs.clientJar, ...inputs.libraries].join(":"),
    ...Object.keys(sources).map((f) => join(src, f))]);
  sh([join(inputs.javaHome, "bin", "jar"), "--create", "--file", jar, "-C", join(src, "classes"), "."]);
  return jar;
}

/** Instrument.java kept running: it indexes the platform once and rewrites on request. */
class Rewriter {
  private process: ReturnType<typeof Bun.spawn<"pipe", "pipe", "inherit">> | null = null;
  private replies: AsyncIterator<string> | null = null;
  constructor(private inputs: McInputs) {}

  private start() {
    const argv = [join(findJdk((m) => m >= 24), "bin", "java"), join(here, "Instrument.java"), "--jdk", this.inputs.javaHome,
      ...[...this.inputs.libraries, this.inputs.clientJar].flatMap((l) => ["--resolve", l])];
    this.process = Bun.spawn(argv, { stdin: "pipe", stdout: "pipe", stderr: "inherit" });
    const stdout = this.process.stdout;
    this.replies = (async function* () {
      let rest = "";
      for await (const chunk of stdout) {
        const parts = (rest + new TextDecoder().decode(chunk)).split("\n");
        rest = parts.pop()!;
        yield* parts;
      }
    })();
  }

  async request(args: string[]) {
    if (!this.process) this.start();
    this.process!.stdin.write(args.join("\t") + "\n");
    this.process!.stdin.flush();
    const reply = await this.replies!.next();
    if (reply.value !== "ok") throw new Error(`rewriting failed: ${reply.value ?? "the rewriter stopped"}`);
  }

  close() {
    this.process?.stdin.end();
  }
}

interface Prepared {
  /** Rewritten jars in place of their originals, by original path. */
  replaced: Map<string, string>;
  jdkOut: string;
  sink: string;
  sites: Map<number, Site>;
  key: string;
}

/**
 * Rewrites in layers, each cached by content: the game once per version, then --jar, then only what --into names. A
 * new target or one more drill step costs a second, not another pass over the game.
 */
async function instrument(rewriter: Rewriter, inputs: McInputs, extra: string[], into: string[], out: string): Promise<Prepared> {
  const sources = [readFileSync(join(here, "Instrument.java")), readFileSync(join(here, "MmtTrace.java"))];
  const name = (jar: string, i: number) => `${i}-${basename(jar)}`;
  let sites = "";
  let jdkOut = "";

  // Platform classes rewritten by earlier layers carry over; a later layer overwrites what it rewrites again.
  const layer = async (key: string, jars: string[], only: string[], prepare?: (dir: string) => void) => {
    const dir = join(out, "instrumented", key);
    if (!existsSync(join(dir, "done"))) {
      rmSync(dir, { recursive: true, force: true });
      mkdirSync(join(dir, "jdk"), { recursive: true });
      if (jdkOut) cpSync(jdkOut, join(dir, "jdk"), { recursive: true });
      prepare?.(dir);
      // Numbering continues after the layers below so ids stay unique.
      await rewriter.request(["--sites", join(dir, "sites.tsv"), "--first", String(sites.split("\n").length),
        ...only.flatMap((i) => ["--only", i]), ...jars.flatMap((jar, i) => ["--jar", `${jar}=${join(dir, name(jar, i))}`]),
        ...(only.length ? ["--jdk-out", join(dir, "jdk")] : [])]);
      writeFileSync(join(dir, "done"), "");
    }
    sites += readFileSync(join(dir, "sites.tsv"), "utf8");
    jdkOut = join(dir, "jdk");
    return dir;
  };

  let key = hashOf([...sources, readFileSync(inputs.clientJar)]);
  const game = await layer(key, [inputs.clientJar], [], (dir) => {
    mkdirSync(join(dir, "sink"), { recursive: true });
    sh([join(inputs.javaHome, "bin", "javac"), "--patch-module", `java.base=${here}`, "-d", join(dir, "sink"), join(here, "MmtTrace.java")]);
  });
  const replaced = new Map([[inputs.clientJar, join(game, name(inputs.clientJar, 0))]]);
  if (extra.length) {
    key = hashOf([key, ...extra.map((p) => hashOf([readFileSync(p)]))]);
    const dir = await layer(key, extra, []);
    extra.forEach((jar, i) => replaced.set(jar, join(dir, name(jar, i))));
  }
  if (into.length) {
    // One layer per --into or drill step, each on top of the last.
    for (const added of into) {
      const owner = added.split(".")[0];
      const libraries = /^(java|javax|jdk|sun|com\/sun)\//.test(owner) ? [] : inputs.libraries.filter((jar) => {
        const names = Bun.spawnSync(["unzip", "-Z1", jar]).stdout.toString().split("\n");
        return names.some((n) => (owner.endsWith("/") ? n.startsWith(owner) : n === `${owner}.class`));
      });
      key = hashOf([key, added]);
      // A library rewritten by an earlier step is rewritten from its original with every class named so far.
      const only = libraries.length ? into.slice(0, into.indexOf(added) + 1) : [added];
      const dir = await layer(key, libraries, only);
      libraries.forEach((jar, i) => replaced.set(jar, join(dir, name(jar, i))));
    }
  }
  return { replaced, jdkOut, sink: join(game, "sink"), key, sites: parseSites(sites) };
}

function place(from: string, to: string) {
  mkdirSync(join(to, ".."), { recursive: true });
  try {
    linkSync(from, to);
  } catch {
    copyFileSync(from, to);
  }
}

function jdkJars(prepared: Prepared, inputs: McInputs, dir: string): string | null {
  const modules = readdirSync(prepared.jdkOut);
  if (!modules.length) return null;
  const jar = join(dir, "jdk-rewritten.jar");
  sh([join(inputs.javaHome, "bin", "jar"), "--create", "--file", jar, ...modules.flatMap((m) => ["-C", join(prepared.jdkOut, m), "."])]);
  return jar;
}

interface BloodRun {
  trace: string;
  result: string;
  events: number;
  stepLimited: boolean;
  seconds: number;
}

async function runBlood(o: Options, inputs: McInputs, p: Prepared, binary: string, main: string, extra: string[], steps: number, dir: string): Promise<BloodRun> {
  const clientDir = join(dir, "client");
  rmSync(clientDir, { recursive: true, force: true });
  mkdirSync(join(clientDir, "mods"), { recursive: true });
  const at = (jar: string) => p.replaced.get(jar) ?? jar;
  const jdk = jdkJars(p, inputs, dir);
  let argv: string[];
  if (o.runtime === "client") {
    for (const lib of inputs.libraries) place(at(lib), join(clientDir, "libraries", relative(join(cacheRoot(), "client", "libraries"), lib)));
    extra.forEach((jar, i) => place(at(jar), join(clientDir, "mods", `${i}-${basename(jar)}`)));
    if (jdk) place(jdk, join(clientDir, "mods", "jdk-rewritten.jar"));
    const jmods = existsSync(join(inputs.javaHome, "jmods")) ? join(inputs.javaHome, "jmods") : findJmods();
    argv = [binary, "probe", "--client-dir", clientDir, "--jar", at(inputs.clientJar), "--main-class", main,
      ...(jmods ? ["--jmods", jmods] : []), "--max-steps", String(steps)];
  } else {
    // blood-jvm loads one jar: everything on the classpath, earlier entries winning.
    const one = join(o.out, "merged", `${p.key}.jar`);
    if (!existsSync(one)) {
      const merged = join(clientDir, "merged");
      mkdirSync(merged, { recursive: true });
      const order = [...(jdk ? [jdk] : []), ...extra.map(at), at(inputs.clientJar), ...inputs.libraries.map(at)];
      // unzip exits 11 for a jar with no classes.
      for (const jar of order.reverse()) Bun.spawnSync(["unzip", "-o", "-q", jar, "*.class", "-d", merged]);
      mkdirSync(join(o.out, "merged"), { recursive: true });
      sh([join(inputs.javaHome, "bin", "jar"), "--create", "--no-compress", "--file", one, "-C", merged, "."]);
    }
    argv = [binary, "run-jar", one, "MmtHarness", "run", "()V"];
  }
  const trace = join(dir, "blood.trace");
  const stdout = join(dir, "blood.out");
  const started = performance.now();
  // Bun writes a file from its start without cutting it: a shorter run would keep the last one's tail.
  for (const file of [trace, stdout]) rmSync(file, { force: true });
  const run = Bun.spawn(argv, { stdout: Bun.file(stdout), stderr: Bun.file(trace) });
  await run.exited;
  const text = readFileSync(stdout, "utf8");
  const result = text.match(/^(PROBE_RESULT:|RUN_FAIL:|LOAD_FAIL:|RESULT) .*$/m)?.[0]
    ?? (text.split("\n").filter((l) => /error|exception|unhandled|fail/i.test(l)).slice(-3).join("\n") || `exit ${run.exitCode}`);
  let events = 0;
  for (const line of lines(trace)) if (line.startsWith("mmt ")) events++;
  const stack = text.match(/^CALL_STACK: .*$/m)?.[0];
  return {
    trace, events, stepLimited: /StepLimitExceeded/.test(result), seconds: (performance.now() - started) / 1000,
    result: stack ? `${result}\n${stack.slice(0, 600)}` : result,
  };
}

async function runHotSpot(o: Options, inputs: McInputs, p: Prepared, main: string, extra: string[], need: number, dir: string): Promise<{ trace: string; seconds: number; cached: boolean }> {
  const trace = join(dir, `hotspot-${p.key}-${hashOf([main])}.trace`);
  const meta = trace + ".limit";
  if (existsSync(trace) && existsSync(meta) && Number(readFileSync(meta, "utf8")) >= need) return { trace, seconds: 0, cached: true };
  const limit = Math.max(200_000, need * 2);
  rmSync(trace, { force: true });
  const rewritten = new Map(readdirSync(p.jdkOut).map((m) => [m, join(p.jdkOut, m)]));
  rewritten.set("java.base", rewritten.has("java.base") ? `${p.sink}:${rewritten.get("java.base")}` : p.sink);
  const patches = [...rewritten].map(([module, path]) => `--patch-module=${module}=${path}`);
  const jvm = [...patches, `-Dmmt.trace=${trace}`, `-Dmmt.limit=${limit}`, "-Xshare:off", "-Xss8m"];
  const at = (jar: string) => p.replaced.get(jar) ?? jar;
  const classpath = [...extra.map(at), at(inputs.clientJar), ...inputs.libraries.map(at), ...inputs.nativeJars];
  const started = performance.now();
  if (main === "net.minecraft.client.main.Main" && o.runtime === "client") {
    const run = await runGame({ inputs, dir: join(dir, "hotspot"), jvmArgs: jvm, classpath, timeoutSeconds: 900 });
    if (!existsSync(trace)) throw new Error(`HotSpot wrote no trace; see ${run.log}.err`);
  } else {
    for (const file of ["hotspot.out", "hotspot.err"]) rmSync(join(dir, file), { force: true });
    const run = Bun.spawn([join(inputs.javaHome, "bin", "java"), ...jvm, "-cp", classpath.join(":"), main], {
      stdout: Bun.file(join(dir, "hotspot.out")), stderr: Bun.file(join(dir, "hotspot.err")),
    });
    const timer = setTimeout(() => run.kill("SIGTERM"), 600_000);
    await run.exited;
    clearTimeout(timer);
    if (!existsSync(trace)) throw new Error(`HotSpot wrote no trace:\n${readFileSync(join(dir, "hotspot.err"), "utf8").slice(-2000)}`);
  }
  writeFileSync(meta, String(limit));
  return { trace, seconds: (performance.now() - started) / 1000, cached: false };
}

/** A trace can be gigabytes: read it a block at a time. */
export function* lines(path: string): Generator<string> {
  const fd = openSync(path, "r");
  const block = Buffer.alloc(1 << 20);
  let rest = "";
  try {
    for (;;) {
      const n = readSync(fd, block, 0, block.length, null);
      if (!n) break;
      const parts = (rest + block.toString("utf8", 0, n)).split("\n");
      rest = parts.pop()!;
      yield* parts;
    }
    if (rest) yield rest;
  } finally {
    closeSync(fd);
  }
}

export interface Finding {
  comparison: Comparison;
  sites: Map<number, Site>;
  blood: BloodRun;
  hotspotSeconds: number;
  steps: number;
  into: string[];
}

async function once(o: Options, inputs: McInputs, rewriter: Rewriter, binary: string, into: string[], dir: string): Promise<Finding> {
  const extra = [...o.jars];
  let main = o.main;
  if (o.call) {
    extra.unshift(harness(o.call, inputs, o.jars, o.out));
    main = "MmtMain";
  }
  const prepared = await instrument(rewriter, inputs, extra, into, o.out);
  let steps = o.maxSteps ?? 2_000_000;
  let hotspotSeconds = 0;
  for (;;) {
    const blood = await runBlood(o, inputs, prepared, binary, main, extra, steps, dir);
    if (!blood.events) throw new Error(`Blood reported no events. It said: ${blood.result}`);
    const hotspot = await runHotSpot(o, inputs, prepared, main, extra, blood.events, dir);
    hotspotSeconds += hotspot.seconds;
    const comparison = compare(lines(hotspot.trace), lines(blood.trace), prepared.sites);
    const d = comparison.divergence;
    // The budget ran out before anything differed: give Blood eight times as long.
    if (o.maxSteps === null && blood.stepLimited && o.runtime === "client" && (!d || d.kind === "stopped") && steps < 20_000_000_000) {
      console.log(`  same through ${comparison.agreed.toLocaleString("en-US")} events in ${steps.toLocaleString("en-US")} steps (${blood.seconds.toFixed(1)} s); running further`);
      steps *= 8;
      continue;
    }
    return { comparison, sites: prepared.sites, blood, hotspotSeconds, steps, into };
  }
}

/** The call Blood was inside when the streams parted, when it was not followed yet. */
export function drillTarget(comparison: Comparison, sites: Map<number, Site>, into: string[], bloodResult = ""): string | null {
  const call = comparison.divergence?.call;
  if (!call) return null;
  const what = sites.get(call.site)?.what ?? "";
  const owner = what.slice(0, what.indexOf("."));
  if (!owner || owner === "indy" || owner.startsWith("[") || into.includes(what)) return null;
  // Everything implements these: following one rewrites half the platform, and the caller already says what differed.
  if (/^java\/(util\/(Iterator|Collection|List|Set|Map|Queue|Deque|Comparator|function\/[A-Za-z]+)|lang\/(Iterable|CharSequence|Comparable|Runnable))$/.test(owner)) return null;
  // Blood said it cannot run this class or method at all: rewriting the class would hand it one and hide that.
  if (new RegExp(`(ClassNotFound|MethodNotFound|NativeBoundaryMissing)\\(${owner.replaceAll("$", "\\$")}[.)]`).test(bloodResult)) return null;
  const rewritten = [...sites.values()].some((s) => s.kind === "m" && s.where === what);
  return rewritten || /^java\/lang\/(Object|String|Thread|Class|System)\./.test(what) ? null : what;
}

export function explain(f: Finding): string {
  const { comparison: c, sites } = f;
  const d = c.divergence;
  const out: string[] = [];
  if (!d) {
    out.push(c.hotspotShort
      ? `No difference in ${c.agreed.toLocaleString("en-US")} events; HotSpot's trace ended first.`
      : `No difference: both ran the same ${c.agreed.toLocaleString("en-US")} events.`);
  } else {
    const headline = { value: "First different value", path: "First different step", stopped: "Blood stopped where HotSpot went on" }[d.kind];
    out.push(`${headline}, after ${c.agreed.toLocaleString("en-US")} identical events:`);
    out.push(`  HotSpot: ${describe(d.hotspot, sites)}`);
    out.push(`  Blood:   ${describe(d.blood, sites)}`);
    if (d.call && d.call !== d.hotspot) out.push(`  inside:  ${describe(d.call, sites)}`);
  }
  out.push(`Blood: ${f.blood.result}`);
  if (c.last.length) out.push("Last identical events:", ...c.last.slice(-6).map((e) => `  ${describe(e, sites)}`));
  if (c.skewCount) out.push(`Order skew tolerated ${c.skewCount} time(s):`, ...c.skew.slice(0, 5).map((s) => `  ${s}`));
  if (f.into.length) out.push(`Also rewritten: ${f.into.join(", ")}`);
  return out.join("\n");
}

export async function main(argv: string[]): Promise<number> {
  const o = parse(argv);
  const started = performance.now();
  mkdirSync(o.out, { recursive: true });
  const inputs = await mcInputs(o.version);
  const binary = runtimeBinary(o.runtime, o.out);
  const dir = join(o.out, `${o.runtime}-${o.version}`);
  mkdirSync(dir, { recursive: true });
  let into = [...o.into];
  const rewriter = new Rewriter(inputs);
  let finding = await once(o, inputs, rewriter, binary, into, dir);
  for (let depth = 0; depth < o.depth; depth++) {
    const target = drillTarget(finding.comparison, finding.sites, into, finding.blood.result);
    if (!target) break;
    console.log(explain(finding));
    console.log(`\n-- following ${target} and running again`);
    const deeper = await once(o, inputs, rewriter, binary, [...into, target], dir);
    // A runtime that answers the class natively runs none of its bytecode: the outer finding stands.
    const d = deeper.comparison.divergence;
    if (!d) {
      console.log(`Following ${target} hid the difference: Blood answers it differently from its own bytecode. The finding above stands.`);
      break;
    }
    into = [...into, target];
    finding = deeper;
  }
  rewriter.close();
  const report = explain(finding);
  writeFileSync(join(dir, "divergence.txt"), report + "\n");
  console.log(report);
  console.log(`Blood ${finding.blood.seconds.toFixed(1)} s, HotSpot ${finding.hotspotSeconds ? finding.hotspotSeconds.toFixed(1) + " s" : "cached"}, total ${((performance.now() - started) / 1000).toFixed(1)} s. Kept in ${dir}`);
  return finding.comparison.divergence ? 1 : 0;
}

if (import.meta.main) {
  try {
    process.exit(await main(Bun.argv.slice(2)));
  } catch (e) {
    console.error((e as Error).message);
    process.exit(2);
  }
}
