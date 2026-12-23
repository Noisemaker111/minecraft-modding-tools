#!/usr/bin/env bun
/**
 * Blood-era cross-pack compatibility oracle (`mmt dev oracle blood-compat`).
 *
 * Reuses MMT's loader knowledge (`knowledge/pack-loaders.json`), versioned
 * contract hashes (`evidence.ts`), direct Blood source symbol extraction
 * (`mc-hyper/blood-jvm/` + `mc-client-hyper/blood-client-runtime/`), live
 * Blood runtime probes, and optional brief real-OpenJDK boot traces
 * (`--hotspot-trace`) in read-only disposable scratch dirs.
 *
 * Outputs one ranked per-version/per-loader coverage matrix, exact missing
 * runtime-hit & static boundary methods, and 6-8 disjoint parallelizable
 * subsystem batches for simultaneous fan-out.
 */
import { existsSync, mkdirSync, readFileSync, readdirSync, statSync, writeFileSync } from "node:fs";
import { homedir } from "node:os";
import { basename, dirname, join, resolve } from "node:path";
import { inflateRawSync } from "node:zlib";
import {
  diffSymbolsAgainstBlood,
  extractBloodRuntimeSymbols,
  parseClassExternalMethodRefs,
  type BloodSymbolIndex,
  type CoverageSummary,
} from "./blood-symbols.ts";
import { contracts } from "./evidence.ts";
import { runHotSpotBootTrace, type HotSpotTraceResult } from "./hotspot-trace.ts";
import { bloodTargets, workspace, type BloodTargets } from "./workspace.ts";

export type LoaderKind =
  | "vanilla"
  | "neoforge"
  | "forge"
  | "fabric"
  | "quilt"
  | "paper"
  | "spigot"
  | "unknown";

export type TargetMode = "both" | "server" | "client";

export interface PackTarget {
  label: string;
  path: string;
  clientDir?: string;
}

export interface LoaderKnowledge {
  loaders: Record<
    string,
    {
      style?: string;
      aliases?: string[];
      launchJar?: string;
      metadata?: { file: string; from?: string; below?: string }[];
      failed?: string[];
    }
  >;
}

/** 8 disjoint subsystem lanes for parallelizable Blood worker fan-out. */
export type SubsystemId =
  | "jdk-core-lang"
  | "jdk-threads-classloading"
  | "jdk-nio-io-net"
  | "jdk-reflect-unsafe-invoke"
  | "loader-bootstrap-apis"
  | "mixin-weaver-asm"
  | "client-lwjgl-window-render"
  | "mc-bootstrap-net-world";

export const SUBSYSTEM_OWNERS: Record<SubsystemId, string> = {
  "jdk-core-lang": "mc-hyper/blood-jvm (shims.blood) + mc-client-hyper/blood-client-runtime (jdk_boundary.blood)",
  "jdk-threads-classloading": "mc-hyper/blood-jvm (interp.blood, shims.blood) + blood-client-runtime (jdk_boundary.blood)",
  "jdk-nio-io-net": "mc-hyper/blood-jvm (shims.blood) + blood-client-runtime (jdk_boundary.blood)",
  "jdk-reflect-unsafe-invoke": "mc-hyper/blood-jvm (interp.blood, shims.blood) + blood-client-runtime (native_boundary.blood)",
  "loader-bootstrap-apis": "mc-hyper/blood-jvm (pack.blood, jar.blood) + blood-server (mod_api.blood)",
  "mixin-weaver-asm": "mc-hyper/blood-mixin (weaver.blood, mixin_meta.blood)",
  "client-lwjgl-window-render": "mc-client-hyper/blood-client-runtime (native_boundary.blood) + blood-client",
  "mc-bootstrap-net-world": "mc-hyper/blood-jvm + blood-mod-aot + blood-server (mc-proto, mc-world)",
};

export interface BoundaryFamilyDef {
  id: string;
  subsystem: SubsystemId;
  ownerModule: string;
  patterns: string[];
}

export const BOUNDARY_FAMILIES: BoundaryFamilyDef[] = [
  {
    id: "jdk-threads-classloading",
    subsystem: "jdk-threads-classloading",
    ownerModule: SUBSYSTEM_OWNERS["jdk-threads-classloading"],
    patterns: ["java/lang/Thread", "java/lang/ref/Reference", "java/lang/ClassLoader", "java/util/concurrent/"],
  },
  {
    id: "jdk-nio-io-net",
    subsystem: "jdk-nio-io-net",
    ownerModule: SUBSYSTEM_OWNERS["jdk-nio-io-net"],
    patterns: ["java/nio/file/", "java/nio/channels/", "java/net/Socket", "java/net/URL", "sun/nio/"],
  },
  {
    id: "jdk-reflect-unsafe-invoke",
    subsystem: "jdk-reflect-unsafe-invoke",
    ownerModule: SUBSYSTEM_OWNERS["jdk-reflect-unsafe-invoke"],
    patterns: ["java/lang/invoke/MethodHandles", "java/lang/reflect/", "sun/misc/Unsafe", "jdk/internal/misc/Unsafe"],
  },
  {
    id: "loader-neoforge-fml",
    subsystem: "loader-bootstrap-apis",
    ownerModule: SUBSYSTEM_OWNERS["loader-bootstrap-apis"],
    patterns: ["net/neoforged/", "cpw/mods/modlauncher", "cpw/mods/bootstraplauncher", "cpw/mods/jarhandling"],
  },
  {
    id: "loader-forge",
    subsystem: "loader-bootstrap-apis",
    ownerModule: SUBSYSTEM_OWNERS["loader-bootstrap-apis"],
    patterns: ["net/minecraftforge/fml/", "net/minecraftforge/common/", "net/minecraftforge/event/"],
  },
  {
    id: "loader-fabric-quilt",
    subsystem: "loader-bootstrap-apis",
    ownerModule: SUBSYSTEM_OWNERS["loader-bootstrap-apis"],
    patterns: ["net/fabricmc/loader/", "net/fabricmc/fabric/", "org/quiltmc/loader/"],
  },
  {
    id: "loader-paper-bukkit",
    subsystem: "loader-bootstrap-apis",
    ownerModule: SUBSYSTEM_OWNERS["loader-bootstrap-apis"],
    patterns: ["org/bukkit/", "io/papermc/paper/", "com/destroystokyo/paper/", "org/spigotmc/"],
  },
  {
    id: "mixin-asm",
    subsystem: "mixin-weaver-asm",
    ownerModule: SUBSYSTEM_OWNERS["mixin-weaver-asm"],
    patterns: ["org/spongepowered/asm/mixin/", "com/llamalad7/mixinextras/", "org/objectweb/asm/"],
  },
  {
    id: "client-lwjgl-render",
    subsystem: "client-lwjgl-window-render",
    ownerModule: SUBSYSTEM_OWNERS["client-lwjgl-window-render"],
    patterns: ["org/lwjgl/glfw/", "org/lwjgl/opengl/", "org/lwjgl/openal/", "org/lwjgl/stb/", "org/lwjgl/system/", "net/minecraft/client/gui/", "net/minecraft/client/renderer/", "com/mojang/blaze3d/"],
  },
  {
    id: "mc-net-world",
    subsystem: "mc-bootstrap-net-world",
    ownerModule: SUBSYSTEM_OWNERS["mc-bootstrap-net-world"],
    patterns: ["net/minecraft/network/", "io/netty/buffer/", "io/netty/channel/", "net/minecraft/core/Registry", "net/minecraft/world/level/", "com/mojang/serialization/"],
  },
];

const FAMILY_BUFS = BOUNDARY_FAMILIES.map((f) => ({
  def: f,
  pats: f.patterns.map((p) => Buffer.from(p, "ascii")),
}));

export interface PackStaticScan {
  loader: LoaderKind;
  loaderDetail: string;
  mcVersion: string;
  mainClass: string | null;
  launchArtifact: string | null;
  topJars: number;
  modJars: number;
  pluginJars: number;
  nestedJars: number;
  classes: number;
  mixinConfigs: number;
  accessWideners: number;
  accessTransformers: number;
  coremods: number;
  unreadableJars: number;
  families: Record<string, number>;
  /** Unique external boundary `owner.method` refs discovered across the pack's classes. */
  externalMethodRefCount: number;
  /** Method ref -> count of JARs referencing it (for Pareto ranking). */
  methodRefJarCounts: Record<string, number>;
  elapsedMs: number;
}

export interface JavaRefResult {
  status: "ok" | "missing-entry" | "no-java" | "skipped";
  javaVersion: string | null;
  mainClass: string | null;
  protocolVersion: number | null;
  detail: string;
}

export interface BloodServerProbeResult {
  status: "ok" | "blocked" | "step-limit" | "error" | "unavailable" | "skipped";
  binary: string | null;
  discoveredLoader: string | null;
  mainClass: string | null;
  archivesIndexed: number;
  classesIndexed: number;
  classesLoaded: number;
  clinits: number;
  ops: number;
  nativeCalls: number;
  execMs: number;
  blocker: string | null;
  stackTop: string | null;
}

