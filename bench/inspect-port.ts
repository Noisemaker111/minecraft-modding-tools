// Inspect port jar link audit: decompile Minecraft and loader bytecode, compare a member signature, and read blocker, startup log and receipt evidence.
import { existsSync, mkdirSync, mkdtempSync, readdirSync, readFileSync, rmSync, statSync } from "node:fs";
import { homedir, tmpdir } from "node:os";
import { delimiter, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { modSlug, validateJarsSummary, type AbReport, type JarsSummary, type Pair } from "./exposure-ab.ts";
import { jdk } from "./run-tests.ts";

const usage = [
  "bun bench/inspect-port.ts class OWNER --loader fabric|neoforge --from V --to V [--bytecode] [--json]",
  "bun bench/inspect-port.ts member 'OWNER.NAME[(ARGS)RETURN]' --loader fabric|neoforge --from V --to V [--bytecode] [--json]",
  "bun bench/inspect-port.ts receipt FILE [FILE ...] [--blocker TEXT] [--before-jars FILE] [--after-jars FILE] [--json]",
  "",
  "Paste a quoted unresolved ref verbatim. For a field descriptor use OWNER.NAME:DESC.",
  "Use --route FILE to pin loader builds from a GameDiff map, or repeat --from-jar/--to-jar for explicit named jars.",
  "Reads cached MMT jars. To prepare a missing named game jar: java tools/GamePrep.java named VERSION",
  "Use --before-jars/--after-jars with A/B JSON for impacted slugs. A/B alone contains counts and sampled regression refs.",
].join("\n");

const values = {
  class: ["--loader", "--from", "--to", "--from-jar", "--to-jar", "--route"],
  member: ["--loader", "--from", "--to", "--from-jar", "--to-jar", "--route"],
  receipt: ["--blocker", "--before-jars", "--after-jars"],
};
type Command = keyof typeof values;

function parseArgs(command: Command, args: string[]) {
  const options = new Map<string, string[]>();
  const terms: string[] = [];
  const switches = new Set<string>();
  for (let i = 0; i < args.length; i++) {
    const arg = args[i];
    if (!arg.startsWith("--")) terms.push(arg);
    else if (arg === "--json" || (arg === "--bytecode" && command !== "receipt")) switches.add(arg);
    else {
      if (!values[command].includes(arg)) throw new Error("Unknown option " + arg);
      const value = args[++i];
      if (!value || value.startsWith("--")) throw new Error("Missing value for " + arg);
      const existing = options.get(arg) ?? [];
      if (existing.length && !arg.endsWith("-jar") && !arg.endsWith("-jars")) throw new Error("Repeated option " + arg);
      options.set(arg, [...existing, value]);
    }
  }
  const get = (key: string) => options.get(key)?.[0];
  if (!terms.length || (command !== "receipt" && terms.length !== 1)) throw new Error("Expected a quoted reference or a receipt path\n" + usage);
  return { terms, options, switches, get };
}

type Ref = { owner: string; name?: string; descriptor?: string };
const dotted = (name: string) => name.replaceAll("/", ".");

function reference(command: "class" | "member", input: string): Ref {
  const term = input.trim().replace(/^[\w -]+:\s+/, "").replace(/\s.*$/, "");
  const match = /^([\w.$/]+)(?:\.([<>\w$]+))?(\([^)]*\)\S+|:[^\s]+)?$/.exec(term);
  if (!match) throw new Error("Expected a class or member reference, got " + input);
  if (command === "class" && !match[3]) return { owner: dotted(match[1]) };
  const split = match[1].lastIndexOf(".");
  const owner = match[2] ? match[1] : match[1].slice(0, split);
  const name = match[2] ?? match[1].slice(split + 1);
  if (split < 0 && !match[2]) throw new Error("Expected OWNER.NAME, got " + input);
  const descriptor = match[3]?.replace(/^:/, "")?.replace(/L([^;]+);/g, (_, type) => "L" + type.replaceAll(".", "/") + ";");
  return { owner: dotted(owner), name, ...(descriptor ? { descriptor } : {}) };
}

