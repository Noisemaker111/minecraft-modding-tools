import { contracts, replayClasses } from "./evidence.ts";
import { workspace } from "./workspace.ts";
// Compare original class bodies in Java and the Rust loader with failing controls.
import { indexDemand } from "./api-demand.ts";
import { mmtNames } from "./parity/mmt-names.ts";
import assert from "node:assert/strict";
import { mkdirSync, mkdtempSync, readdirSync } from "node:fs";
import { homedir } from "node:os";
import { delimiter, join, resolve } from "node:path";

const root = workspace.server;
const cache = join(root, ".runs");
mkdirSync(cache, {recursive: true});
const inputs = contracts();
const run = mkdtempSync(join(cache, "compiled-"));
const source = join(import.meta.dir, "parity");
const classes = join(run, "classes");
// Keep stock observations on the selected runtime. The separate demand
// index and method extractor require the newer classfile API on PATH.
const stockHome = Bun.argv[2] === "--stacks" && (!Bun.argv[3] || Bun.argv[3] === "--capture-tables") ? process.env.MCHYPER_JDK : undefined;
function exec(...cmd: string[]) {
  if (stockHome && ["java","javac","jar"].includes(cmd[0])) {
    cmd[0] = join(stockHome, "bin", cmd[0] + (process.platform === "win32" ? ".exe" : ""));
  }
  const p = Bun.spawnSync(cmd, {cwd: run});
  assert(p.success, p.stderr.toString() + p.stdout.toString());
  return p.stdout.toString();
}
const javaVersion = exec("java", "--version").trim();
console.log("Java reference",javaVersion.split("\n")[0]);
const probes = ["DispatchFixture", "StateFixture", "IndexOfFixture"];
exec("javac", "-d", classes, ...[...probes, "CompiledCalls"].map(name => join(source, name + ".java")));
const stacks = Bun.argv[2] === "--stacks";
const captureTables = stacks && Bun.argv[3] === "--capture-tables";
const predicates = stacks && !captureTables && Bun.argv[3] ? resolve(Bun.argv[3]) : null;
let predicateCalls = 0;
if (Bun.argv[2] && !stacks) {
  // Only the isolated-method extractor uses the Java 24+ classfile API.
  // Keep it off the regular stack replay classpath.
  exec("javac", "-cp", classes, "-d", classes, join(source, "IsolateCalls.java"));
  const side = Bun.argv[3];
  assert(side === "client" || side === "server", "bun tools/compiled-proof.ts RUN SIDE");
  const dir = resolve(Bun.argv[2]);
  const verified = await Bun.file(join(dir, "verified.json")).json();
  assert.equal(verified.control, "wrong output rejected");
  const client = side === "client";
  const input = client ? join(homedir(), ".mmt/game/1.21.1/client.jar")
    : join(dir, "META-INF/versions/1.21.1/server-1.21.1.jar");
  const hash = client ? verified.pins["client.jar"] : (await Bun.file(join(dir, "META-INF/versions.list")).text()).split("\t")[0];
  assert.equal(new Bun.CryptoHasher(client ? "sha1" : "sha256").update(await Bun.file(input).bytes()).digest("hex"), hash);
  await Bun.write(join(run, "origin.txt"), side + " " + hash);
  console.log(exec("java", "-cp", classes, "IsolateCalls", input, classes).trim());
  probes.push("Isolated");
}
let rows = exec("java", "-cp", classes, "CompiledCalls", ...probes);
let standardStreams: {stdout:string,stderr:string} | undefined;
if (stacks) {
  const game = join(homedir(), ".mmt/game/1.21.1");
  const named = join(game, "minecraft-1.21.1-named.jar");
  const hash = new Bun.CryptoHasher("sha256").update(await Bun.file(named).bytes()).digest("hex");
  assert.equal(hash, "9bd927a24ab62f15caa9caa6db13d98317169100dc12595637cf93b7f83e7b3e");
  const libs = join(game, "libraries");
  // The remapped classes jar omits version.json and the bootstrap language bundle.
  const resources = join(game, "client.jar");
  assert.equal(new Bun.CryptoHasher("sha1").update(await Bun.file(resources).bytes()).digest("hex"),
    "30c73b1c5da787909b2f73340419fdf13b9def88");
  const cp = [classes, named, resources, ...readdirSync(libs, {recursive:true})
    .filter(f => f.endsWith(".jar")).sort().map(f => join(libs, f))].join(delimiter);
  exec("javac", "-proc:none", "-cp", cp, "-d", classes,
    ...["StackFixture", "StockRegistries", "CodecWireProbe", "RegistryBootstrapCalls", "StandardStreamsCalls"].map(name => join(source, name + ".java")));
  await Bun.write(join(run, "codec-wire-stock.txt"), exec("java", "-cp", cp, "CodecWireProbe"));
  for (const mode of ["cold", "boot"]) {
    await Bun.write(join(run, `registry-bootstrap-${mode}.txt`),
      exec("java", "-Xmx512m", "-cp", cp, "RegistryBootstrapCalls", mode));
  }
  const java = stockHome ? join(stockHome, "bin", process.platform === "win32" ? "java.exe" : "java") : "java";
  const streams = Bun.spawnSync([java, "-cp", classes, "StandardStreamsCalls"], {cwd:run});
  assert(streams.success, streams.stderr.toString());
  standardStreams = {stdout:streams.stdout.toString().trim(),stderr:streams.stderr.toString().trim()};
  assert.deepEqual(standardStreams,{stdout:"standard output",stderr:"standard error"});
  await Bun.write(join(run,"standard-streams.json"),JSON.stringify(standardStreams));
  if (predicates) {
    const names = mmtNames(classes, "ApiDemand", "StackPredicates");
    exec(...names.compile);
    console.log(exec("java", "-cp", names.classpath, "StackPredicates", predicates).trim());
    const bodies = (await Bun.file(join(run, "predicates.tsv")).text()).trim().split(/\r?\n/);
    assert(bodies.length && bodies.every(line => /^predicate\d+\t[0-9a-f]{64}\t/.test(line)));
    predicateCalls = bodies.length * 4;
  }
  exec("java", "-Xmx512m", "-cp", cp, "StackFixture", ...(predicates ? ["predicates.tsv"] : []));
  if (captureTables) {
    assert.equal(Bun.argv.length, 4);
    console.log("Stock tables only (no runtime comparison)", run);
    process.exit(0);
  }
  const stockItems = await Bun.file(join(run, "items.txt")).text();
  const bindings = join(root, "crates/mchyper-jvmrt/src/item_fields_1_21_1.txt");
  assert(new Set(stockItems.trimEnd().split("\n")).size > 1, "Missing stock item identities");
  assert.equal((await Bun.file(bindings).text()).replaceAll("\r\n", "\n"), stockItems,
    "Stock item fields changed. Inspect " + join(run, "items.txt"));
  const keys = join(root, "crates/mchyper-jvmrt/src/registry_keys_1_21_1.tsv");
  assert.equal((await Bun.file(keys).text()).replaceAll("\r\n", "\n"),
    await Bun.file(join(run, "registry-keys.tsv")).text(), "Stock registry keys changed");
  const calls = await Bun.file(join(run, "stack.tsv")).text();
  for (const table of ["block_fields_1_21_1.tsv", "block_hierarchy_1_21_1.tsv", "block_settings_1_21_1.tsv", "builtin_registries_1_21_1.tsv", "component_fields_1_21_1.tsv", "creative_tabs_1_21_1.tsv", "property_aliases_1_21_1.tsv", "property_fields_1_21_1.tsv", "sound_fields_1_21_1.tsv", "tag_fields_1_21_1.tsv"]) {
    const saved = await Bun.file(join(root, "crates/mchyper-jvmrt/src", table)).text();
    assert.equal(saved.replaceAll("\r\n", "\n"), await Bun.file(join(run, table)).text(),
      "Stock registry field identities changed in " + table);
  }
  assert.equal(calls.trimEnd().split("\n").length, 75 + predicateCalls);
  rows += calls;
  probes.push("StackFixture");
  await Bun.write(join(run, "origin.txt"), "named 1.21.1 " + hash);
}
const lines = rows.trimEnd().split(/\r?\n/);
const changes = new Set<string>();
const stock = lines.filter(line => line.startsWith("Isolated\t"));
if (probes.includes("Isolated")) {
  const origins = (await Bun.file(join(classes, "origins.tsv")).text()).trim().split(/\r?\n/);
  const compared = new Map<string, number>();
  for (const line of stock) {
    const [, name, , , , state] = line.split("\t");
    compared.set(name, 1 + (compared.get(name) ?? 0));
    if (state.startsWith("fields:") && state.slice(7).split(",").some((field, index) =>
      Number(field.split("=")[1]) !== 17 + index)) changes.add(name);
  }
  assert.equal(compared.size, origins.length);
  for (const origin of origins) assert.equal(compared.get(origin.split("\t")[0]), 7);
  assert(changes.size > 0, "No observed stock field changes");
}
const files = readdirSync(classes).filter(name => name.endsWith(".class") && probes.some(probe => name.startsWith(probe)));
const cases = join(run, "calls.tsv");
await Bun.write(cases, rows);
const methods = new Set(lines.map(row => row.split("\t")[1]));
for (const name of ["bound", "captured", "read", "virtual", "callback", "collection", "interrupted", "escape", "afterThrow", "remainder", "wide",
  "iterator", "bounds", "optional", "required", "floor", "missing", "nested", "byEquality", "byIdentity", "byList", "byObjects"])
  assert(methods.has(name), name);