export interface BloodClientProbeResult {
  status: "ok" | "blocked" | "step-limit" | "error" | "unavailable" | "skipped";
  binary: string | null;
  clientDir: string | null;
  boundaryVerifyOk: boolean | null;
  archivesIndexed: number;
  classesIndexed: number;
  classesLoaded: number;
  clinits: number;
  ops: number;
  boundaryHandled: number;
  boundaryUnhandled: number;
  execMs: number;
  blocker: string | null;
  firstUnhandledBoundary: string | null;
  caller: string | null;
}

export interface PackCompatRow {
  label: string;
  path: string;
  scan: PackStaticScan;
  staticCoverage: CoverageSummary;
  hotspotTrace: HotSpotTraceResult;
  hotspotCoverage: CoverageSummary | null;
  javaRef: JavaRefResult;
  bloodServer: BloodServerProbeResult;
  bloodClient: BloodClientProbeResult;
  firstBlocker: string | null;
  blockerSubsystem: SubsystemId | null;
}

export interface RankedGap {
  rank: number;
  id: string;
  kind: "live-blocker" | "hotspot-missing" | "static-missing" | "static-surface";
  subsystem: SubsystemId;
  ownerModule: string;
  packsBlocked: number;
  packsAffected: string[];
  modsImpacted: number;
  callsObserved: number;
  sample: string;
}

export interface SubsystemBatch {
  batch: number;
  subsystem: SubsystemId;
  ownerModule: string;
  priority: "P0" | "P1" | "P2";
  packsUnblocked: string[];
  liveBlockers: string[];
  hotspotMissingTop: string[];
  staticMissingTop: string[];
  staticMissingTotal: number;
  canRunInParallel: boolean;
}

export interface BloodCompatReport {
  schema: "mmt-blood-compat-v2";
  generatedAt: string;
  mmtContracts: Record<string, string>;
  bloodImpl: {
    serverDir: string | null;
    serverFiles: number;
    serverOwners: number;
    serverMethods: number;
    clientDir: string | null;
    clientFiles: number;
    clientOwners: number;
    clientMethods: number;
  };
  targets: {
    serverRoot: string;
    clientRoot: string;
    bloodJvmBin: string | null;
    bloodClientRuntimeBin: string | null;
    jmodsDir: string | null;
    javaVersion: string | null;
  };
  packs: PackCompatRow[];
  rankedGaps: RankedGap[];
  parallelBatches: SubsystemBatch[];
}

export interface BloodCompatOpts {
  packs: PackTarget[];
  allKnown: boolean;
  allLoaders: boolean;
  scanRoots: string[];
  clientDir?: string;
  target: TargetMode;
  serverBin?: string;
  clientBin?: string;
  bloodJvmSrc?: string;
  bloodClientSrc?: string;
  jmodsDir?: string;
  maxSteps: number;
  withJava: boolean;
  hotspotTrace: boolean;
  traceSeconds: number;
  noExec: boolean;
  json: boolean;
  out?: string;
  help: boolean;
}

export const USAGE =
  "Usage: mmt dev oracle blood-compat [--packs <dir1,dir2> | --pack <label=dir> | --all-known] [--scan-root <dir>] [--client-dir <dir>] [--target both|server|client] [--server-bin <exe>] [--client-bin <exe>] [--blood-jvm-src <dir>] [--blood-client-src <dir>] [--jmods <dir>] [--max-steps N] [--with-java] [--hotspot-trace] [--trace-seconds N] [--no-exec] [--json] [--out <file>]";

export function parseArgs(argv: string[]): BloodCompatOpts {
  const opts: BloodCompatOpts = {
    packs: [],
    allKnown: false,
    allLoaders: false,
    scanRoots: [],
    target: "both",
    maxSteps: 500_000,
    withJava: false,
    hotspotTrace: false,
    traceSeconds: 8,
    noExec: false,
    json: false,
    help: false,
  };
  const need = (flag: string, v: string | undefined): string => {
    if (!v || v.startsWith("--")) throw new Error(`Missing value for ${flag}\n${USAGE}`);
    return v;
  };
  const addPackSpec = (spec: string) => {
    const eq = spec.indexOf("=");
    if (eq > 0 && eq < spec.length - 1 && !spec.slice(0, eq).includes("/") && !spec.slice(0, eq).includes("\\")) {
      opts.packs.push({ label: spec.slice(0, eq), path: resolve(spec.slice(eq + 1)) });
    } else {
      const p = resolve(spec);
      opts.packs.push({ label: smartPackLabel(p), path: p });
    }
  };
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    if (a === "--help" || a === "-h") opts.help = true;
    else if (a === "--all-known") opts.allKnown = true;
    else if (a === "--all-loaders") opts.allLoaders = true;
    else if (a === "--with-java") opts.withJava = true;
    else if (a === "--hotspot-trace") opts.hotspotTrace = true;
    else if (a === "--no-exec") opts.noExec = true;
    else if (a === "--json") opts.json = true;
    else if (a === "--pack") addPackSpec(need(a, argv[++i]));
    else if (a === "--packs") {
      for (const item of need(a, argv[++i]).split(",").map((s) => s.trim()).filter(Boolean)) addPackSpec(item);
    } else if (a === "--scan-root") opts.scanRoots.push(resolve(need(a, argv[++i])));
    else if (a === "--client-dir") opts.clientDir = resolve(need(a, argv[++i]));
    else if (a === "--server-bin") opts.serverBin = resolve(need(a, argv[++i]));
    else if (a === "--client-bin") opts.clientBin = resolve(need(a, argv[++i]));
    else if (a === "--blood-jvm-src") opts.bloodJvmSrc = resolve(need(a, argv[++i]));
    else if (a === "--blood-client-src") opts.bloodClientSrc = resolve(need(a, argv[++i]));
    else if (a === "--jmods") opts.jmodsDir = resolve(need(a, argv[++i]));
    else if (a === "--out") opts.out = resolve(need(a, argv[++i]));
    else if (a === "--target") {
      const t = need(a, argv[++i]);
      if (t !== "both" && t !== "server" && t !== "client") throw new Error(`Invalid --target ${t}`);
      opts.target = t;
    } else if (a === "--max-steps") {
      const n = Number(need(a, argv[++i]));
      if (!Number.isInteger(n) || n <= 0) throw new Error(`--max-steps must be a positive integer`);
      opts.maxSteps = n;
    } else if (a === "--trace-seconds") {
      const n = Number(need(a, argv[++i]));
      if (!Number.isInteger(n) || n <= 0) throw new Error(`--trace-seconds must be a positive integer`);
      opts.traceSeconds = n;
    } else if (a.startsWith("-")) {
      throw new Error(`Unknown flag: ${a}\n${USAGE}`);
    } else {
      addPackSpec(a);
    }
  }
  return opts;
}

const GENERIC_DIR_NAMES = new Set(["server", "client", "mods", "plugins"]);
export function smartPackLabel(dir: string): string {
  const b = basename(dir);
  if (GENERIC_DIR_NAMES.has(b.toLowerCase())) {
    const parent = basename(dirname(dir));
    if (parent && parent !== "." && parent !== "/") return `${parent}/${b}`;
  }
  return b;
}

export function loadPackLoaderKnowledge(mmtRoot = workspace.mmt): LoaderKnowledge {
  const raw = readFileSync(join(mmtRoot, "knowledge", "pack-loaders.json"), "utf8");
  return JSON.parse(raw) as LoaderKnowledge;
}

// ---------------------------------------------------------------------------
// Minimal ZIP central directory + JVMS §4 constant-pool scanner (pure Bun)
// ---------------------------------------------------------------------------

interface ZipCentralEntry {
  name: string;
  method: number;
  compSize: number;
  uncompSize: number;
  localOffset: number;
}

function findEocd(buf: Buffer): number {
  const start = Math.max(0, buf.length - 65557);
  for (let p = buf.length - 22; p >= start; p--) {
    if (buf.readUInt32LE(p) === 0x06054b50) return p;
  }
  return -1;
}

export function readZipCentralEntries(buf: Buffer): ZipCentralEntry[] {
  const eocd = findEocd(buf);
  if (eocd < 0) return [];
  const total = buf.readUInt16LE(eocd + 10);
  let off = buf.readUInt32LE(eocd + 16);
  const out: ZipCentralEntry[] = [];
  for (let i = 0; i < total && off + 46 <= buf.length; i++) {
    if (buf.readUInt32LE(off) !== 0x02014b50) break;
    const nameLen = buf.readUInt16LE(off + 28);
    const extraLen = buf.readUInt16LE(off + 30);
    const commentLen = buf.readUInt16LE(off + 32);
    out.push({
      name: buf.toString("utf8", off + 46, off + 46 + nameLen),
      method: buf.readUInt16LE(off + 10),
      compSize: buf.readUInt32LE(off + 20),
      uncompSize: buf.readUInt32LE(off + 24),
      localOffset: buf.readUInt32LE(off + 42),
    });
    off += 46 + nameLen + extraLen + commentLen;
  }
  return out;
}

