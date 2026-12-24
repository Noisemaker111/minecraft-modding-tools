#!/usr/bin/env bun
/**
 * `mmt gen-bindings`: the whole native boundary of a real client, and the LWJGL bindings, generated.
 *
 *   mmt gen-bindings [--version 1.21.1] [--version 26.3] [--pack DIR] [--out DIR] [--no-boot] [--no-verify]
 *
 * Per version it writes, under OUT/VERSION (default .runs/gen-bindings):
 *   report.md     the boundary by subsystem: what a real HotSpot boot hit, in order, and what Blood's source lacks
 *   census.json   every reachable native and every LWJGL binding, with call counts per phase
 *   lwjgl/        a Blood package with the C thunks and table
 *   adapter/      one file that binds it into blood-client-runtime
 */
import { existsSync, mkdirSync, readdirSync, readFileSync, rmSync, statSync, watch, writeFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { extractBloodRuntimeSymbols } from "./blood-symbols.ts";
import { bindingKey, emitPackage, runtimeFiles, needsEnv, type Binding } from "./bindings/codegen.ts";
import { verifyPackage, type Verification } from "./bindings/verify.ts";
import { runGame } from "./hidden-game.ts";
import { findJdk, mcInputs, minecraftMarkers, type McInputs } from "./mc-inputs.ts";
import { workspace } from "./workspace.ts";

const here = join(import.meta.dir, "bindings");

export interface NativeRow {
  owner: string;
  name: string;
  desc: string;
  jdk: boolean;
  byMods: boolean;
  callSites: number;
  chain: string;
}

export interface Census {
  stats: { appClasses: number; jdkClasses: number; modClasses: number; reachableMethods: number; reachableClasses: number; ms: number };
  natives: NativeRow[];
  lwjgl: Binding[];
  glNames: string[];
}

/** What the running game did to one method: calls before, during and after Minecraft.<init>. */
export interface Hit {
  native: boolean;
  first: number;
  counts: [number, number, number];
}

export function subsystemOf(owner: string): string {
  const lwjgl = owner.match(/^org\/lwjgl\/(?:util\/)?([a-z0-9_]+)\//)?.[1];
  if (lwjgl) return lwjgl === "system" ? "lwjgl-core" : lwjgl === "opengles" ? "opengl" : lwjgl;
  if (owner.startsWith("org/lwjgl/")) return "lwjgl-core";
  const rules: [RegExp, string][] = [
    [/^(jdk\/internal\/misc\/Unsafe|sun\/misc\/)/, "jdk-unsafe"],
    [/^java\/lang\/(invoke\/)|^jdk\/internal\/foreign\//, "jdk-invoke-ffm"],
    [/^(java\/lang\/reflect\/|jdk\/internal\/reflect\/)/, "jdk-reflect"],
    [/^(java\/lang\/(Thread|ref\/|VirtualThread|Continuation|ScopedValue)|java\/util\/concurrent\/|jdk\/internal\/vm\/)/, "jdk-threads"],
    [/^java\/lang\/(Class|ClassLoader|Package|Module|NamedPackage)|^jdk\/internal\/(loader|module)\//, "jdk-classloading"],
    [/^java\/lang\//, "jdk-lang"],
    [/^(java\/io\/|sun\/nio\/fs\/)/, "jdk-files"],
    [/^(sun\/nio\/ch\/|java\/nio\/)/, "jdk-channels"],
    [/^(java\/net\/|sun\/net\/|jdk\/net\/)/, "jdk-net"],
    [/^java\/util\/(zip|jar)\//, "jdk-zip"],
    [/^(java\/security\/|sun\/security\/|javax\/(crypto|net)\/|com\/sun\/crypto\/)/, "jdk-security"],
    [/^(java\/lang\/management|sun\/management|com\/sun\/management|jdk\/management)/, "jdk-management"],
  ];
  return rules.find(([re]) => re.test(owner))?.[1] ?? (/^(java|javax|jdk|sun|com\/sun)\//.test(owner) ? "jdk-other" : "library");
}

export function parseHits(text: string): Map<string, Hit> {
  const hits = new Map<string, Hit>();
  for (const line of text.split("\n")) {
    if (!line || line.startsWith("#")) continue;
    const [owner, name, desc, native, first, a, b, c] = line.split("\t");
    hits.set(`${owner}.${name}${desc}`, { native: native === "1", first: Number(first), counts: [Number(a), Number(b), Number(c)] });
  }
  return hits;
}

/** Which boundary methods Blood's client sources name: by exact owner, or for LWJGL by method name (raw `nfoo` or `foo`). */
export function bloodNames(runtimeDir: string): ((owner: string, name: string) => boolean) | null {
  if (!existsSync(runtimeDir)) return null;
  const index = extractBloodRuntimeSymbols(runtimeDir, "client");
  const compared = new Set<string>();
  for (const file of readdirSync(runtimeDir).filter((f) => /[^.]\.blood$/.test(f) && !f.includes("tests"))) {
    for (const m of readFileSync(join(runtimeDir, file), "utf8").matchAll(/\bname == "([A-Za-z0-9_$<>]+)"/g)) compared.add(m[1]);
  }
  return (owner, name) =>
    index.methods.has(`${owner}.${name}`)
    || (owner.startsWith("org/lwjgl/") && (compared.has(name) || (/^n[a-z]/.test(name) && compared.has(name.slice(1)))));
}

export interface Row {
  key: string;
  owner: string;
  name: string;
  subsystem: string;
  hit: Hit | null;
  inBlood: boolean | null;
  /** Static call sites in reachable code: the rank for what the run did not exercise. */
  callSites: number;
}

/** Reachable boundary methods joined with what the running game actually called. */
export function joinRows(census: Census, hits: Map<string, Hit>, inBlood: ((o: string, n: string) => boolean) | null) {
  const rows: Row[] = [];
  const seen = new Set<string>();
  const add = (owner: string, name: string, desc: string, reachable: boolean, callSites = 0) => {
    const key = `${owner}.${name}${desc}`;
    const hit = hits.get(key) ?? null;
    if ((!reachable && !hit) || seen.has(key)) return;
    seen.add(key);
    rows.push({ key, owner, name, subsystem: subsystemOf(owner), hit, inBlood: inBlood ? inBlood(owner, name) : null, callSites });
  };
  for (const n of census.natives) add(n.owner, n.name, n.desc, true, n.callSites);
  for (const b of census.lwjgl) add(b.owner, b.name, b.desc, b.reachable, b.callSites);
  // Natives the running game hit that the static walk did not reach: reflection and VM upcalls. They count too.
  const missed: string[] = [];
  for (const [key, hit] of hits) {
    if (!hit.native || seen.has(key)) continue;
    const dot = key.indexOf(".");
    const paren = key.indexOf("(");
    missed.push(key);
    add(key.slice(0, dot), key.slice(dot + 1, paren), key.slice(paren), false);
  }
  return { rows, missed };
}

export function report(version: string, census: Census, rows: Row[], missed: string[], booted: boolean, extra: string[]): string {
  const groups = Map.groupBy(rows, (r) => r.subsystem);
  const calls = (r: Row) => (r.hit ? r.hit.counts[0] + r.hit.counts[1] + r.hit.counts[2] : 0);
  const sorted = [...groups].sort((a, b) => b[1].filter((r) => r.hit).length - a[1].filter((r) => r.hit).length || b[1].length - a[1].length);
  const lines = [
    `# Native boundary of Minecraft ${version}`,
    "",
    `Static: ${census.stats.reachableMethods} methods reachable from Main.main over ${census.stats.appClasses} game and library classes and ${census.stats.jdkClasses} JDK classes` +
      (census.stats.modClasses ? `, plus every platform call of ${census.stats.modClasses} mod classes` : "") + ".",
    booted
      ? `Dynamic: a hidden HotSpot client called ${rows.filter((r) => r.hit).length} of these boundary methods (${rows.reduce((n, r) => n + calls(r), 0).toLocaleString("en-US")} calls). ${missed.length} native(s) it hit were invisible to the static walk (reflection and VM upcalls) and are included.`
      : "Dynamic: not measured (--no-boot).",
    ...extra,
    "",
    "| Subsystem | Reachable | Hit by the real game | Calls after first tick | Hit, not named in Blood | Reachable, not named in Blood |",
    "|---|---:|---:|---:|---:|---:|",
    ...sorted.map(([name, list]) =>
      `| ${name} | ${list.length} | ${list.filter((r) => r.hit).length} | ${list.reduce((n, r) => n + (r.hit?.counts[2] ?? 0), 0).toLocaleString("en-US")} | ${list.filter((r) => r.hit && r.inBlood === false).length} | ${list.filter((r) => r.inBlood === false).length} |`),
    "",
    "## Batches: hit by the real game and not named in blood-client-runtime, in first-call order",
    "",
    "One batch per subsystem. `[calls]` is the whole run; the number before it is the order of first call.",
  ];
  for (const [name, list] of sorted) {
    const todo = list.filter((r) => r.hit && r.inBlood !== true).sort((a, b) => a.hit!.first - b.hit!.first);
    if (!todo.length) continue;
    lines.push("", `### ${name} (${todo.length})`, "", ...todo.map((r) => `- ${r.hit!.first} [${calls(r)}] \`${r.key}\``));
  }
  lines.push("", "## Rest of the call graph: reachable, not exercised by this run, not named in Blood", "",
    "`[n]` is the number of call sites in reachable code.");
  for (const [name, list] of sorted) {
    const rest = list.filter((r) => !r.hit && r.inBlood !== true).sort((a, b) => b.callSites - a.callSites || (a.key < b.key ? -1 : 1));
    if (!rest.length) continue;
    lines.push("", `### ${name}: not yet hit (${rest.length})`, "", ...rest.map((r) => `- [${r.callSites}] \`${r.key}\``));
  }
  return lines.join("\n") + "\n";
}

async function boot(inputs: McInputs, census: Census, dir: string, loopSeconds: number): Promise<{ hits: Map<string, Hit>; note: string }> {
  if (process.platform !== "linux" || process.arch !== "x64") throw new Error("the boot census runs on Linux x86-64 (use --no-boot elsewhere)");
  const agent = join(dir, "census_agent.so");
  const include = join(inputs.javaHome, "include");
  const cc = Bun.spawnSync(["cc", "-O2", "-shared", "-fPIC", `-I${include}`, `-I${join(include, "linux")}`, join(here, "census_agent.c"), "-o", agent]);
  if (cc.exitCode !== 0) throw new Error("census agent did not compile:\n" + cc.stderr.toString());
  // Natives are counted where they bind; these Java wrappers around a function pointer need their own watch.
  const watched = join(dir, "watch.tsv");
  writeFileSync(watched, census.lwjgl.filter((b) => b.kind === "fnptr").map((b) => `${b.owner}\t${b.name}\t${b.desc}\n`).join(""));
  const out = join(dir, "hits.tsv");
  rmSync(out, { force: true });
  const markers = minecraftMarkers(inputs.mappings ? readFileSync(inputs.mappings, "utf8") : null);
  // The agent rewrites its file as it goes: the first write in the tick phase starts the clock.
  let ticking = false;
  let watcher: ReturnType<typeof watch> | undefined;
  const until = new Promise<void>((done) => {
    watcher = watch(dir, () => {
      if (ticking || !existsSync(out) || !readFileSync(out, "utf8").startsWith("#phase\t2")) return;
      ticking = true;
      setTimeout(done, loopSeconds * 1000).unref();
    });
  });
  const run = await runGame({
    inputs,
    dir,
    jvmArgs: [`-agentpath:${agent}=out=${out},watch=${watched},init=${markers.init},loop=${markers.loop}`, "-Xss4m"],
    timeoutSeconds: 900,
    until,
  });
  watcher?.close();
  if (!existsSync(out)) throw new Error(`the client produced no census; see ${run.log}`);
  const text = readFileSync(out, "utf8");
  if (!ticking && !text.startsWith("#phase\t2")) throw new Error(`the client never reached its first tick (${run.stopped}); see ${run.log}`);
  return { hits: parseHits(text), note: `The reference client ran ${Math.round(run.seconds)} s, ${loopSeconds} s of it after the first tick.` };
}

function packJars(dir: string): string[] {
  const out: string[] = [];
  const walk = (d: string, depth: number) => {
    for (const name of readdirSync(d)) {
      const path = join(d, name);
      if (statSync(path).isDirectory()) {
        if (depth < 3 && !["saves", "config", "logs", "assets", "libraries", "versions"].includes(name)) walk(path, depth + 1);
      } else if (name.endsWith(".jar") && !/(^|[-_])(server|installer)\b/.test(name)) out.push(path);
    }
  };
  walk(existsSync(join(dir, "mods")) ? join(dir, "mods") : dir, 0);
  return out;
}

export async function main(argv: string[]): Promise<number> {
  const versions: string[] = [];
  let pack: string | null = null;
  let out = join(workspace.mmt, ".runs", "gen-bindings");
  let booting = true;
  let verifying = true;
  let loopSeconds = 45;
  let emitRuntime: string | null = null;
  let checkRuntime = false;
  const every: Census["lwjgl"] = [];
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    if (a === "--version") versions.push(argv[++i]);
    else if (a === "--pack") pack = resolve(argv[++i]);
    else if (a === "--out") out = resolve(argv[++i]);
    else if (a === "--no-boot") booting = false;
    else if (a === "--no-verify") verifying = false;
    else if (a === "--emit-runtime") emitRuntime = resolve(argv[++i]);
    else if (a === "--check") checkRuntime = true;
    else if (a === "--loop-seconds") loopSeconds = Number(argv[++i]);
    else {
      console.error("usage: mmt gen-bindings [--version V]... [--pack DIR] [--out DIR] [--no-boot] [--no-verify] [--loop-seconds N] [--emit-runtime DIR [--check]]");
      return 2;
    }
  }
  if (!versions.length) versions.push("1.21.1");
  const toolJava = join(findJdk((m) => m >= 24), "bin", "java");
  let failed = 0;
  for (const version of versions) {
    const dir = join(out, version);
    mkdirSync(dir, { recursive: true });
    const inputs = await mcInputs(version);
    const censusPath = join(dir, "census.json");
    const mods = pack ? packJars(pack) : [];
    const run = Bun.spawnSync(
      [toolJava, join(here, "Census.java"), "--jdk", inputs.javaHome,
        ...[inputs.clientJar, ...inputs.libraries].flatMap((j) => ["--jar", j]), ...mods.flatMap((j) => ["--pack", j]), "--out", censusPath],
      { stdout: "inherit", stderr: "inherit" },
    );
    if (run.exitCode !== 0) throw new Error(`census of ${version} failed`);
    const census = JSON.parse(readFileSync(censusPath, "utf8")) as Census;
    if (emitRuntime) {
      every.push(...census.lwjgl);
      continue;
    }
    const extra: string[] = [];
    if (mods.length) extra.push(`Pack: ${mods.length} jars from ${pack}; ${[...census.natives, ...census.lwjgl].filter((r) => r.byMods).length} boundary methods only mods reach (loader transforms are not applied).`);

    let hits = new Map<string, Hit>();
    if (booting) {
      const booted = await boot(inputs, census, dir, loopSeconds);
      hits = booted.hits;
      extra.push(booted.note);
    }
    const runtime = join(workspace.client, "blood-client-runtime");
    const inBlood = bloodNames(runtime);
    if (!inBlood) extra.push("Blood status: blood-client-runtime not found (set MC_CLIENT_HYPER_ROOT).");
    const { rows, missed } = joinRows(census, hits, inBlood);

    const pkg = join(dir, "lwjgl");
    const emitted = emitPackage(pkg, census.lwjgl);
    const kinds = Map.groupBy(census.lwjgl, (b) => (needsEnv(b) ? "needs-env" : b.kind));
    const summary = `Generated: ${census.lwjgl.length} LWJGL bindings (${[...kinds].map(([k, v]) => `${v.length} ${k}`).join(", ")}) through ${emitted.shapes} C thunks.`;
    extra.push(summary);
    let verification: Verification | null = null;
    if (verifying) {
      verification = await verifyPackage(pkg, inputs, dir);
      extra.push(...verification.lines);
      if (!verification.ok) failed++;
    }
    census.lwjgl.sort((a, b) => (hits.get(bindingKey(a))?.first ?? Infinity) - (hits.get(bindingKey(b))?.first ?? Infinity));
    writeFileSync(censusPath, JSON.stringify({
      ...census,
      lwjgl: census.lwjgl.map((b) => ({ ...b, hit: hits.get(bindingKey(b))?.counts ?? null })),
      natives: census.natives.map((n) => ({ ...n, hit: hits.get(bindingKey(n))?.counts ?? null })),
    }));
    writeFileSync(join(dir, "report.md"), report(version, census, rows, missed, booting, extra));
    console.log(`${version}: static ${census.natives.length} JDK/library natives + ${census.lwjgl.filter((b) => b.reachable).length} reachable LWJGL bindings`
      + (booting ? `; real client hit ${rows.filter((r) => r.hit).length} boundary methods, ${rows.filter((r) => r.hit && r.inBlood === false).length} not named in Blood` : ""));
    console.log(summary);
    for (const line of verification?.lines ?? []) console.log(line);
    console.log(`report: ${join(dir, "report.md")}`);
  }
  if (emitRuntime) {
    for (const [name, content] of runtimeFiles(every)) {
      const path = join(emitRuntime, name);
      if (existsSync(path) && readFileSync(path, "utf8") === content) continue;
      if (checkRuntime) {
        console.error(`stale: ${path} (run mmt gen-bindings --emit-runtime without --check)`);
        failed++;
        continue;
      }
      mkdirSync(dirname(path), { recursive: true });
      writeFileSync(path, content);
      console.log(`wrote ${path}`);
    }
  }
  return failed ? 1 : 0;
}

if (import.meta.main) process.exit(await main(Bun.argv.slice(2)));