const mmt = join(homedir(), ".mmt");
const mappings = join(mmt, "mappings");
const gameCache = () => process.env.MMT_GAME_CACHE ?? process.env.MODACCEL_GAME_CACHE ?? join(mmt, "game");
const isFile = (path: string) => statSync(path, { throwIfNoEntry: false })?.isFile() ?? false;
const readIfPresent = (path: string) => isFile(path) ? readFileSync(path, "utf8") : "";
const tag = (xml: string, name: string) => new RegExp("<" + name + ">([^<]+)</" + name + ">").exec(xml)?.[1]?.trim();
const stableFirst = (a: string, b: string) =>
  Number(a.endsWith("-beta")) - Number(b.endsWith("-beta")) || b.localeCompare(a, "en", { numeric: true });

function neoForgeJars(version: string, pinned?: string | null): string[] {
  if (pinned === null) return [];
  const [major, minor, patch = "0"] = version.split(".");
  const prefix = (major === "1" ? [minor, patch] : [major, minor, patch]).join(".") + ".";
  const metadata = readIfPresent(join(mappings, "neoforge-maven-metadata.xml"));
  const build = pinned ?? [...metadata.matchAll(/<version>([^<]+)<\/version>/g)]
    .map((entry) => entry[1])
    .filter((value) => value.startsWith(prefix) && /^\d+(?:-beta)?$/.test(value.slice(prefix.length)))
    .sort(stableFirst)[0];
  if (!build) return [];
  const universal = join(mappings, "neoforge-" + build + "-universal.jar");
  const pom = readIfPresent(join(mappings, "neoforge-" + build + ".pom"));
  const jars = [universal];
  for (const [, dependency] of pom.matchAll(/<dependency>([\s\S]*?)<\/dependency>/g)) {
    const group = tag(dependency, "groupId");
    const artifact = tag(dependency, "artifactId");
    const release = tag(dependency, "version");
    const classifier = tag(dependency, "classifier");
    const type = tag(dependency, "type");
    if (!group?.startsWith("net.neoforged") || !artifact || !release || ["neoform", "neoforge"].includes(artifact) || (type && type !== "jar")) continue;
    jars.push(join(mappings, [group, artifact, release, classifier].filter(Boolean).join("-") + ".jar"));
  }
  return jars;
}

function fabricJars(version: string, pinned?: string | null): string[] {
  const release = tag(readIfPresent(join(mappings, "fabric-loader-maven-metadata.xml")), "release");
  const jars = release ? [join(mappings, "fabric-loader-" + release + ".jar")] : [];
  if (pinned === null || pinned === "fabric") return jars;
  if (pinned) {
    // GameDriver records Fabric API's actual file name, including -released on early versions.
    if (/^fabric-api-[\w.+-]+\.jar$/.test(pinned)) return [...jars, join(mappings, pinned)];
    const published = join(mappings, "fabric-api-" + pinned + "-released.jar");
    return [...jars, isFile(published) ? published : join(mappings, "fabric-api-" + pinned + ".jar")];
  }
  // Exposure pins the exact compat build in a route. A bare lookup can use a cached API built for the exact release.
  const builtForRelease = new RegExp("[+-]" + version.replaceAll(".", "\\.") + "(?:-released)?\\.jar$");
  const cached = existsSync(mappings) ? readdirSync(mappings)
    .filter((file) => file.startsWith("fabric-api-") && builtForRelease.test(file))
    .sort(stableFirst)[0] : undefined;
  if (cached) jars.push(join(mappings, cached));
  return jars;
}

type Route = { loader?: { name?: string; versions?: Record<string, string | null> } };

function cachedRoute(pair: Pair) {
  const maps = join(process.env.MMT_EXPOSURE_HOME ?? join(mmt, "exposure"), "maps");
  if (!existsSync(maps)) return;
  const { loader, from, to } = pair;
  const prefix = loader + "-" + from + "-" + to;
  const pins = new Map<string, { file: string; route: Route }>();
  for (const dir of readdirSync(maps, { withFileTypes: true })) {
    if (!dir.isDirectory() || dir.name === "fabric-api") continue;
    const folder = join(maps, dir.name);
    for (const name of readdirSync(folder)) {
      if (name !== prefix + ".json" && !(name.startsWith(prefix + "-") && name.endsWith(".json"))) continue;
      const file = join(folder, name);
      const route = readJson(file) as Route;
      const versions = route.loader?.versions ?? {};
      if (route.loader?.name === loader && Object.hasOwn(versions, from) && Object.hasOwn(versions, to)) {
        pins.set(JSON.stringify([versions[from], versions[to]]), { file, route });
      }
    }
  }
  if (pins.size === 1) return [...pins.values()][0];
}