function readZipEntryBytes(buf: Buffer, e: ZipCentralEntry): Buffer | null {
  const lo = e.localOffset;
  if (lo + 30 > buf.length || buf.readUInt32LE(lo) !== 0x04034b50) return null;
  const dataOff = lo + 30 + buf.readUInt16LE(lo + 26) + buf.readUInt16LE(lo + 28);
  if (dataOff + e.compSize > buf.length) return null;
  const slice = buf.subarray(dataOff, dataOff + e.compSize);
  try {
    return e.method === 0 ? Buffer.from(slice) : inflateRawSync(slice);
  } catch {
    return null;
  }
}

/** Fast prefiltered JVMS §4 constant-pool scan for boundary family presence. */
export function scanClassConstantPoolFamilies(bytes: Buffer, want: Set<string>): string[] {
  if (want.size === 0 || bytes.length < 10 || bytes[0] !== 0xca || bytes[1] !== 0xfe || bytes[2] !== 0xba || bytes[3] !== 0xbe) {
    return [];
  }
  const present = FAMILY_BUFS.filter((f) => want.has(f.def.id) && f.pats.some((p) => bytes.includes(p)));
  if (present.length === 0) return [];
  const hits: string[] = [];
  const live = new Set(present.map((f) => f.def.id));
  const count = bytes.readUInt16BE(8);
  let off = 10;
  let i = 1;
  while (i < count && off < bytes.length && live.size > 0) {
    const tag = bytes[off++];
    if (tag === 1) {
      if (off + 2 > bytes.length) break;
      const len = bytes.readUInt16BE(off);
      off += 2;
      if (off + len > bytes.length) break;
      const sub = bytes.subarray(off, off + len);
      off += len;
      for (const f of present) {
        if (!live.has(f.def.id)) continue;
        if (f.pats.some((p) => sub.includes(p))) {
          hits.push(f.def.id);
          live.delete(f.def.id);
        }
      }
    } else if (tag === 7 || tag === 8 || tag === 16 || tag === 19 || tag === 20) off += 2;
    else if (tag === 15) off += 3;
    else if (tag === 3 || tag === 4 || tag === 9 || tag === 10 || tag === 11 || tag === 12 || tag === 17 || tag === 18) off += 4;
    else if (tag === 5 || tag === 6) {
      off += 8;
      i++;
    } else break;
    i++;
  }
  return hits;
}

function parseManifestMainClass(text: string): string | null {
  const unfolded = text.replace(/\r?\n /g, "");
  const m = /^Main-Class:\s*([^\r\n]+)/m.exec(unfolded);
  return m ? m[1].trim() : null;
}

function listJarsInDir(dir: string): string[] {
  if (!existsSync(dir)) return [];
  try {
    return readdirSync(dir)
      .filter((f) => f.toLowerCase().endsWith(".jar"))
      .sort()
      .map((f) => join(dir, f));
  } catch {
    return [];
  }
}

function inferMcVersionFromText(text: string): string | null {
  const m = /(?:^|[^0-9.])(26\.\d+(?:\.\d+)?|1\.\d+(?:\.\d+)?)(?:$|[^0-9.])/.exec(text);
  return m ? m[1] : null;
}

function inferMcFromNeoForgeVersion(nfVer: string): string | null {
  const m = /^(2[01])\.(\d+)\./.exec(nfVer);
  if (m) return `1.${m[1]}.${m[2]}`;
  const m26 = /^(26\.\d+(?:\.\d+)?)\./.exec(nfVer);
  if (m26) return m26[1];
  return null;
}