const build = Bun.spawnSync(["cargo", "build", "--locked", "--message-format=json", "-p", "mchyper-jvmrt", "-p", "mchyper-aot", "--example", "compiled_calls", "--example", "native_calls"], {cwd:root});
if (!build.success) throw Error(build.stderr.toString() + build.stdout.toString());
const outputs = build.stdout.toString().trim().split(/\r?\n/).map(line => JSON.parse(line));
const programs = ["compiled_calls", "native_calls"].map(name => {
  const artifact = outputs.find(item => item.target?.name === name && item.executable);
  assert(artifact, "Missing replay executable " + name);
  return artifact.executable as string;
});
if (standardStreams) {
  const file = join(run,"standard-streams.tsv");
  await Bun.write(file,"StandardStreamsCalls\tprobe\t(I)I\t0\t1\t-\n");
  for (const program of programs) {
    const result = Bun.spawnSync([program,"--standard-streams",file,join(classes,"StandardStreamsCalls.class")],{cwd:root});
    assert(result.success,result.stderr.toString());
    assert.deepEqual(result.stdout.toString().trimEnd().split(/\r?\n/).slice(0,2),
      [standardStreams.stdout,"matched 1 compiled calls"]);
    assert.equal(result.stderr.toString().trim(),standardStreams.stderr);
  }
  console.log("Both loaders matched Java standard output and error separately");
}
const replay = (binary: string, file: string, inputs = files) =>
  Bun.spawnSync([binary, file, ...inputs.map(name => join(classes, name))], {cwd: root});