function artifacts(loader: string, version: string, overrides: string[], route?: Route) {
  const game = resolve(gameCache(), version, "minecraft-" + version + "-named.jar");
  const published = join(mappings, "client-" + version + ".jar");
  const named = Number(version.split(".")[0]) >= 26 && isFile(published) ? published : game;
  const pin = route?.loader?.versions?.[version];
  const loaderJars = loader === "fabric" ? fabricJars(version, pin) : neoForgeJars(version, pin);
  const expected = [...new Set([...overrides.map((path) => resolve(path)), named, ...loaderJars])];
  return { jars: expected.filter(isFile), missingJars: expected.filter((path) => !isFile(path)) };
}

type Member = { owner: string; name: string; descriptor: string; jarDescriptor?: string; declaration: string; flags: string[]; jar: string; bytecode?: string };
type ClassInfo = { owner: string; descriptor: string; jar: string; flags: string[]; superclass: string | null; interfaces: string[]; members: Member[] };
const flags = (line: string) => line.match(/ACC_[A-Z_]+/g) ?? [];

function javapResult(output: string, owner: string, includeCode: boolean, sources: Map<string, string>): ClassInfo {
  const location = /^Classfile (.+)$/m.exec(output)?.[1]?.trim();
  if (!location) throw new Error("javap did not return a class file for " + owner);
  const raw = location.startsWith("jar:file:") ? fileURLToPath(location.slice(4, location.lastIndexOf("!/"))) : location;
  const jar = sources.get(raw) ?? raw;
  const superclass = /super_class:\s+#\d+\s+\/\/ ([^\r\n]+)|super_class:\s+#0/.exec(output)?.[1];
  const header = output.split(/\r?\n/).find((line) => line.includes("class " + owner) || line.includes("interface " + owner)) ?? "";
  let rawHeader = header;
  while (/<[^<>]*>/.test(rawHeader)) rawHeader = rawHeader.replace(/<[^<>]*>/g, "");
  const implementsAt = rawHeader.split(/\bimplements\s+/)[1];
  const interfaces = (implementsAt ?? (/^(?:.*\s)?interface\s/.test(rawHeader) ? rawHeader.split(/\bextends\s+/)[1] : "") ?? "")
    .split(/,\s*/).filter(Boolean);
  const members: Member[] = [];
  const body = /^\{\r?\n([\s\S]*?)^\}/m.exec(output)?.[1] ?? "";
  for (const [, declaration, descriptor, access, details] of body.matchAll(/^ {2}(\S[^\r\n]*)\r?\n {4}descriptor: (\S+)\r?\n {4}flags: ([^\r\n]*)\r?\n([\s\S]*?)(?=^ {2}\S|(?![\s\S]))/gm)) {
    const word = declaration.split("(")[0].replace(/;$/, "").split(" ").at(-1)!;
    const name = declaration === "static {};" ? "<clinit>" : word === owner ? "<init>" : word;
    const code = includeCode ? /^ {4}Code:\r?\n([\s\S]*?)(?=^ {6}[A-Za-z]\w*Table:|^ {4}\S|(?![\s\S]))/m.exec(details)?.[1] : undefined;
    members.push({ owner, name, descriptor, declaration, flags: flags(access), jar, ...(code ? { bytecode: code.trimEnd() } : {}) });
  }
  return { owner, descriptor: "L" + owner.replaceAll(".", "/") + ";", jar, flags: flags(/^ {2}flags: ([^\r\n]*)/m.exec(output)?.[1] ?? ""),
    superclass: superclass ? dotted(superclass.trim()) : null, interfaces, members };
}

function executable(home: string, name: string) {
  return join(home, "bin", process.platform === "win32" ? name + ".exe" : name);
}

async function subprocess(argv: string[], cwd?: string) {
  const proc = Bun.spawn(argv, { cwd, stdout: "pipe", stderr: "pipe" });
  const [stdout, stderr, exit] = await Promise.all([proc.stdout.text(), proc.stderr.text(), proc.exited]);
  return { stdout, stderr, exit };
}

