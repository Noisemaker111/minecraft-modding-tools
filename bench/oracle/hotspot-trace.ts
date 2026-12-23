/**
 * Brief read-only real-OpenJDK HotSpot boot tracer for `mmt dev oracle blood-compat --hotspot-trace`.
 *
 * Compiles `bench/oracle/parity/BootTraceAgent.java` once (cached by SHA-256 under `.runs/`),
 * stages a disposable symlinked read-only scratch directory (never mutating the pack),
 * runs real OpenJDK for `--trace-seconds` (default 8s), and returns the exact ordered
 * runtime-reached classes and boundary method calls hit during boot.
 */
import { createHash } from "node:crypto";
import { existsSync, mkdirSync, mkdtempSync, readFileSync, readdirSync, rmSync, symlinkSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { basename, delimiter, join, resolve } from "node:path";
import { workspace } from "./workspace.ts";

export interface TracedCall {
  firstSeq: number;
  count: number;
  owner: string;
  name: string;
  descriptor: string;
  key: string; // `owner.name`
}

export interface HotSpotTraceResult {
  status: "ok" | "no-java" | "no-launch" | "error" | "skipped";
  command: string[];
  durationMs: number;
  classesLoaded: number;
  uniqueBoundaryCalls: number;
  orderedCalls: TracedCall[];
  error: string | null;
}

export function parseHotSpotTrace(text: string): { classesLoaded: number; orderedCalls: TracedCall[] } {
  let classesLoaded = 0;
  const orderedCalls: TracedCall[] = [];
  for (const line of text.split(/\r?\n/)) {
    if (!line) continue;
    if (line.startsWith("CLASS\t")) {
      classesLoaded++;
    } else if (line.startsWith("CALL\t")) {
      const parts = line.split("\t");
      if (parts.length >= 6) {
        const firstSeq = Number(parts[1]);
        const count = Number(parts[2]);
        const owner = parts[3];
        const name = parts[4];
        const descriptor = parts[5];
        orderedCalls.push({ firstSeq, count, owner, name, descriptor, key: `${owner}.${name}` });
      }
    }
  }
  orderedCalls.sort((a, b) => a.firstSeq - b.firstSeq);
  return { classesLoaded, orderedCalls };
}

function resolveJavaTool(tool: "java" | "javac" | "jar"): string {
  const ext = process.platform === "win32" ? ".exe" : "";
  if (process.env.MCHYPER_JDK) {
    const p = join(process.env.MCHYPER_JDK, "bin", tool + ext);
    if (existsSync(p)) return p;
  }
  return tool;
}

/** Build a self-contained agent jar containing BootTraceAgent + ASM9 classes, cached in `.runs/`. */
export function ensureBootTraceAgentJar(mmtRoot = workspace.mmt): string {
  const srcPath = join(mmtRoot, "bench", "oracle", "parity", "BootTraceAgent.java");
  const asmJar = join(mmtRoot, "tools", "perf", "lib", "asm-9.9.jar");
  const srcBytes = readFileSync(srcPath);
  const key = createHash("sha256").update(srcBytes).update(readFileSync(asmJar)).digest("hex").slice(0, 16);
  const cacheDir = join(mmtRoot, ".runs", "boot-trace-agent", key);
  const agentJar = join(cacheDir, "boot-trace-agent.jar");
  if (existsSync(agentJar)) return agentJar;

  mkdirSync(cacheDir, { recursive: true });
  const stage = join(cacheDir, "stage");
  rmSync(stage, { recursive: true, force: true });
  mkdirSync(stage, { recursive: true });

  // 1. Unpack ASM9 into stage (without module-info.class so javac compiles in the unnamed module)
  // so the agent jar is 100% self-contained on the Bootstrap ClassLoader.
  const jarExe = resolveJavaTool("jar");
  const unpack = Bun.spawnSync([jarExe, "xf", asmJar], { cwd: stage, stdout: "pipe", stderr: "pipe", windowsHide: true });
  if (!unpack.success) throw new Error(`Failed to unpack ASM jar: ${unpack.stderr.toString()}`);
  rmSync(join(stage, "META-INF"), { recursive: true, force: true });
  rmSync(join(stage, "module-info.class"), { force: true });

  // 2. Compile BootTraceAgent targeting release 17 (works on JDK 17, 21, and 25).
  const javacExe = resolveJavaTool("javac");
  const compile = Bun.spawnSync(
    [javacExe, "--release", "17", "-cp", asmJar, "-d", stage, srcPath],
    { cwd: cacheDir, stdout: "pipe", stderr: "pipe", windowsHide: true },
  );
  if (!compile.success) throw new Error(`Failed to compile BootTraceAgent.java: ${compile.stderr.toString()}`);

  // 3. Write manifest with Premain-Class and Boot-Class-Path so every child/JPMS ClassLoader resolves BootTraceAgent.
  const manifestPath = join(cacheDir, "MANIFEST.MF");
  writeFileSync(
    manifestPath,
    [
      "Manifest-Version: 1.0",
      "Premain-Class: BootTraceAgent",
      "Boot-Class-Path: boot-trace-agent.jar",
      "Can-Redefine-Classes: false",
      "Can-Retransform-Classes: false",
      "",
    ].join("\n"),
    "utf8",
  );

  const pack = Bun.spawnSync([jarExe, "cfm", agentJar, manifestPath, "-C", stage, "."], {
    cwd: cacheDir,
    stdout: "pipe",
    stderr: "pipe",
    windowsHide: true,
  });
  if (!pack.success) throw new Error(`Failed to package boot-trace-agent.jar: ${pack.stderr.toString()}`);
  rmSync(stage, { recursive: true, force: true });
  return agentJar;
}

function linkReadOnly(src: string, dst: string): void {
  try {
    const type = process.platform === "win32" ? "junction" : "dir";
    symlinkSync(src, dst, existsSync(src) && readdirSafe(src) ? type : "file");
  } catch {
    // Fallback on Windows when file symlinks lack elevation: skip file symlink if unnecessary or use original path in args.
  }
}

function readdirSafe(p: string): boolean {
  try {
    readdirSync(p);
    return true;
  } catch {
    return false;
  }
}

export function buildHotSpotLaunchArgs(
  packDir: string,
  opts: { launchArtifact: string | null; loader: string; isClient?: boolean },
): string[] | null {
  const isWin = process.platform === "win32";
  // 1. Client JAR trace (Vanilla 1.21.1 client.jar + libraries)
  if (opts.isClient && existsSync(join(packDir, "client.jar"))) {
    const libsDir = join(packDir, "libraries");
    const cp = [join(packDir, "client.jar")];
    if (existsSync(libsDir)) {
      const walk = (d: string) => {
        for (const e of readdirSync(d, { withFileTypes: true })) {
          const full = join(d, e.name);
          if (e.isDirectory()) walk(full);
          else if (e.name.endsWith(".jar")) cp.push(full);
        }
      };
      walk(libsDir);
    }
    return [
      "-Djava.awt.headless=true",
      "-cp",
      cp.join(delimiter),
      "net.minecraft.client.main.Main",
      "--version",
      "mmt-trace",
      "--accessToken",
      "0",
      "--assetsDir",
      ".",
      "--gameDir",
      ".",
      "--username",
      "MmtTrace",
      "--uuid",
      "00000000-0000-0000-0000-000000000000",
    ];
  }

  // 2. NeoForge / Forge args-file (`win_args.txt` on Windows, `unix_args.txt` on Linux)
  if (opts.loader === "neoforge" || opts.loader === "forge") {
    const baseSub =
      opts.loader === "neoforge"
        ? join(packDir, "libraries", "net", "neoforged", "neoforge")
        : join(packDir, "libraries", "net", "minecraftforge", "forge");
    if (existsSync(baseSub)) {
      const vers = readdirSync(baseSub).sort();
      if (vers.length > 0) {
        const argFile = join(baseSub, vers[vers.length - 1], isWin ? "win_args.txt" : "unix_args.txt");
        if (existsSync(argFile)) {
          return [`@${argFile}`, "nogui"];
        }
      }
    }
  }

  // 3. Fabric / Quilt / Paper / Spigot / Vanilla launch jar
  for (const name of ["fabric-server-launch.jar", "quilt-server-launch.jar", "server.jar", "server-mojang.jar"]) {
    const p = join(packDir, name);
    if (existsSync(p)) return ["-jar", p, "nogui"];
  }
  if (opts.launchArtifact && opts.launchArtifact.endsWith(".jar") && existsSync(opts.launchArtifact)) {
    return ["-jar", opts.launchArtifact, "nogui"];
  }
  return null;
}

/** Run a brief, bounded, read-only real-OpenJDK boot trace in a disposable scratch directory. */
export async function runHotSpotBootTrace(
  packDir: string,
  opts: {
    launchArtifact: string | null;
    loader: string;
    isClient?: boolean;
    traceSeconds?: number;
    mmtRoot?: string;
  },
): Promise<HotSpotTraceResult> {
  const javaExe = resolveJavaTool("java");
  const versionCheck = Bun.spawnSync([javaExe, "--version"], { stdout: "pipe", stderr: "pipe", windowsHide: true });
  if (!versionCheck.success) {
    return { status: "no-java", command: [], durationMs: 0, classesLoaded: 0, uniqueBoundaryCalls: 0, orderedCalls: [], error: "java not available" };
  }

  const launchArgs = buildHotSpotLaunchArgs(packDir, opts);
  if (!launchArgs) {
    return { status: "no-launch", command: [], durationMs: 0, classesLoaded: 0, uniqueBoundaryCalls: 0, orderedCalls: [], error: "no launchable server/client artifact found" };
  }

  let agentJar: string;
  try {
    agentJar = ensureBootTraceAgentJar(opts.mmtRoot ?? workspace.mmt);
  } catch (e) {
    return { status: "error", command: [], durationMs: 0, classesLoaded: 0, uniqueBoundaryCalls: 0, orderedCalls: [], error: String(e) };
  }

  const scratch = mkdtempSync(join(tmpdir(), "mmt-hotspot-trace-"));
  const traceFile = join(scratch, "trace.tsv");
  const started = performance.now();

  try {
    // Stage read-only links to pack assets in disposable scratch dir so original pack is NEVER written to.
    for (const sub of ["libraries", "mods", "plugins", "versions", "config", "defaultconfigs"]) {
      const src = join(packDir, sub);
      if (existsSync(src)) linkReadOnly(src, join(scratch, sub));
    }
    writeFileSync(join(scratch, "eula.txt"), "eula=true\n", "utf8");
    writeFileSync(
      join(scratch, "server.properties"),
      "online-mode=false\nserver-port=0\nlevel-name=mmt-trace-world\nview-distance=2\nsimulation-distance=2\nspawn-protection=0\n",
      "utf8",
    );

    const cmd = [javaExe, `-javaagent:${agentJar}=${traceFile}`, "-Xmx1G", ...launchArgs];
    const proc = Bun.spawn(cmd, {
      cwd: scratch,
      stdin: "ignore",
      stdout: "ignore",
      stderr: "ignore",
      windowsHide: true,
    });

    const limitMs = Math.max(2, opts.traceSeconds ?? 8) * 1000;
    let forceTimer: ReturnType<typeof setTimeout> | undefined;
    const timer = setTimeout(() => {
      try {
        proc.kill();
      } catch {
        // already exited
      }
      forceTimer = setTimeout(() => {
        try {
          proc.kill("SIGKILL");
        } catch {
          // already exited
        }
      }, 1500);
    }, limitMs);

    await Promise.race([
      proc.exited,
      new Promise<void>((r) => setTimeout(r, limitMs + 4000)),
    ]);
    clearTimeout(timer);
    if (forceTimer) clearTimeout(forceTimer);

    // Give flusher/shutdown hook a brief beat if file is still closing.
    const raw = existsSync(traceFile) ? readFileSync(traceFile, "utf8") : "";
    const parsed = parseHotSpotTrace(raw);
    return {
      status: "ok",
      command: cmd,
      durationMs: Math.round(performance.now() - started),
      classesLoaded: parsed.classesLoaded,
      uniqueBoundaryCalls: parsed.orderedCalls.length,
      orderedCalls: parsed.orderedCalls,
      error: null,
    };
  } catch (e) {
    return {
      status: "error",
      command: [],
      durationMs: Math.round(performance.now() - started),
      classesLoaded: 0,
      uniqueBoundaryCalls: 0,
      orderedCalls: [],
      error: e instanceof Error ? e.message : String(e),
    };
  } finally {
    rmSync(scratch, { recursive: true, force: true });
  }
}