console.log("Evidence", run);
const missing = join(run, "missing-provider.tsv");
await Bun.write(missing, lines.filter(line => line.startsWith("StateFixture\tmissing\t")).join("\n") + "\n");
const nullTarget = join(run, "missing-null-target.tsv");
const nullCall = lines.find(line => line.startsWith("StateFixture\tcaughtReceivers\t(I)I\t0\t"));
assert(nullCall?.endsWith("\t1727\ttrace:27"));
await Bun.write(nullTarget, nullCall + "\n");
const results: string[] = [];
for (const program of programs) {
  const result = replay(program, cases);
  assert(result.success, result.stderr.toString());
  results.push(result.stdout.toString().trim());
  console.log(results.at(-1));
  // catch(Throwable) must not turn a broken host binding into a passing call.
  const absent = replay(program, missing, files.filter(f => f !== "StateFixture$Provider.class"));
  assert(!absent.success);
  assert.match(absent.stderr.toString(), /(?:ClassNotFound|MethodNotFound).*StateFixture\$Provider/);
  const unresolved = replay(program, nullTarget, files.filter(f => f !== "StateFixture$Cell.class"));
  assert(!unresolved.success);
  assert.match(unresolved.stderr.toString(), /(?:ClassNotFound|MethodNotFound).*StateFixture\$Cell/);
}
// Isolate the throw so unrelated calls cannot satisfy the fallback check.
const throwingSearch = lines.find(line => line.startsWith("IndexOfFixture\tbyEquality\t(I)I\t7\t"));
assert(throwingSearch && throwingSearch.endsWith("\tthrows:java/lang/IllegalStateException\ttrace:1"));
const search = join(run, "index-of-throw.tsv");
await Bun.write(search, throwingSearch + "\n");
const fallback = replay(programs[1], search);
assert(fallback.success, fallback.stderr.toString());
assert.match(fallback.stdout.toString(), /fallback requests=[1-9]\d*/);
console.log("indexOf throw", fallback.stdout.toString().trim());