/** Static scan of a pack directory reusing MMT's `knowledge/pack-loaders.json` metadata rules. */
export function scanPackDirectory(packDir: string, knowledge = loadPackLoaderKnowledge()): PackStaticScan {
  const started = performance.now();
  const topJars = listJarsInDir(packDir);
  const modJars = listJarsInDir(join(packDir, "mods"));
  const pluginJars = listJarsInDir(join(packDir, "plugins"));

  const loaderMetaFiles = new Map<string, LoaderKind>();
  for (const [name, cfg] of Object.entries(knowledge.loaders)) {
    for (const meta of cfg.metadata ?? []) {
      if (!loaderMetaFiles.has(meta.file)) {
        loaderMetaFiles.set(meta.file, name as LoaderKind);
      }
    }
  }
  loaderMetaFiles.set("paper-plugin.yml", "paper");
  loaderMetaFiles.set("plugin.yml", "spigot");

  const loaderVotes = new Map<LoaderKind, number>();
  const vote = (k: LoaderKind, weight = 1) => loaderVotes.set(k, (loaderVotes.get(k) ?? 0) + weight);

  let mcVersion = inferMcVersionFromText(packDir) ?? "unknown";
  let mainClass: string | null = null;
  let launchArtifact: string | null = null;
  let loaderDetail = "";

  const dirEntries = existsSync(packDir) ? readdirSync(packDir) : [];
  if (dirEntries.includes("fabric-server-launch.jar")) {
    vote("fabric", 20);
    launchArtifact = join(packDir, "fabric-server-launch.jar");
    loaderDetail = "fabric-server-launch.jar";
  }
  if (dirEntries.includes("quilt-server-launch.jar")) {
    vote("quilt", 20);
    launchArtifact = join(packDir, "quilt-server-launch.jar");
    loaderDetail = "quilt-server-launch.jar";
  }
  for (const f of dirEntries) {
    const low = f.toLowerCase();
    if (low.startsWith("neoforge-") && low.endsWith(".jar")) {
      vote("neoforge", 15);
      loaderDetail ||= f;
      if (mcVersion === "unknown") {
        const nfVer = /^neoforge-([0-9.]+)/.exec(low)?.[1];
        if (nfVer) mcVersion = inferMcFromNeoForgeVersion(nfVer) ?? mcVersion;
      }
    } else if (low.startsWith("forge-") && low.endsWith(".jar")) {
      vote("forge", 15);
      loaderDetail ||= f;
      if (mcVersion === "unknown") mcVersion = inferMcVersionFromText(low) ?? mcVersion;
    } else if (low.startsWith("paper") && low.endsWith(".jar")) {
      vote("paper", 25);
      launchArtifact = join(packDir, f);
      loaderDetail = f;
    } else if ((low.startsWith("spigot") || low.startsWith("purpur")) && low.endsWith(".jar")) {
      vote("spigot", 25);
      launchArtifact = join(packDir, f);
      loaderDetail = f;
    }
  }

  for (const script of ["run.sh", "run.bat", "startserver.sh", "startserver.bat"]) {
    const sp = join(packDir, script);
    if (!existsSync(sp)) continue;
    const text = readFileSync(sp, "utf8");
    if (/neoforge/i.test(text)) {
      vote("neoforge", 20);
      const argMatch = /@?(libraries\/net\/neoforged\/neoforge\/([^\s/\\]+)\/[^\s]+)/.exec(text);
      if (argMatch) {
        loaderDetail = `neoforge ${argMatch[2]}`;
        const argsFile = join(packDir, argMatch[1]);
        if (existsSync(argsFile)) {
          const argsText = readFileSync(argsFile, "utf8");
          const mcFromArgs = /--fml\.mcVersion\s+([^\s]+)/.exec(argsText)?.[1];
          if (mcFromArgs && inferMcVersionFromText(mcFromArgs)) mcVersion = mcFromArgs;
          else if (mcVersion === "unknown") mcVersion = inferMcFromNeoForgeVersion(argMatch[2]) ?? mcVersion;
          const mainFromArgs = /\n([a-zA-Z0-9_$.]+Main|[a-zA-Z0-9_$.]+BootstrapLauncher)\s*$/m.exec(argsText)?.[1];
          if (mainFromArgs) mainClass = mainFromArgs;
          launchArtifact = argsFile;
        } else if (mcVersion === "unknown") {
          mcVersion = inferMcFromNeoForgeVersion(argMatch[2]) ?? mcVersion;
        }
      }
    } else if (/minecraftforge/i.test(text)) {
      vote("forge", 20);
      const argMatch = /@?(libraries\/net\/minecraftforge\/forge\/([^\s/\\]+)\/[^\s]+)/.exec(text);
      if (argMatch) {
        loaderDetail = `forge ${argMatch[2]}`;
        const ver = inferMcVersionFromText(argMatch[2]);
        if (ver) mcVersion = ver;
        launchArtifact = join(packDir, argMatch[1]);
      }
    }
  }

  if (existsSync(join(packDir, "libraries", "net", "neoforged", "neoforge"))) {
    vote("neoforge", 15);
    const vers = readdirSync(join(packDir, "libraries", "net", "neoforged", "neoforge")).sort();
    if (vers.length) {
      loaderDetail ||= `neoforge ${vers[0]}`;
      const argsCandidate = join(packDir, "libraries", "net", "neoforged", "neoforge", vers[0], "unix_args.txt");
      if (existsSync(argsCandidate)) {
        launchArtifact ||= argsCandidate;
        const t = readFileSync(argsCandidate, "utf8");
        const mcM = /--fml\.mcVersion\s+([^\s]+)/.exec(t)?.[1];
        if (mcM && inferMcVersionFromText(mcM)) mcVersion = mcM;
        else if (mcVersion === "unknown") mcVersion = inferMcFromNeoForgeVersion(vers[0]) ?? mcVersion;
        if (!mainClass && t.includes("cpw.mods.bootstraplauncher.BootstrapLauncher")) {
          mainClass = "cpw.mods.bootstraplauncher.BootstrapLauncher";
        }
      }
    }
  } else if (existsSync(join(packDir, "libraries", "net", "minecraftforge", "forge"))) {
    vote("forge", 15);
    const vers = readdirSync(join(packDir, "libraries", "net", "minecraftforge", "forge")).sort();
    if (vers.length) {
      loaderDetail ||= `forge ${vers[0]}`;
      const v = inferMcVersionFromText(vers[0]);
      if (v) mcVersion = v;
      const argsCandidate = join(packDir, "libraries", "net", "minecraftforge", "forge", vers[0], "unix_args.txt");
      if (existsSync(argsCandidate)) {
        launchArtifact ||= argsCandidate;
        if (!mainClass) mainClass = "cpw.mods.bootstraplauncher.BootstrapLauncher";
      }
    }
  }

  if (existsSync(join(packDir, "version.json"))) {
    try {
      const vj = JSON.parse(readFileSync(join(packDir, "version.json"), "utf8")) as { id?: string };
      if (vj.id) mcVersion = vj.id;
    } catch {
      // ignore
    }
  }

  for (const candidate of ["server.jar", "server-mojang.jar", "client.jar"]) {
    const p = join(packDir, candidate);
    if (existsSync(p)) {
      if (!launchArtifact) launchArtifact = p;
      vote("vanilla", 5);
    }
  }

  let nestedJars = 0;
  let classes = 0;
  let mixinConfigs = 0;
  let accessWideners = 0;
  let accessTransformers = 0;
  let coremods = 0;
  let unreadableJars = 0;
  const familyCounts = new Map<string, number>();
  const methodRefJarCounts = new Map<string, number>();

  const scanJarBuffer = (
    buf: Buffer,
    extractRefs: boolean,
    isModOrPlugin: boolean,
    depth: number,
    jarFamilies: Set<string>,
    want: Set<string>,
    jarRefs: Set<string>,
  ) => {
    const entries = readZipCentralEntries(buf);
    if (entries.length === 0) {
      unreadableJars++;
      return;
    }

    // Bound per-JAR exact Methodref inflation so 468-mod packs (ATM10) finish in seconds
    // while still sampling every mod JAR's classes (and 100% of small packs).
    let sampledClasses = 0;
    const totalModCount = modJars.length + pluginJars.length;
    const maxSample = isModOrPlugin ? (totalModCount > 80 ? 32 : 250) : 250;

    for (const e of entries) {
      const name = e.name;
      if (name === "META-INF/MANIFEST.MF" && depth === 0 && !mainClass) {
        const raw = readZipEntryBytes(buf, e);
        if (raw) {
          const mc = parseManifestMainClass(raw.toString("utf8"));
          if (mc) mainClass = mc;
        }
      } else if (name === "version.json" && depth === 0 && mcVersion === "unknown") {
        const raw = readZipEntryBytes(buf, e);
        if (raw) {
          try {
            const vj = JSON.parse(raw.toString("utf8")) as { id?: string };
            if (vj.id) mcVersion = vj.id;
          } catch {
            // ignore
          }
        }
      } else if (name === "META-INF/versions.list" && depth === 0) {
        vote("vanilla", 8);
        const raw = readZipEntryBytes(buf, e);
        if (raw && mcVersion === "unknown") {
          const v = inferMcVersionFromText(raw.toString("utf8"));
          if (v) mcVersion = v;
        }
      }

      const metaLoader = loaderMetaFiles.get(name);
      if (metaLoader) vote(metaLoader, isModOrPlugin ? 2 : 5);

      if (name.endsWith(".class")) {
        classes++;
        const needFam = isModOrPlugin && want.size > 0;
        const needRefs = extractRefs && sampledClasses < maxSample;
        if (needFam || needRefs) {
          const raw = readZipEntryBytes(buf, e);
          if (raw) {
            if (needFam) {
              for (const fam of scanClassConstantPoolFamilies(raw, want)) {
                jarFamilies.add(fam);
                want.delete(fam);
              }
            }
            if (needRefs) {
              sampledClasses++;
              for (const ref of parseClassExternalMethodRefs(raw)) {
                jarRefs.add(ref);
              }
            }
          }
        }
      } else if (/(^|\/)[^/]*mixins?[^/]*\.json$/i.test(name)) {
        mixinConfigs++;
      } else if (name.endsWith(".accesswidener")) {
        accessWideners++;
      } else if (/accesstransformer[^/]*\.cfg$/i.test(name)) {
        accessTransformers++;
      } else if (name.endsWith("coremods.json")) {
        coremods++;
      } else if (depth < 2 && /^META-INF\/(jars|jarjar)\/[^/]+\.jar$/i.test(name)) {
        nestedJars++;
        const nestedRaw = readZipEntryBytes(buf, e);
        if (nestedRaw) scanJarBuffer(nestedRaw, extractRefs, isModOrPlugin, depth + 1, jarFamilies, want, jarRefs);
      }
    }
  };

  // Prefer extracting mainClass from the launchArtifact jar first so e.g. server.jar wins over client.jar.
  const orderedTopJars = launchArtifact && topJars.includes(launchArtifact)
    ? [launchArtifact, ...topJars.filter((j) => j !== launchArtifact)]
    : topJars;

  for (const jar of orderedTopJars) {
    try {
      const jarRefs = new Set<string>();
      scanJarBuffer(readFileSync(jar), modJars.length + pluginJars.length === 0, false, 0, new Set<string>(), new Set<string>(), jarRefs);
      for (const r of jarRefs) methodRefJarCounts.set(r, (methodRefJarCounts.get(r) ?? 0) + 1);
    } catch {
      unreadableJars++;
    }
  }
  for (const jar of [...modJars, ...pluginJars]) {
    try {
      const jarFamilies = new Set<string>();
      const want = new Set(BOUNDARY_FAMILIES.map((f) => f.id));
      const jarRefs = new Set<string>();
      scanJarBuffer(readFileSync(jar), true, true, 0, jarFamilies, want, jarRefs);
      for (const fam of jarFamilies) familyCounts.set(fam, (familyCounts.get(fam) ?? 0) + 1);
      for (const r of jarRefs) methodRefJarCounts.set(r, (methodRefJarCounts.get(r) ?? 0) + 1);
    } catch {
      unreadableJars++;
    }
  }

  let loader: LoaderKind = "unknown";
  const moddedEntries = [...loaderVotes.entries()]
    .filter(([k]) => k !== "vanilla")
    .sort((a, b) => b[1] - a[1]);
  if (moddedEntries.length > 0) loader = moddedEntries[0][0];
  else if (loaderVotes.has("vanilla")) loader = "vanilla";

  if (!loaderDetail) {
    loaderDetail = loader === "vanilla" ? `vanilla ${mcVersion}` : `${loader} ${mcVersion}`;
  }

  return {
    loader,
    loaderDetail,
    mcVersion,
    mainClass,
    launchArtifact,
    topJars: topJars.length,
    modJars: modJars.length,
    pluginJars: pluginJars.length,
    nestedJars,
    classes,
    mixinConfigs,
    accessWideners,
    accessTransformers,
    coremods,
    unreadableJars,
    families: Object.fromEntries([...familyCounts.entries()].sort((a, b) => b[1] - a[1] || a[0].localeCompare(b[0]))),
    externalMethodRefCount: methodRefJarCounts.size,
    methodRefJarCounts: Object.fromEntries(
      [...methodRefJarCounts.entries()].sort((a, b) => b[1] - a[1] || a[0].localeCompare(b[0])),
    ),
    elapsedMs: Math.round(performance.now() - started),
  };
}

// ---------------------------------------------------------------------------
// Auto-discovery of real local packs under ~/.mmt/packs, ~/.mmt/game, ~/.mmt/mc-hyper/worlds
// ---------------------------------------------------------------------------