async function jarCommand(home: string, args: string[], cwd?: string) {
  const result = await subprocess([executable(home, "jar"), "-J-XX:TieredStopAtLevel=1", ...args], cwd);
  if (result.exit) throw new Error(result.stderr.trim() || "jar exited " + result.exit);
  return result.stdout;
}

async function intermediaryClasses(home: string, version: string, dir: string) {
  const jar = join(mappings, "intermediary-" + version + "-v2.jar");
  const proguard = readIfPresent(join(mappings, "client-" + version + ".txt"));
  const classes = new Map<string, string>();
  if (!proguard || !isFile(jar)) return classes;
  const official = new Map([...proguard.matchAll(/^(\S+) -> (\S+):\r?$/gm)].map(([, named, obfuscated]) => [obfuscated, named]));
  mkdirSync(dir, { recursive: true });
  await jarCommand(home, ["xf", jar, "mappings/mappings.tiny"], dir);
  for (const [, obfuscated, intermediary] of readFileSync(join(dir, "mappings/mappings.tiny"), "utf8").matchAll(/^c\t([^\t\r\n]+)\t([^\t\r\n]+)/gm)) {
    const name = official.get(dotted(obfuscated));
    if (name) classes.set(dotted(intermediary), name);
  }
  return classes;
}

async function unpackModules(home: string, jar: string, dir: string, sources: Map<string, string>): Promise<string[]> {
  const names = (await jarCommand(home, ["tf", jar])).split(/\r?\n/).filter((name) =>
    /^META-INF\/(?:jars|jarjar)\/[\w./+-]+\.jar$/.test(name) && !name.split("/").includes(".."));
  if (!names.length) return [];
  mkdirSync(dir, { recursive: true });
  await jarCommand(home, ["xf", jar, ...names], dir);
  return names.map((name) => {
    const path = join(dir, name);
    sources.set(path, jar + "!/" + name);
    return path;
  });
}

async function inspect(version: string, ref: Ref, home: string, bytecode: boolean, paths: ReturnType<typeof artifacts>) {
  const sources = new Map<string, string>();
  const classes = new Map<string, Promise<ClassInfo | null>>();
  let modules: Promise<string[]> | undefined;
  let intermediary: Promise<Map<string, string>> | undefined;
  let scratch: string | undefined;
  const scratchDir = () => scratch ??= mkdtempSync(join(tmpdir(), "mmt-inspect-"));
  const javap = async (owner: string, jars: string[]) => {
    const result = await subprocess([executable(home, "javap"), "-J-XX:TieredStopAtLevel=1", "-J-Duser.language=en", "-J-Duser.country=US",
      "-p", "-v", "-classpath", jars.join(delimiter), owner]);
    if (result.exit && /^Error: class not found: /m.test(result.stderr)) return null;
    if (result.exit) throw new Error(result.stderr.trim() || "javap exited " + result.exit);
    const cls = javapResult(result.stdout, owner, bytecode, sources);
    if (owner.startsWith("net.fabricmc.") && /\bclass_\d+/.test(result.stdout)) {
      const names = await (intermediary ??= intermediaryClasses(home, version, join(scratchDir(), "names")));
      const name = (type: string) => names.get(type) ?? type;
      if (cls.superclass) cls.superclass = name(cls.superclass);
      cls.interfaces = cls.interfaces.map(name);
      for (const member of cls.members) {
        const named = member.descriptor.replace(/L([^;]+);/g, (_, type) => "L" + name(dotted(type)).replaceAll(".", "/") + ";");
        if (named !== member.descriptor) {
          member.jarDescriptor = member.descriptor;
          member.descriptor = named;
        }
      }
    }
    return cls;
  };
  const read = (owner: string) => {
    let found = classes.get(owner);
    if (!found) {
      found = (async () => {
        const outer = await javap(owner, paths.jars);
        if (outer || !/^(net\.fabricmc|net\.neoforged)\./.test(owner)) return outer;
        modules ??= Promise.all(paths.jars.filter((jar) => /(?:fabric-api-|neoforge-).*\.jar$/.test(jar))
          .map((jar, i) => unpackModules(home, jar, join(scratchDir(), String(i)), sources))).then((groups) => groups.flat());
        const inner = await modules;
        return inner.length ? javap(owner, inner) : null;
      })();
      classes.set(owner, found);
    }
    return found;
  };
  try {
    const cls = await read(ref.owner);
    const result = { version, ...paths, class: cls, matches: [] as Member[], otherSignatures: [] as Member[] };
    if (!ref.name || !cls) return result;
    result.class = { ...cls, members: [] };
    const seen = new Set<string>();
    const collect = (declaration: ClassInfo) => {
      for (const member of declaration.members) {
        if (member.name !== ref.name || seen.has(member.descriptor)) continue;
        const inherited = declaration.owner !== cls.owner;
        if (inherited && declaration.flags.includes("ACC_INTERFACE") &&
          member.descriptor.startsWith("(") && (member.flags.includes("ACC_PRIVATE") || member.flags.includes("ACC_STATIC"))) continue;
        seen.add(member.descriptor);
        if (!ref.descriptor || member.descriptor === ref.descriptor || member.jarDescriptor === ref.descriptor) result.matches.push(member);
        else result.otherSignatures.push(member);
      }
      return Boolean(ref.descriptor && result.matches.length);
    };
    const OBJECT_METHODS = new Set(["equals", "hashCode", "toString", "getClass", "notify", "notifyAll", "wait", "clone", "finalize", "<init>", "registerNatives"]);
    // Search the class chain first. Interface declarations follow, and nearer signatures hide inherited copies.
    const visited = new Set([cls.owner]);
    const interfaces: string[] = [];
    for (let current: ClassInfo | null = cls; current; ) {
      if (collect(current) || ref.name.startsWith("<")) return result;
      interfaces.push(...current.interfaces);
      if (!current.superclass || visited.has(current.superclass)) break;
      if (current.superclass === "java.lang.Object" && !OBJECT_METHODS.has(ref.name)) break;
      visited.add(current.superclass);
      current = await read(current.superclass);
    }
    for (const owner of interfaces) {
      if (visited.has(owner)) continue;
      visited.add(owner);
      const iface = await read(owner);
      if (iface) {
        if (collect(iface)) return result;
        interfaces.push(...iface.interfaces);
      }
    }
    return result;
  } finally {
    if (scratch) rmSync(scratch, { force: true, recursive: true });
  }
}