async function reject(label: string, edit: (row: string[]) => boolean, message: RegExp) {
  const file = join(run, label + ".tsv");
  const altered = lines.map(line => line.split("\t"));
  const changed = altered.findIndex(edit);
  assert(changed >= 0, "Control unavailable: " + label);
  await Bun.write(file, altered.slice(0, changed + 1).map(row => row.join("\t")).join("\n") + "\n");
  for (const program of programs) {
    const control = replay(program, file);
    assert(!control.success);
    assert.match(control.stderr.toString(), message);
  }
}
await reject("wrong-return", r => { r[4] = String(Number(r[4]) ^ 1); return true; }, /first mismatch/);
await reject("aliased-copy", r => {
  if (r[1] !== "copyMap" || r[3] !== "7") return false;
  assert.equal(r[5], "trace:21");
  r[5] = "trace:11";
  return true;
}, /state mismatch/);
await reject("repeated-factory", r => {
  if (r[1] !== "reflected" || r[3] !== "7") return false;
  assert.equal(r[5], "trace:10");
  r[5] = "trace:19";
  return true;
}, /state mismatch/);
await reject("wrong-exception", r => {
  if (r[4] !== "throws:java/lang/ArithmeticException") return false;
  r[4] = "throws:java/lang/IllegalArgumentException";
  return true;
}, /first mismatch/);
await reject("wrong-trace", r => {
  if (r[1] !== "interrupted") return false;
  r[5] = "trace:0";
  return true;
}, /state mismatch/);
await reject("repeated-comparison", r => {
  if (r.join("\t") !== throwingSearch) return false;
  r[5] = "trace:2";
  return true;
}, /state mismatch/);
if (stacks) await reject("wrong-stack", r => {
  if (r[1] !== "spend" || r[3] !== "1") return false;
  r[4] = String(Number(r[4]) ^ 1);
  return true;
}, /first mismatch/);
if (stacks) await reject("wrong-default", r => {
  if (r[1] !== "inheritedDefault" || r[3] !== "1") return false;
  assert.equal(r[5], "trace:32");
  r[5] = "trace:31";
  return true;
}, /state mismatch/);
if (stacks) await reject("wrong-sound", r => {
  if (r[1] !== "soundIdentity" || r[3] !== "1") return false;
  assert.equal(r[4], "11");
  r[4] = "9";
  return true;
}, /first mismatch/);
if (stacks) await reject("repeated-path", r => {
  if (r[1] !== "replacePath" || r[3] !== "2") return false;
  assert.equal(r[5], "trace:5");
  r[5] = "trace:9";
  return true;
}, /state mismatch/);
if (stacks) await reject("wrong-block", r => {
  if (r[1] !== "blockIdentity" || r[3] !== "2") return false;
  assert.equal(r[4], "5");
  r[4] = "1";
  return true;
}, /first mismatch/);
if (stacks) await reject("wrong-key", r => {
  if (r[1] !== "registryKey" || r[3] !== "1") return false;
  r[4] = String(Number(r[4]) ^ 8);
  return true;
}, /first mismatch/);
if (stacks) await reject("wrong-property", r => {
  if (r[1] !== "stateProperty" || r[3] !== "2") return false;
  r[4] = String(Number(r[4]) + 1);
  return true;
}, /first mismatch/);
if (stacks) await reject("wrong-tag", r => {
  if (r[1] !== "tagIdentity" || r[3] !== "1") return false;
  assert.equal(r[5], "trace:31");
  r[5] = "trace:15";
  return true;
}, /state mismatch/);
if (stacks) await reject("wrong-registry", r => {
  if (r[1] !== "mapped" || r[3] !== "2") return false;
  r[4] = String(Number(r[4]) ^ 4);
  return true;
}, /first mismatch/);
if (stacks) await reject("wrong-payload", r => {
  if (r[1] !== "payload" || r[3] !== "1") return false;
  assert.equal(r[4], "9");
  r[4] = "11";
  return true;
}, /first mismatch/);
if (stacks) await reject("wrong-location", r => {
  if (r[1] !== "location" || r[3] !== "4") return false;
  assert.equal(r[4], "34");
  r[4] = "15";
  return true;
}, /first mismatch/);
if (stacks) await reject("repeated-callback", r => {
  if (r[1] !== "configure" || r[3] !== "2") return false;
  assert.equal(r[5], "trace:123");
  r[5] = "trace:1233";
  return true;
}, /state mismatch/);
if (predicates) await reject("wrong-predicate", r => {
  if (r[0] !== "StackFixture$Predicates" || r[4] !== "1") return false;
  r[4] = "0";
  return true;
}, /first mismatch/);
if (probes.includes("Isolated")) await reject("wrong-receiver", r => {
  if (!r[5].startsWith("fields:")) return false;
  r[5] = r[5].replace(/=-?\d+/, n => "=" + (Number(n.slice(1)) ^ 1));
  return true;
}, /state mismatch/);
console.log("Both loaders rejected missing providers, changed outcomes and changed state");