export function discoverKnownPacks(opts: { allLoaders?: boolean; scanRoots?: string[]; mmtHome?: string } = {}): PackTarget[] {
  const mmtHome = opts.mmtHome ?? join(homedir(), ".mmt");
  const found: PackTarget[] = [];
  const seen = new Set<string>();
  const add = (label: string, path: string, clientDir?: string) => {
    const abs = resolve(path);
    if (!existsSync(abs) || seen.has(abs)) return;
    seen.add(abs);
    found.push({ label, path: abs, clientDir: clientDir && existsSync(clientDir) ? resolve(clientDir) : undefined });
  };

  const vanillaClient1211 = join(mmtHome, "game", "1.21.1");

  // 1. Vanilla 1.21.1 game dir (has both server.jar and client.jar)
  if (existsSync(join(vanillaClient1211, "server.jar")) || existsSync(join(vanillaClient1211, "client.jar"))) {
    add("vanilla-1.21.1", vanillaClient1211, vanillaClient1211);
  } else if (existsSync(join(mmtHome, "packs", "minecraft", "1.21.1"))) {
    add("vanilla-1.21.1", join(mmtHome, "packs", "minecraft", "1.21.1"));
  }

  // 2. ATM10 NeoForge pack (real 468-mod pack)
  const atm10Server = join(mmtHome, "packs", "atm10-8.7", "server");
  if (existsSync(atm10Server)) {
    add("atm10-8.7-neoforge", atm10Server, vanillaClient1211);
  }

  // 3. Real MC Hyper worlds/packs (e.g. Forge 1.20.1 modded server packs)
  const hyperWorlds = join(mmtHome, "mc-hyper", "worlds");
  if (existsSync(hyperWorlds)) {
    for (const name of readdirSync(hyperWorlds).sort()) {
      const dir = join(hyperWorlds, name);
      try {
        if (!statSync(dir).isDirectory()) continue;
        if (existsSync(join(dir, "mods")) || existsSync(join(dir, "plugins")) || existsSync(join(dir, "run.sh"))) {
          add(name, dir);
        }
      } catch {
        // ignore
      }
    }
  }

  // 4. Representative loader installations in ~/.mmt/packs/loaders/
  const loadersDir = join(mmtHome, "packs", "loaders");
  if (existsSync(loadersDir)) {
    const entries = readdirSync(loadersDir)
      .filter((name) => {
        try {
          return statSync(join(loadersDir, name)).isDirectory();
        } catch {
          return false;
        }
      })
      .sort();
    const hasInstallPayload = (name: string) => {
      const p = join(loadersDir, name);
      return (
        existsSync(join(p, "libraries")) ||
        existsSync(join(p, "server.jar")) ||
        existsSync(join(p, "fabric-server-launch.jar")) ||
        existsSync(join(p, "quilt-server-launch.jar"))
      );
    };
    const pickBest = (prefix: string, preferred: RegExp) => {
      const matching = entries.filter(
        (e) => e.startsWith(prefix) && !e.includes("-client") && !e.includes("-first-") && hasInstallPayload(e),
      );
      if (opts.allLoaders) return matching;
      const hit = [...matching].reverse().find((e) => preferred.test(e)) ?? matching[matching.length - 1];
      return hit ? [hit] : [];
    };
    for (const d of pickBest("neoforge-", /1\.21\.1(?:-|$)/)) add(d, join(loadersDir, d), vanillaClient1211);
    for (const d of pickBest("forge-", /1\.20\.1(?:-|$)/)) add(d, join(loadersDir, d));
    for (const d of pickBest("fabric-", /1\.21\.1(?:-|$)/)) add(d, join(loadersDir, d), vanillaClient1211);
    for (const d of pickBest("quilt-", /1\.21\.1(?:-|$)/)) add(d, join(loadersDir, d), vanillaClient1211);
  }

  // 5. Optional scan roots (e.g., Paper/Spigot/custom modpacks)
  for (const root of opts.scanRoots ?? []) {
    if (!existsSync(root) || !statSync(root).isDirectory()) continue;
    const visit = (dir: string, depth: number) => {
      const entries = readdirSync(dir);
      const hasPackSignal = entries.some(
        (e) =>
          e === "mods" ||
          e === "plugins" ||
          /^paper.*\.jar$/i.test(e) ||
          /^spigot.*\.jar$/i.test(e) ||
          e === "fabric-server-launch.jar" ||
          e === "server.jar",
      );
      if (hasPackSignal) {
        add(smartPackLabel(dir), dir);
        return;
      }
      if (depth >= 2) return;
      for (const e of entries.sort()) {
        const child = join(dir, e);
        try {
          if (statSync(child).isDirectory()) visit(child, depth + 1);
        } catch {
          // ignore
        }
      }
    };
    visit(root, 0);
  }

  return found;
}

// ---------------------------------------------------------------------------
// Runtime output parsers (pure, unit-tested)
// ---------------------------------------------------------------------------

export function parseBloodJvmOutput(stdout: string, stderr: string, exitCode: number, binary: string): BloodServerProbeResult {
  const combined = `${stdout}\n${stderr}`;
  const discover = /PACK_DISCOVER\s+dir=.*\|\s*loader=([^\s|]+)\s*\|\s*main=([^\s|]*)/.exec(combined);
  const index = /PACK_INDEX\s+archives=(\d+)\s+classes=(\d+)/.exec(combined);
  const progress = /PACK_PROGRESS\s+classes_loaded=(\d+)[^\n]*clinits=(\d+)\s+ops=(\d+)\s+native=(\d+)[^\n]*exec=([0-9.]+)\s*ms/.exec(combined);
  const ok = /PACK_RESULT\s+OK/.test(combined);
  const blocker = /PACK_BLOCKER\s+(.+)/.exec(combined)?.[1]?.trim() ?? null;
  const stackTop = /^\s+at\s+(.+)$/m.exec(combined)?.[1]?.trim() ?? null;

  let status: BloodServerProbeResult["status"] = "error";
  if (ok && exitCode === 0) status = "ok";
  else if (blocker && /StepLimitExceeded/i.test(blocker)) status = "step-limit";
  else if (blocker || /PACK_FAIL:/i.test(combined)) status = "blocked";

  const failLine = /PACK_FAIL:\s*(.+)/.exec(combined)?.[1]?.trim() ?? null;

  return {
    status,
    binary,
    discoveredLoader: discover?.[1] ?? null,
    mainClass: discover?.[2] || null,
    archivesIndexed: Number(index?.[1] ?? 0),
    classesIndexed: Number(index?.[2] ?? 0),
    classesLoaded: Number(progress?.[1] ?? 0),
    clinits: Number(progress?.[2] ?? 0),
    ops: Number(progress?.[3] ?? 0),
    nativeCalls: Number(progress?.[4] ?? 0),
    execMs: Number(progress?.[5] ?? 0),
    blocker: blocker ?? failLine,
    stackTop,
  };
}

export function parseBloodClientOutput(
  stdout: string,
  stderr: string,
  exitCode: number,
  binary: string,
  clientDir: string,
  boundaryVerifyOk: boolean | null,
): BloodClientProbeResult {
  const combined = `${stdout}\n${stderr}`;
  const idx = /CLASSPATH_INDEXED\s+archives=(\d+)\s+classes=(\d+)/.exec(combined);
  const probe = /PROBE_RESULT:\s*(.+)/.exec(combined)?.[1]?.trim() ?? null;
  const stats = /EXEC_STATS\s+ops=(\d+)\s+loaded_classes=(\d+)\s+clinits=(\d+)[^\n]*boundary_handled=(\d+)\s+boundary_unhandled=(\d+)[^\n]*exec_ms=([0-9.]+)/.exec(combined);
  const unhandled = /FIRST_UNHANDLED_BOUNDARY:\s*(\S+)(?:\s+\(caller=([^)]+)\))?/.exec(combined);

  let status: BloodClientProbeResult["status"] = "error";
  if (probe === "COMPLETED" && exitCode === 0) status = "ok";
  else if (probe && /StepLimitExceeded/i.test(probe)) status = "step-limit";
  else if (probe) status = "blocked";

  return {
    status,
    binary,
    clientDir,
    boundaryVerifyOk,
    archivesIndexed: Number(idx?.[1] ?? 0),
    classesIndexed: Number(idx?.[2] ?? 0),
    classesLoaded: Number(stats?.[2] ?? 0),
    clinits: Number(stats?.[3] ?? 0),
    ops: Number(stats?.[1] ?? 0),
    boundaryHandled: Number(stats?.[4] ?? 0),
    boundaryUnhandled: Number(stats?.[5] ?? 0),
    execMs: Number(stats?.[6] ?? 0),
    blocker: probe && probe !== "COMPLETED" ? probe : null,
    firstUnhandledBoundary: unhandled?.[1] ?? null,
    caller: unhandled?.[2] ?? null,
  };
}

// ---------------------------------------------------------------------------
// Blocker & symbol classification -> 8 disjoint subsystem lanes
// ---------------------------------------------------------------------------

