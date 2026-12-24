/**
 * The real files of one Minecraft version, for oracles that read or run them: the official version manifest, client
 * jar, libraries and LWJGL natives (downloaded once, SHA-1 checked, into the mmt cache) and a JDK of the version's
 * own Java. Nothing here goes into Git.
 */
import { createHash } from "node:crypto";
import { existsSync, mkdirSync, readdirSync, readFileSync, renameSync, writeFileSync } from "node:fs";
import { homedir } from "node:os";
import { dirname, join } from "node:path";

const MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";

export interface McInputs {
  version: string;
  clientJar: string;
  /** Library jars in manifest order, without the natives jars. */
  libraries: string[];
  nativeJars: string[];
  javaMajor: number;
  javaHome: string;
  assetIndex: string;
  assetsDir: string;
  /** Mojang's official name map, for versions whose jar is obfuscated. */
  mappings: string | null;
}

export const cacheRoot = () => process.env.MMT_CACHE ?? join(homedir(), ".mmt");

const sha1 = (path: string) => createHash("sha1").update(readFileSync(path)).digest("hex");

async function fetched(url: string, path: string, digest?: string): Promise<string> {
  if (existsSync(path) && (!digest || sha1(path) === digest)) return path;
  const reply = await fetch(url);
  if (!reply.ok) throw new Error(`${reply.status} from ${url}`);
  const bytes = new Uint8Array(await reply.arrayBuffer());
  if (digest && createHash("sha1").update(bytes).digest("hex") !== digest) throw new Error(`SHA-1 mismatch for ${url}`);
  mkdirSync(dirname(path), { recursive: true });
  writeFileSync(path + ".part", bytes);
  renameSync(path + ".part", path);
  return path;
}

export function javaMajorOf(home: string): number {
  try {
    const m = readFileSync(join(home, "release"), "utf8").match(/^JAVA_VERSION="(\d+)/m);
    return m ? Number(m[1]) : 0;
  } catch {
    return 0;
  }
}

/** An installed JDK whose major version passes, the smallest that does; stock OpenJDK builds before compiler forks. */
export function findJdk(accept: (major: number) => boolean): string {
  const homes: string[] = [];
  for (const variable of ["MMT_JDK", "JAVA_HOME"]) if (process.env[variable]) homes.push(process.env[variable]!);
  const mise = join(homedir(), ".local", "share", "mise", "installs", "java");
  for (const root of [join(cacheRoot(), "jdks"), join(homedir(), ".jdks"), "/usr/lib/jvm", mise]) {
    if (!existsSync(root)) continue;
    for (const child of readdirSync(root).sort()) homes.push(join(root, child));
  }
  const usable = homes
    .filter((h) => existsSync(join(h, "bin", process.platform === "win32" ? "javac.exe" : "javac")))
    .map((h) => ({ h, major: javaMajorOf(h) }))
    .filter((j) => accept(j.major))
    .sort((a, b) => a.major - b.major || Number(/jvmci|graal/i.test(a.h)) - Number(/jvmci|graal/i.test(b.h)));
  if (!usable.length) throw new Error("no installed JDK of the needed version; install one or set MMT_JDK");
  return usable[0].h;
}

async function versionJson(version: string): Promise<any> {
  const path = join(cacheRoot(), "client", "versions", `${version}.json`);
  if (!existsSync(path)) {
    const list = (await (await fetch(MANIFEST)).json()) as { versions: { id: string; url: string; sha1: string }[] };
    const row = list.versions.find((v) => v.id === version);
    if (!row) throw new Error(`Mojang's manifest has no version ${version}`);
    await fetched(row.url, path, row.sha1);
  }
  return JSON.parse(readFileSync(path, "utf8"));
}

/** Mojang's library rules: the last matching rule decides; no rules means every system. */
export function allowedOn(rules: { action: string; os?: { name?: string } }[] | undefined, os: string): boolean {
  if (!rules) return true;
  let allowed = false;
  for (const rule of rules) if (!rule.os?.name || rule.os.name === os) allowed = rule.action === "allow";
  return allowed;
}

export async function mcInputs(version: string): Promise<McInputs> {
  const meta = await versionJson(version);
  const os = process.platform === "win32" ? "windows" : process.platform === "darwin" ? "osx" : "linux";
  const root = join(cacheRoot(), "client");
  const client = meta.downloads.client;
  const known = [join(root, "jars", `${version}-client.jar`), join(cacheRoot(), "mappings", `client-${version}.jar`)];
  const clientJar = await fetched(client.url, known.find((p) => existsSync(p) && sha1(p) === client.sha1) ?? known[0], client.sha1);

  const libraries: string[] = [];
  const nativeJars: string[] = [];
  for (const lib of meta.libraries) {
    if (!allowedOn(lib.rules, os)) continue;
    const classifier = lib.name.split(":")[3] as string | undefined;
    // Mojang lists other architectures' natives under the same operating system.
    if (classifier?.startsWith("natives-") && /arm64|aarch|arm32|x86$|riscv|ppc/.test(classifier)) continue;
    for (const artifact of [lib.downloads?.artifact, lib.downloads?.classifiers?.[lib.natives?.[os]]]) {
      if (!artifact) continue;
      const path = await fetched(artifact.url, join(root, "libraries", artifact.path), artifact.sha1);
      (/-natives-[^/]*\.jar$/.test(path) ? nativeJars : libraries).push(path);
    }
  }

  const javaMajor = meta.javaVersion?.majorVersion ?? 8;
  return {
    version,
    clientJar,
    libraries,
    nativeJars,
    javaMajor,
    javaHome: findJdk((m) => m === javaMajor),
    assetIndex: meta.assetIndex.id,
    assetsDir: join(root, "assets"),
    mappings: meta.downloads.client_mappings
      ? await fetched(meta.downloads.client_mappings.url, join(root, "mappings", `${version}.txt`), meta.downloads.client_mappings.sha1)
      : null,
  };
}

/** The obfuscated class and method names of `net.minecraft.client.Minecraft` entry points (identity when unobfuscated). */
export function minecraftMarkers(mappingsText: string | null): { init: string; loop: string } {
  if (!mappingsText) return { init: "net/minecraft/client/Minecraft.<init>", loop: "net/minecraft/client/Minecraft.runTick" };
  const lines = mappingsText.split("\n");
  const start = lines.findIndex((l) => l.startsWith("net.minecraft.client.Minecraft -> "));
  if (start < 0) throw new Error("mappings name no net.minecraft.client.Minecraft");
  const owner = lines[start].split(" -> ")[1].replace(/:$/, "").replaceAll(".", "/");
  let tick = "runTick";
  // A class's members are indented; "#" comment lines sit between them.
  for (let i = start + 1; i < lines.length && /^( |#)/.test(lines[i]); i++) {
    const m = lines[i].match(/ runTick\(boolean\) -> (\S+)$/);
    if (m) tick = m[1];
  }
  return { init: `${owner}.<init>`, loop: `${owner}.${tick}` };
}