type Lookup = Awaited<ReturnType<typeof inspect>>;

function lookupText(side: string, entry: Lookup, ref: Ref): string[] {
  const lines = [side + " " + entry.version];
  const cls = entry.class;
  if (cls) {
    lines.push("  " + cls.owner + (cls.superclass ? " extends " + cls.superclass : "") +
      (cls.interfaces.length ? " implements " + cls.interfaces.join(", ") : "") + " [" + cls.flags.join(", ") + "]",
      "    " + cls.jar);
    if (ref.name && !entry.matches.length) lines.push("    No declaration for " + ref.name + (ref.descriptor ?? ""));
    for (const member of [...cls.members, ...entry.matches, ...entry.otherSignatures]) {
      const alternative = entry.otherSignatures.includes(member) ? "  (other signature)" : "";
      lines.push("    " + member.owner + "." + member.name + " " + member.descriptor + " [" + member.flags.join(", ") + "]" + alternative);
      if (member.jar !== cls.jar) lines.push("      " + member.jar);
      if (member.bytecode) lines.push("      Code:\n" + member.bytecode);
    }
  } else lines.push("  Class not found in selected jars: " + (entry.jars.join(", ") || "(none)"));
  if (!cls || (ref.name && !entry.matches.length)) for (const path of entry.missingJars) lines.push("  Missing cached artifact: " + path);
  return lines;
}

type Blocker = { member: string; mods: number; before?: number; slugs: string[] | null; beforeSlugs?: string[] | null; game?: string; part?: string };
type Verdicts = Record<string, string>;
type StartupRun = { log?: string; failed?: string[]; again?: string; alone?: string; starts?: boolean; mixinsApply?: boolean; loaderRefused?: boolean; ended?: string };
type StartSide = { runs?: StartupRun[]; undecided?: string | null };
type Startup = { command?: string; receipt?: string; ok?: boolean; error?: string; result?: Startup; stages?: { log?: string; exit?: number }[];
  loader?: string; from?: string; to?: string; verdicts?: Record<string, string | Verdicts>; client?: { verdicts?: Verdicts };
  runs?: Partial<Record<Side, StartupRun[]>>; sides?: Partial<Record<Side, StartSide>> };