export function classifyBlocker(blocker: string): { id: string; subsystem: SubsystemId; ownerModule: string } {
  const norm = blocker.trim();
  const symMatch = /^(?:NativeBoundaryMissing|NativeMethodNotImplemented|ClassNotFound|MethodNotFound|FieldNotFound|UnsupportedInvokeDynamic)\((.+)\)$/.exec(norm);
  const core = (symMatch ? symMatch[1].split(/\s+\|\s+/)[0] : norm).trim();

  let subsystem: SubsystemId = "mc-bootstrap-net-world";
  if (/java\/lang\/(?:Thread|ref\/|ClassLoader|Module)|java\/lang\/Runtime(?:\.|\\$|$)|java\/util\/concurrent\//i.test(core)) {
    subsystem = "jdk-threads-classloading";
  } else if (/java\/nio\/|java\/io\/|java\/net\/|sun\/nio\//i.test(core)) {
    subsystem = "jdk-nio-io-net";
  } else if (/java\/lang\/(reflect|invoke)|sun\/misc\/Unsafe|jdk\/internal\/misc\/Unsafe/i.test(core)) {
    subsystem = "jdk-reflect-unsafe-invoke";
  } else if (/^(?:java\/lang\/|java\/util\/|java\/text\/|java\/time\/|java\/math\/|jdk\/internal\/|javax\/)/i.test(core)) {
    subsystem = "jdk-core-lang";
  } else if (/org\/lwjgl\/|net\/minecraft\/client\/|com\/mojang\/blaze3d\//i.test(core)) {
    subsystem = "client-lwjgl-window-render";
  } else if (/net\/neoforged\/|cpw\/mods\/|net\/minecraftforge\/|net\/fabricmc\/|org\/quiltmc\/|org\/bukkit\/|io\/papermc\/|org\/spigotmc\//i.test(core)) {
    subsystem = "loader-bootstrap-apis";
  } else if (/org\/spongepowered\/asm|mixinextras|org\/objectweb\/asm/i.test(core)) {
    subsystem = "mixin-weaver-asm";
  }
  return { id: core, subsystem, ownerModule: SUBSYSTEM_OWNERS[subsystem] };
}

// ---------------------------------------------------------------------------
// Live probe runners (Java reference + blood-jvm + blood-client-runtime)
// ---------------------------------------------------------------------------

function detectJavaVersion(): string | null {
  const javaExe = process.env.MCHYPER_JDK
    ? join(process.env.MCHYPER_JDK, "bin", process.platform === "win32" ? "java.exe" : "java")
    : "java";
  const p = Bun.spawnSync([javaExe, "--version"], { stdout: "pipe", stderr: "pipe", windowsHide: true });
  if (!p.success) return null;
  return p.stdout.toString().trim().split(/\r?\n/)[0] ?? null;
}

function runJavaRefCheck(pack: PackTarget, scan: PackStaticScan, javaVersion: string | null, withJava: boolean): JavaRefResult {
  if (!javaVersion) {
    return { status: "no-java", javaVersion: null, mainClass: scan.mainClass, protocolVersion: null, detail: "java not found on PATH" };
  }
  let protocolVersion: number | null = null;
  const vjPath = join(pack.path, "version.json");
  if (existsSync(vjPath)) {
    try {
      const vj = JSON.parse(readFileSync(vjPath, "utf8")) as { protocol_version?: number };
      if (typeof vj.protocol_version === "number") protocolVersion = vj.protocol_version;
    } catch {
      // ignore
    }
  }
  if (!scan.mainClass && !scan.launchArtifact) {
    return { status: "missing-entry", javaVersion, mainClass: null, protocolVersion, detail: "no launch jar or args-file main class discovered" };
  }
  if (withJava && scan.launchArtifact && scan.launchArtifact.endsWith(".jar") && scan.mainClass) {
    const javapExe = process.env.MCHYPER_JDK
      ? join(process.env.MCHYPER_JDK, "bin", process.platform === "win32" ? "javap.exe" : "javap")
      : "javap";
    const p = Bun.spawnSync([javapExe, "-cp", scan.launchArtifact, scan.mainClass], {
      stdout: "pipe",
      stderr: "pipe",
      windowsHide: true,
      timeout: 15_000,
    });
    if (!p.success) {
      return {
        status: "missing-entry",
        javaVersion,
        mainClass: scan.mainClass,
        protocolVersion,
        detail: `javap could not resolve ${scan.mainClass} in ${basename(scan.launchArtifact)}`,
      };
    }
    return { status: "ok", javaVersion, mainClass: scan.mainClass, protocolVersion, detail: `verified ${scan.mainClass} via javap` };
  }
  return {
    status: "ok",
    javaVersion,
    mainClass: scan.mainClass,
    protocolVersion,
    detail: scan.launchArtifact ? `launch=${basename(scan.launchArtifact)}` : `main=${scan.mainClass}`,
  };
}

function runBloodServerProbe(pack: PackTarget, targets: BloodTargets, maxSteps: number, noExec: boolean): BloodServerProbeResult {
  const empty: BloodServerProbeResult = {
    status: noExec ? "skipped" : "unavailable",
    binary: targets.bloodJvmBin,
    discoveredLoader: null,
    mainClass: null,
    archivesIndexed: 0,
    classesIndexed: 0,
    classesLoaded: 0,
    clinits: 0,
    ops: 0,
    nativeCalls: 0,
    execMs: 0,
    blocker: null,
    stackTop: null,
  };
  if (noExec || !targets.bloodJvmBin) return empty;
  const cmd = [
    targets.bloodJvmBin,
    "run-pack",
    "--pack",
    pack.path,
    "--no-weave",
    "--max-steps",
    String(maxSteps),
    ...(targets.jmodsDir ? ["--jmods", targets.jmodsDir] : []),
  ];
  const p = Bun.spawnSync(cmd, { stdout: "pipe", stderr: "pipe", windowsHide: true, timeout: 60_000 });
  return parseBloodJvmOutput(p.stdout.toString(), p.stderr.toString(), p.exitCode ?? 1, targets.bloodJvmBin);
}

function runBloodClientProbe(
  pack: PackTarget,
  scan: PackStaticScan,
  targets: BloodTargets,
  explicitClientDir: string | undefined,
  maxSteps: number,
  noExec: boolean,
  boundaryVerifyOk: boolean | null,
): BloodClientProbeResult {
  const clientDir =
    explicitClientDir ??
    pack.clientDir ??
    (existsSync(join(pack.path, "client.jar")) ? pack.path : undefined) ??
    (scan.mcVersion !== "unknown" && existsSync(join(homedir(), ".mmt", "game", scan.mcVersion, "client.jar"))
      ? join(homedir(), ".mmt", "game", scan.mcVersion)
      : undefined);

  if (noExec || !targets.bloodClientRuntimeBin || !clientDir) {
    return {
      status: noExec ? "skipped" : "unavailable",
      binary: targets.bloodClientRuntimeBin,
      clientDir: clientDir ?? null,
      boundaryVerifyOk,
      archivesIndexed: 0,
      classesIndexed: 0,
      classesLoaded: 0,
      clinits: 0,
      ops: 0,
      boundaryHandled: 0,
      boundaryUnhandled: 0,
      execMs: 0,
      blocker: null,
      firstUnhandledBoundary: null,
      caller: null,
    };
  }
  const args = [
    targets.bloodClientRuntimeBin,
    "probe",
    "--client-dir",
    clientDir,
    ...(pack.path !== clientDir && existsSync(join(pack.path, "mods")) ? ["--pack", pack.path] : []),
    ...(targets.jmodsDir ? ["--jmods", targets.jmodsDir] : []),
    "--max-steps",
    String(maxSteps),
  ];
  const p = Bun.spawnSync(args, { stdout: "pipe", stderr: "pipe", windowsHide: true, timeout: 60_000 });
  return parseBloodClientOutput(
    p.stdout.toString(),
    p.stderr.toString(),
    p.exitCode ?? 1,
    targets.bloodClientRuntimeBin,
    clientDir,
    boundaryVerifyOk,
  );
}

// ---------------------------------------------------------------------------
// Ranked Gap Matrix & 6-8 Parallelizable Subsystem Batches (pure, unit-tested)
// ---------------------------------------------------------------------------