// Split the hierarchy across archives. A new implementation must change
// dispatch candidates without re-parsing the unchanged caller archive.
const child = "DispatchFixture$Child.class";
const parentJar = join(run, "parent.jar");
const childJar = join(run, "child.jar");
exec("jar", "--create", "--file", parentJar, ...files.filter(f => f !== child && f.startsWith("DispatchFixture"))
  .flatMap(file => ["-C", classes, file]));
exec("jar", "--create", "--file", childJar, "-C", classes, child);
const index = (paths: string[]) => indexDemand(paths, run);
const parent = await index([parentJar]);
const full = await index([parentJar, childJar]);
assert.match(full.summary, /jars=2 reused=1 /);
const possible = (out: string) => Bun.file(join(out, "possible.tsv")).text();
const override = "DispatchFixture$Child.apply:(I)I";
assert(!(await possible(parent.out)).includes(override));
const edges = await possible(full.out);
for (const receiver of ["Base", "Op"]) assert(edges.includes("DispatchFixture$" + receiver + ".apply:(I)I\t" + override));
assert(!edges.includes("(J)J"), "Overload was conflated");
const dynamic = await Bun.file(join(full.out, "dynamic.tsv")).text();
assert.match(dynamic, /HANDLE_VIRTUAL\tDispatchFixture\$Base.apply:\(I\)I/);
assert.match(dynamic, /HANDLE_STATIC\tDispatchFixture.lambda\$captured/);
const demand = await Bun.file(join(full.out, "demand.tsv")).text();
assert.match(demand, /^2\t3\t3\tdeclared\tDispatchFixture\$Base.apply:\(I\)I/m);
assert.match(demand, /registered\tjava\/lang\/invoke\/LambdaMetafactory.metafactory/);
assert.equal((await index([parentJar, childJar])).out, full.out);
await Bun.write(join(full.out, "possible.tsv"), "corrupted");
await assert.rejects(index([parentJar, childJar]), /Changed demand report/);
await Bun.write(join(full.out, "possible.tsv"), edges);
console.log("Changed archive, overload, callback and stale-report controls passed");

const receipt = {
  javaVersion,
  inputs,
  classes: replayClasses(classes),
  side: stacks ? "stacks" : Bun.argv[3] ?? "fixtures", stockCalls: stock.length, predicateCalls, fixtureCalls: lines.length - stock.length - predicateCalls,
  writersWithChanges: changes.size,
  oracleSha256: new Bun.CryptoHasher("sha256").update(rows).digest("hex"),
  bytecode: results[0], nativeFirst: results[1],
  controls: ["missing provider", "missing null target", "wrong return", "wrong exception", "wrong trace", "repeated comparison", "repeated factory", "aliased copy",
    ...(stacks ? ["wrong stack", "wrong block", "wrong default", "wrong sound", "repeated path", "wrong key", "wrong property", "wrong tag", "wrong registry", "wrong location", "wrong payload", "repeated callback"] : []), ...(predicates ? ["wrong predicate"] : []), ...(stock.length ? ["wrong receiver"] : []), "changed hierarchy", "overload", "damaged report"],
};
await Bun.write(join(run, "replay.json"), JSON.stringify(receipt, null, 2));
console.log("Verified", receipt.stockCalls, "stock integer calls,", receipt.predicateCalls,
  "isolated item calls and", receipt.writersWithChanges, "observed field writers");