type Side = "client" | "server";
type FailureLog = { path: string; jars: string[] };
type StartReport = { kind: "start-check"; file: string; pair?: Pair; receipt?: string; ok?: boolean; error?: string; setupLogs: string[];
  sides: Partial<Record<Side, { verdicts: Verdicts; failureLogs: FailureLog[]; undecided?: string }>> };
type LinkReport = { kind: "jars" | "ab"; file: string; pair: Pair; newlyLinkedSlugs: string[]; blockers: Blocker[] };

const slugs = (names: string[]) => [...new Set(names.map(modSlug))].sort();
const pairKey = ({ loader, from, to }: Pair) => loader + ":" + from + ":" + to;

function jarBlockers(jars: JarsSummary): Map<string, Blocker> {
  const byReference = new Map<string, Set<string>>();
  for (const [jar, verdict] of Object.entries(jars.verdicts ?? {})) {
    for (const ref of verdict.left ?? []) {
      const names = byReference.get(ref) ?? new Set<string>();
      names.add(jar);
      byReference.set(ref, names);
    }
  }
  const rows = new Map<string, Blocker>();
  for (const [member, names] of byReference) rows.set(member, { member, mods: names.size, slugs: slugs([...names]) });
  for (const { member, mods, game, part } of jars.top ?? []) rows.set(member,
    { member, mods, slugs: rows.get(member)?.slugs ?? null, ...(game ? { game } : {}), ...(part ? { part } : {}) });
  return rows;
}

function readJson(file: string): unknown {
  try {
    return JSON.parse(readFileSync(file, "utf8").replace(/^\uFEFF/, ""));
  } catch (error) {
    throw new Error(file + ": " + (error instanceof Error ? error.message : String(error)));
  }
}

function jarsByPair(files: string[]) {
  return new Map(files.map((path) => {
    const summary = validateJarsSummary(readJson(path), path);
    return [pairKey(summary), jarBlockers(summary)] as const;
  }));
}

function sideVerdicts(value: Startup, side: Side): Verdicts {
  if (!value.sides) {
    return (side === "client" ? value.client?.verdicts : value.verdicts as Verdicts | undefined) ?? {};
  }
  return Object.fromEntries(Object.entries(value.verdicts ?? {}).flatMap(([jar, verdict]) =>
    typeof verdict === "object" && typeof verdict[side] === "string" ? [[jar, verdict[side]]] : []));
}

function failureLogs(runs: StartupRun[], verdicts: Verdicts, undecided?: string | null): FailureLog[] {
  const found = new Map<string, Set<string>>();
  for (const [index, run] of runs.entries()) {
    if (!run.log) continue;
    const names = [
      ...(run.failed ?? []),
      ...(run.again && run.starts === false ? [run.again] : []),
      ...(run.alone && run.mixinsApply === false ? [run.alone] : []),
    ];
    if (!names.length && !run.loaderRefused && run.ended !== "by itself" && !(undecided && index === runs.length - 1)) continue;
    const jars = found.get(run.log) ?? new Set<string>();
    for (const name of names) jars.add(name);
    found.set(run.log, jars);
  }
  // A receipt can put a log path directly in the reason for an unattributed failure.
  for (const [jar, reason] of [...Object.entries(verdicts), ["", undecided ?? ""]]) {
    const path = /(?:its log: |\(see )(.+?\.log)(?:\)|$)/.exec(reason)?.[1];
    if (!path) continue;
    const jars = found.get(path) ?? new Set<string>();
    if (jar) jars.add(jar);
    found.set(path, jars);
  }
  return [...found].map(([path, jars]) => ({ path, jars: [...jars] }));
}

function startReport(file: string, receipt: Startup): StartReport {
  const value = receipt.result ?? receipt;
  const { loader, from, to } = value;
  const report: StartReport = { kind: "start-check", file, receipt: receipt.receipt, ok: receipt.ok,
    ...(loader && from && to ? { pair: { loader, from, to } } : {}),
    setupLogs: (receipt.stages ?? []).flatMap((stage) => stage.log && (stage.exit || (receipt.error ?? value.error)?.includes(stage.log)) ? [stage.log] : []),
    error: receipt.error ?? value.error, sides: {} };
  for (const side of ["server", "client"] as const) {
    const section = value.sides?.[side];
    const runs = section?.runs ?? value.runs?.[side];
    const verdicts = sideVerdicts(value, side);
    if (!section && !runs && !Object.keys(verdicts).length) continue;
    const logs = failureLogs(runs ?? [], verdicts, section?.undecided);
    report.sides[side] = { verdicts, failureLogs: logs, ...(section?.undecided ? { undecided: section.undecided } : {}) };
  }
  return report;
}