export function buildGapMatrixAndBatches(rows: PackCompatRow[]): {
  rankedGaps: RankedGap[];
  parallelBatches: SubsystemBatch[];
} {
  type GapAcc = {
    id: string;
    kind: RankedGap["kind"];
    subsystem: SubsystemId;
    ownerModule: string;
    packs: Set<string>;
    mods: number;
    calls: number;
    sample: string;
  };

  const liveMap = new Map<string, GapAcc>();
  const hotspotMissingMap = new Map<string, GapAcc>();
  const staticMissingMap = new Map<string, GapAcc>();
  const staticSurfaceMap = new Map<string, GapAcc>();
  const familyIndex = new Map(BOUNDARY_FAMILIES.map((f) => [f.id, f]));

  for (const row of rows) {
    const packMods = row.scan.modJars + row.scan.pluginJars;
    const liveBlockers = [
      row.bloodServer.blocker,
      row.bloodClient.firstUnhandledBoundary ?? row.bloodClient.blocker,
    ].filter((b): b is string => !!b);

    for (const blocker of liveBlockers) {
      const cls = classifyBlocker(blocker);
      const cur = liveMap.get(cls.id) ?? {
        id: cls.id,
        kind: "live-blocker",
        subsystem: cls.subsystem,
        ownerModule: cls.ownerModule,
        packs: new Set<string>(),
        mods: 0,
        calls: 0,
        sample: blocker,
      };
      if (!cur.packs.has(row.label)) {
        cur.packs.add(row.label);
        cur.mods += packMods;
      }
      cur.calls++;
      liveMap.set(cls.id, cur);
    }

    if (row.hotspotCoverage && row.hotspotTrace.status === "ok") {
      const missingSet = new Set(row.hotspotCoverage.missingCombined);
      for (const call of row.hotspotTrace.orderedCalls) {
        if (!missingSet.has(call.key)) continue;
        const cls = classifyBlocker(call.key);
        const cur = hotspotMissingMap.get(call.key) ?? {
          id: call.key,
          kind: "hotspot-missing",
          subsystem: cls.subsystem,
          ownerModule: cls.ownerModule,
          packs: new Set<string>(),
          mods: 0,
          calls: 0,
          sample: `${call.key}${call.descriptor} (seq=${call.firstSeq})`,
        };
        if (!cur.packs.has(row.label)) {
          cur.packs.add(row.label);
          cur.mods += packMods;
        }
        cur.calls += call.count;
        hotspotMissingMap.set(call.key, cur);
      }
    }

    for (const miss of row.staticCoverage.missingCombined) {
      const cls = classifyBlocker(miss);
      const jarCount = row.scan.methodRefJarCounts[miss] ?? 1;
      const cur = staticMissingMap.get(miss) ?? {
        id: miss,
        kind: "static-missing",
        subsystem: cls.subsystem,
        ownerModule: cls.ownerModule,
        packs: new Set<string>(),
        mods: 0,
        calls: 0,
        sample: miss,
      };
      cur.packs.add(row.label);
      cur.mods += jarCount;
      staticMissingMap.set(miss, cur);
    }

    for (const [famId, modCount] of Object.entries(row.scan.families)) {
      const def = familyIndex.get(famId);
      if (!def || modCount <= 0) continue;
      const cur = staticSurfaceMap.get(famId) ?? {
        id: `surface:${famId}`,
        kind: "static-surface",
        subsystem: def.subsystem,
        ownerModule: def.ownerModule,
        packs: new Set<string>(),
        mods: 0,
        calls: 0,
        sample: `${famId} (${def.patterns[0]})`,
      };
      cur.packs.add(row.label);
      cur.mods += modCount;
      staticSurfaceMap.set(famId, cur);
    }
  }

  const kindOrder: Record<RankedGap["kind"], number> = {
    "live-blocker": 0,
    "hotspot-missing": 1,
    "static-missing": 2,
    "static-surface": 3,
  };

  const sortAcc = (items: GapAcc[]) =>
    items.sort(
      (a, b) =>
        kindOrder[a.kind] - kindOrder[b.kind] ||
        b.packs.size - a.packs.size ||
        b.mods - a.mods ||
        b.calls - a.calls ||
        a.id.localeCompare(b.id),
    );

  // Keep top ranked items compact and actionable (all live blockers, top 40 hotspot missing, top 40 static missing, all surfaces).
  const selectedAcc = [
    ...sortAcc([...liveMap.values()]),
    ...sortAcc([...hotspotMissingMap.values()]).slice(0, 40),
    ...sortAcc([...staticMissingMap.values()]).slice(0, 40),
    ...sortAcc([...staticSurfaceMap.values()]),
  ];

  const rankedGaps: RankedGap[] = selectedAcc.map((g, i) => ({
    rank: i + 1,
    id: g.id,
    kind: g.kind,
    subsystem: g.subsystem,
    ownerModule: g.ownerModule,
    packsBlocked: g.packs.size,
    packsAffected: [...g.packs].sort(),
    modsImpacted: g.mods,
    callsObserved: g.calls,
    sample: g.sample,
  }));

  // Group into <= 8 disjoint parallelizable subsystem batches (one lane per SubsystemId).
  const bySub = new Map<
    SubsystemId,
    {
      subsystem: SubsystemId;
      ownerModule: string;
      packs: Set<string>;
      liveBlockers: Set<string>;
      hotspotMissing: GapAcc[];
      staticMissing: GapAcc[];
      impactScore: number;
    }
  >();

  const ensureSub = (sub: SubsystemId) => {
    let cur = bySub.get(sub);
    if (!cur) {
      cur = {
        subsystem: sub,
        ownerModule: SUBSYSTEM_OWNERS[sub],
        packs: new Set<string>(),
        liveBlockers: new Set<string>(),
        hotspotMissing: [],
        staticMissing: [],
        impactScore: 0,
      };
      bySub.set(sub, cur);
    }
    return cur;
  };

  for (const g of liveMap.values()) {
    const s = ensureSub(g.subsystem);
    for (const p of g.packs) s.packs.add(p);
    s.liveBlockers.add(g.id);
    s.impactScore += 10000 + g.packs.size * 1000 + g.mods;
  }
  for (const g of hotspotMissingMap.values()) {
    const s = ensureSub(g.subsystem);
    for (const p of g.packs) s.packs.add(p);
    s.hotspotMissing.push(g);
    s.impactScore += 500 + g.packs.size * 100;
  }
  for (const g of staticMissingMap.values()) {
    const s = ensureSub(g.subsystem);
    for (const p of g.packs) s.packs.add(p);
    s.staticMissing.push(g);
    s.impactScore += g.mods;
  }
  for (const g of staticSurfaceMap.values()) {
    const s = ensureSub(g.subsystem);
    for (const p of g.packs) s.packs.add(p);
    s.impactScore += g.mods;
  }

  const orderedSubsystems = [...bySub.values()].sort(
    (a, b) =>
      Number(b.liveBlockers.size > 0) - Number(a.liveBlockers.size > 0) ||
      Number(b.hotspotMissing.length > 0) - Number(a.hotspotMissing.length > 0) ||
      b.packs.size - a.packs.size ||
      b.impactScore - a.impactScore ||
      a.subsystem.localeCompare(b.subsystem),
  );

  const parallelBatches: SubsystemBatch[] = orderedSubsystems.map((s, idx) => ({
    batch: idx + 1,
    subsystem: s.subsystem,
    ownerModule: s.ownerModule,
    priority:
      s.liveBlockers.size > 0 || s.hotspotMissing.length > 0
        ? "P0"
        : s.packs.size >= 2 || s.staticMissing.length >= 10
          ? "P1"
          : "P2",
    packsUnblocked: [...s.packs].sort(),
    liveBlockers: [...s.liveBlockers].sort(),
    hotspotMissingTop: sortAcc([...s.hotspotMissing]).slice(0, 6).map((x) => x.id),
    staticMissingTop: sortAcc([...s.staticMissing]).slice(0, 6).map((x) => `${x.id}(${x.mods}j)`),
    staticMissingTotal: s.staticMissing.length,
    canRunInParallel: true,
  }));

  return { rankedGaps, parallelBatches };
}

// ---------------------------------------------------------------------------
// Formatting
// ---------------------------------------------------------------------------

function fmtTable(headers: string[], rows: string[][]): string {
  const widths = headers.map((h, i) => Math.max(h.length, ...rows.map((r) => (r[i] ?? "").length)));
  const line = (cells: string[]) => cells.map((c, i) => (c ?? "").padEnd(widths[i])).join("  ");
  return [line(headers), widths.map((w) => "-".repeat(w)).join("  "), ...rows.map(line)].join("\n");
}

function pct(num: number, den: number): string {
  if (den <= 0) return "-";
  return `${((100 * num) / den).toFixed(1)}%`;
}

function shortBlocker(s: string | null, max = 52): string {
  if (!s) return "-";
  return s.length <= max ? s : s.slice(0, max - 3) + "...";
}