function receiptReports(file: string, filter: string, before: Map<string, Map<string, Blocker>>, after: Map<string, Map<string, Blocker>>): (LinkReport | StartReport)[] {
  const data = readJson(file);
  const pick = (rows: Blocker[]) => {
    const ordered = rows.filter((row) => row.member.toLowerCase().includes(filter) || (row.part ?? "").toLowerCase().includes(filter))
      .sort((a, b) => b.mods - a.mods || a.member.localeCompare(b.member));
    return filter ? ordered : ordered.slice(0, 10);
  };
  if (data && typeof data === "object" && "pairs" in data && Array.isArray(data.pairs) && "mode" in data) {
    return (data as AbReport).pairs.map((row) => {
      const base = before.get(pairKey(row.beforePair ?? row.pair));
      const head = after.get(pairKey(row.pair));
      const delta = new Map([...(row.unblockedBlockers ?? []), ...(row.newBlockers ?? []), ...(row.remainingBlockers ?? [])].map((b) => [b.member, b]));
      const regressions = new Map<string, string[]>();
      for (const { mod, newRefs } of row.regressed ?? []) {
        for (const ref of newRefs) regressions.set(ref, [...(regressions.get(ref) ?? []), mod]);
      }
      const members = new Set(filter ? [...delta.keys(), ...(base?.keys() ?? []), ...(head?.keys() ?? [])] : delta.keys());
      const blockers: Blocker[] = [];
      for (const member of members) {
        const b = delta.get(member);
        const old = base?.get(member);
        const current = head?.get(member);
        const mods = b?.after ?? current?.mods ?? 0;
        // Regression rows list the slugs for just the regressed mods. Use them only if they account for every use.
        const known = regressions.get(member);
        blockers.push({ member, mods, before: b?.before ?? old?.mods ?? 0,
          slugs: (mods === 0 ? [] : current?.slugs ?? (known?.length === mods ? slugs(known) : null)),
          ...(base ? { beforeSlugs: old?.slugs ?? (old ? null : []) } : {}),
          ...(b?.game ? { game: b.game } : {}), ...(b?.part ? { part: b.part } : {}) });
      }
      return { kind: "ab", file, pair: row.pair, newlyLinkedSlugs: slugs(row.newlyLinkedSlugs ?? row.newlyLinked ?? []), blockers: pick(blockers) };
    });
  }
  if (data && typeof data === "object" && "modsThatLink" in data) {
    const jars = validateJarsSummary(data, file);
    const changes = data as { moved?: { "newly link"?: string[] }; againstMain?: { "newly link"?: string[] } };
    const pair = { loader: jars.loader, from: jars.from, to: jars.to };
    return [{ kind: "jars", file, pair, newlyLinkedSlugs: slugs(changes.againstMain?.["newly link"] ?? changes.moved?.["newly link"] ?? []),
      blockers: pick([...jarBlockers(jars).values()]) }];
  }
  if (data && typeof data === "object" && ("sides" in data || ("client" in data && "verdicts" in data) ||
    ("command" in data && data.command === "start-check"))) return [startReport(file, data as Startup)];
  throw new Error(file + ": expected an A/B, jars, or start-check receipt");
}