export function formatReport(report: BloodCompatReport): string {
  const lines: string[] = [];
  lines.push("MMT Blood Compatibility Oracle (Stock Java / HotSpot vs Blood Server + Blood Client)");
  lines.push(
    `  Blood impl scanned: blood-jvm(${report.bloodImpl.serverOwners} owners, ${report.bloodImpl.serverMethods} methods) | blood-client-runtime(${report.bloodImpl.clientOwners} owners, ${report.bloodImpl.clientMethods} methods)`,
  );
  lines.push(
    `  Live targets: blood-jvm=${report.targets.bloodJvmBin ?? "unavailable"} | blood-client-runtime=${report.targets.bloodClientRuntimeBin ?? "unavailable"} | java=${report.targets.javaVersion ?? "unavailable"} | jmods=${report.targets.jmodsDir ? "found" : "none"}`,
  );
  lines.push("");

  const packRows = report.packs.map((p) => {
    const hs =
      p.hotspotTrace.status === "ok" && p.hotspotCoverage
        ? `${p.hotspotTrace.uniqueBoundaryCalls}hit(${pct(p.hotspotCoverage.combinedMethodCovered, p.hotspotCoverage.totalRefs)})`
        : p.hotspotTrace.status;
    return [
      p.label,
      p.scan.loader,
      p.scan.mcVersion,
      String(p.scan.topJars + p.scan.modJars + p.scan.pluginJars),
      String(p.scan.mixinConfigs),
      pct(p.staticCoverage.combinedMethodCovered, p.staticCoverage.totalRefs),
      hs,
      p.bloodServer.status === "blocked" || p.bloodServer.status === "ok"
        ? `${p.bloodServer.status}(${p.bloodServer.ops}ops)`
        : p.bloodServer.status,
      p.bloodClient.status === "blocked" || p.bloodClient.status === "ok"
        ? `${p.bloodClient.status}(${p.bloodClient.ops}ops)`
        : p.bloodClient.status,
      shortBlocker(p.firstBlocker),
    ];
  });
  lines.push("Pack Compatibility & Blood Coverage Matrix:");
  lines.push(
    fmtTable(
      ["Pack", "Loader", "MC", "JARs", "Mixins", "StaticCov", "HotSpotTrace", "BloodServer", "BloodClient", "FirstBlocker"],
      packRows,
    ),
  );

  if (report.rankedGaps.length > 0) {
    lines.push("");
    lines.push("Ranked Gap Matrix (top 20):");
    const gapRows = report.rankedGaps.slice(0, 20).map((g) => [
      String(g.rank),
      g.kind,
      g.subsystem,
      String(g.packsBlocked),
      String(g.modsImpacted),
      shortBlocker(g.id, 58),
    ]);
    lines.push(fmtTable(["#", "Kind", "Subsystem", "Packs", "JARs", "Gap"], gapRows));
  }

  if (report.parallelBatches.length > 0) {
    lines.push("");
    lines.push(`Parallelizable Subsystem Batches (${report.parallelBatches.length} disjoint lanes):`);
    for (const b of report.parallelBatches) {
      const parts: string[] = [];
      if (b.liveBlockers.length) parts.push(`LIVE=[${b.liveBlockers.slice(0, 3).join(", ")}]`);
      if (b.hotspotMissingTop.length) parts.push(`HOTSPOT_MISSING=[${b.hotspotMissingTop.slice(0, 4).join(", ")}]`);
      if (b.staticMissingTop.length) parts.push(`TOP_STATIC(${b.staticMissingTotal})=[${b.staticMissingTop.slice(0, 4).join(", ")}]`);
      lines.push(
        `  [Batch ${b.batch} | ${b.priority}] ${b.subsystem} -> ${b.ownerModule} | packs=[${b.packsUnblocked.join(", ")}] | ${parts.join(" | ")}`,
      );
    }
  }
  return lines.join("\n");
}

// ---------------------------------------------------------------------------
// Main orchestration
// ---------------------------------------------------------------------------

export async function runBloodCompat(opts: BloodCompatOpts): Promise<BloodCompatReport> {
  const targets = bloodTargets({
    serverBin: opts.serverBin,
    clientBin: opts.clientBin,
    jmodsDir: opts.jmodsDir,
  });
  const javaVersion = detectJavaVersion();
  const knowledge = loadPackLoaderKnowledge(workspace.mmt);
  const mmtContracts = contracts(workspace.mmt);

  const serverSrcDir = opts.bloodJvmSrc ?? (existsSync(targets.bloodJvmDir) ? targets.bloodJvmDir : null);
  const clientSrcDir =
    opts.bloodClientSrc ??
    (existsSync(targets.bloodClientRuntimeDir)
      ? targets.bloodClientRuntimeDir
      : targets.bloodClientRuntimeBin && existsSync(join(dirname(targets.bloodClientRuntimeBin), "..", "jdk_boundary.blood"))
        ? resolve(dirname(targets.bloodClientRuntimeBin), "..")
        : null);

  const serverImpl: BloodSymbolIndex = extractBloodRuntimeSymbols(serverSrcDir, "blood-jvm");
  const clientImpl: BloodSymbolIndex = extractBloodRuntimeSymbols(clientSrcDir, "blood-client-runtime");

  const packTargets = [
    ...opts.packs,
    ...(opts.allKnown || opts.scanRoots.length > 0
      ? discoverKnownPacks({ allLoaders: opts.allLoaders, scanRoots: opts.scanRoots })
      : []),
  ];
  const deduped = [...new Map(packTargets.map((p) => [p.path, p])).values()];
  if (deduped.length === 0) {
    throw new Error(`No packs supplied or discovered. Pass --packs <dir>, --pack <label=dir>, or --all-known.\n${USAGE}`);
  }

  let boundaryVerifyOk: boolean | null = null;
  if (!opts.noExec && opts.target !== "server" && targets.bloodClientRuntimeBin) {
    const v = Bun.spawnSync([targets.bloodClientRuntimeBin, "verify-boundary"], {
      stdout: "pipe",
      stderr: "pipe",
      windowsHide: true,
      timeout: 15_000,
    });
    boundaryVerifyOk = v.success && /BOUNDARY_VERIFY/.test(v.stdout.toString());
  }

  const rows: PackCompatRow[] = [];
  for (const pack of deduped) {
    const scan = scanPackDirectory(pack.path, knowledge);
    const staticCoverage = diffSymbolsAgainstBlood(Object.keys(scan.methodRefJarCounts), serverImpl, clientImpl);
    const javaRef = runJavaRefCheck(pack, scan, javaVersion, opts.withJava);

    const hotspotTrace: HotSpotTraceResult =
      opts.hotspotTrace && !opts.noExec
        ? await runHotSpotBootTrace(pack.path, {
            launchArtifact: scan.launchArtifact,
            loader: scan.loader,
            isClient: opts.target === "client",
            traceSeconds: opts.traceSeconds,
            mmtRoot: workspace.mmt,
          })
        : { status: "skipped", command: [], durationMs: 0, classesLoaded: 0, uniqueBoundaryCalls: 0, orderedCalls: [], error: null };

    const hotspotCoverage =
      hotspotTrace.status === "ok"
        ? diffSymbolsAgainstBlood(
            hotspotTrace.orderedCalls.map((c) => c.key),
            serverImpl,
            clientImpl,
          )
        : null;

    const bloodServer =
      opts.target === "client"
        ? {
            status: "skipped" as const,
            binary: targets.bloodJvmBin,
            discoveredLoader: null,
            mainClass: null,
            archivesIndexed: 0,
            classesIndexed: 0,
            classesLoaded: 0,
            clinits: 0,
            ops: 0,
            nativeCalls: 0,
            execMs: 0,
            blocker: null,
            stackTop: null,
          }
        : runBloodServerProbe(pack, targets, opts.maxSteps, opts.noExec);

    const bloodClient =
      opts.target === "server"
        ? {
            status: "skipped" as const,
            binary: targets.bloodClientRuntimeBin,
            clientDir: null,
            boundaryVerifyOk,
            archivesIndexed: 0,
            classesIndexed: 0,
            classesLoaded: 0,
            clinits: 0,
            ops: 0,
            boundaryHandled: 0,
            boundaryUnhandled: 0,
            execMs: 0,
            blocker: null,
            firstUnhandledBoundary: null,
            caller: null,
          }
        : runBloodClientProbe(pack, scan, targets, opts.clientDir, opts.maxSteps, opts.noExec, boundaryVerifyOk);

    const firstBlocker = bloodServer.blocker ?? bloodClient.firstUnhandledBoundary ?? bloodClient.blocker ?? null;
    const blockerSubsystem = firstBlocker ? classifyBlocker(firstBlocker).subsystem : null;

    rows.push({
      label: pack.label,
      path: pack.path,
      scan,
      staticCoverage,
      hotspotTrace,
      hotspotCoverage,
      javaRef,
      bloodServer,
      bloodClient,
      firstBlocker,
      blockerSubsystem,
    });
  }

  const { rankedGaps, parallelBatches } = buildGapMatrixAndBatches(rows);
  return {
    schema: "mmt-blood-compat-v2",
    generatedAt: new Date().toISOString(),
    mmtContracts,
    bloodImpl: {
      serverDir: serverImpl.rootDir,
      serverFiles: serverImpl.filesScanned.length,
      serverOwners: serverImpl.owners.size,
      serverMethods: serverImpl.methods.size,
      clientDir: clientImpl.rootDir,
      clientFiles: clientImpl.filesScanned.length,
      clientOwners: clientImpl.owners.size,
      clientMethods: clientImpl.methods.size,
    },
    targets: {
      serverRoot: targets.serverRoot,
      clientRoot: targets.clientRoot,
      bloodJvmBin: targets.bloodJvmBin,
      bloodClientRuntimeBin: targets.bloodClientRuntimeBin,
      jmodsDir: targets.jmodsDir,
      javaVersion,
    },
    packs: rows,
    rankedGaps,
    parallelBatches,
  };
}

if (import.meta.main) {
  let opts: BloodCompatOpts;
  try {
    opts = parseArgs(Bun.argv.slice(2));
  } catch (e) {
    console.error((e as Error).message);
    process.exit(2);
  }
  if (opts.help) {
    console.log(USAGE);
    process.exit(0);
  }
  const report = await runBloodCompat(opts);
  if (opts.out) {
    mkdirSync(dirname(opts.out), { recursive: true });
    writeFileSync(opts.out, JSON.stringify(report, null, 2) + "\n", "utf8");
  }
  if (opts.json) {
    console.log(JSON.stringify(report, null, 2));
  } else {
    console.log(formatReport(report));
  }
}