function receiptText(reports: (LinkReport | StartReport)[], filtered: boolean): string {
  return reports.flatMap((report) => {
    const lines = [report.kind + (report.pair ? " " + pairKey(report.pair) : "") + " (" + report.file + ")"];
    if (report.kind === "start-check") {
      if (report.receipt) lines.push("  Receipt: " + report.receipt);
      if (report.error) lines.push("  " + report.error);
      for (const path of report.setupLogs) lines.push("  Setup log: " + path);
      for (const [side, info] of Object.entries(report.sides)) {
        lines.push("  " + side);
        if (info.undecided) lines.push("    undecided: " + info.undecided);
        for (const [jar, verdict] of Object.entries(info.verdicts)) lines.push("    " + modSlug(jar) + ": " + verdict);
        for (const log of info.failureLogs) lines.push("    Log: " + log.path + (log.jars.length ? " (" + slugs(log.jars).join(", ") + ")" : ""));
      }
    } else {
      lines.push("  Newly linked: " + (report.newlyLinkedSlugs.join(", ") || "none recorded"));
      if (filtered && !report.blockers.length) lines.push("  No matching blocker in this receipt");
      for (const blocker of report.blockers) {
        lines.push("  " + (blocker.before === undefined ? "" : blocker.before + " -> ") + blocker.mods + "  " + blocker.member);
        if (blocker.slugs?.length) lines.push("    " + blocker.slugs.join(", "));
        if (blocker.slugs === null) lines.push("    Impacted slugs absent from receipt");
        if (blocker.beforeSlugs?.length) lines.push("    Before: " + blocker.beforeSlugs.join(", "));
        if (blocker.game) lines.push("    " + blocker.game);
      }
    }
    return lines;
  }).join("\n");
}

async function main(args: string[]) {
  if (!args.length || args.includes("--help") || args.includes("-h")) return console.log(usage);
  const command = args[0] as Command;
  if (!Object.hasOwn(values, command)) throw new Error("Unknown command " + command + "\n" + usage);
  const { terms, options, switches, get } = parseArgs(command, args.slice(1));
  const json = switches.has("--json");
  if (command === "receipt") {
    const filter = get("--blocker")?.toLowerCase() ?? "";
    const before = jarsByPair(options.get("--before-jars") ?? []);
    const after = jarsByPair(options.get("--after-jars") ?? []);
    const reports = terms.flatMap((file) => receiptReports(file, filter, before, after));
    return console.log(json ? JSON.stringify({ reports }, null, 2) : receiptText(reports, Boolean(filter)));
  }
  const loader = get("--loader");
  const from = get("--from");
  const to = get("--to");
  if (loader !== "fabric" && loader !== "neoforge") throw new Error("--loader must be fabric or neoforge");
  if (!from || !to || ![from, to].every((v) => /^\d+(?:\.\d+){1,2}$/.test(v))) throw new Error("--from and --to must be Minecraft release versions");
  const ref = reference(command, terms[0]);
  // Only Fabric API can select a build published under a different Minecraft release.
  const cached = loader === "fabric" && !get("--route") && ref.owner.startsWith("net.fabricmc.fabric.")
    ? cachedRoute({ loader, from, to }) : undefined;
  const routeFile = get("--route") ?? cached?.file;
  const route = cached?.route ?? (routeFile ? readJson(routeFile) as Route : undefined);
  if (routeFile && (route?.loader?.name !== loader || ![from, to].every((v) => Object.hasOwn(route?.loader?.versions ?? {}, v)))) {
    throw new Error(routeFile + " does not pin " + loader + " " + from + " and " + to);
  }
  for (const key of ["--from-jar", "--to-jar"]) {
    for (const path of options.get(key) ?? []) if (!isFile(path)) throw new Error(key + ": jar does not exist: " + path);
  }
  const home = jdk(25);
  const results = await Promise.allSettled([
    inspect(from, ref, home, switches.has("--bytecode"), artifacts(loader, from, options.get("--from-jar") ?? [], route)),
    inspect(to, ref, home, switches.has("--bytecode"), artifacts(loader, to, options.get("--to-jar") ?? [], route)),
  ]);
  const [before, after] = results.map((result) => {
    if (result.status === "rejected") throw result.reason;
    return result.value;
  });
  if (json) return console.log(JSON.stringify({ loader, reference: ref, route: routeFile, before, after }, null, 2));
  const lines = [...lookupText("Before", before, ref), ...lookupText("After", after, ref)];
  if (routeFile) lines.unshift("Route: " + routeFile);
  for (const old of before.matches) {
    const moved = after.matches.find((member) => member.descriptor === old.descriptor && member.owner !== old.owner);
    if (moved) lines.push("Declaration moved: " + old.owner + " -> " + moved.owner + " " + old.descriptor);
  }
  console.log(lines.join("\n"));
}

if (import.meta.main) {
  try {
    await main(process.argv.slice(2));
  } catch (error) {
    console.error(error instanceof Error ? error.message : String(error));
    process.exitCode = 2;
  }
}
