import { existsSync, readdirSync } from "node:fs";
import { homedir } from "node:os";
import { join, resolve } from "node:path";
import { pathToFileURL } from "node:url";

const mmt = resolve(import.meta.dir, "../..");

function resolveSibling(envVal: string | undefined, name: string): string {
  if (envVal) return resolve(envVal);
  const direct = resolve(mmt, "..", name);
  if (existsSync(direct)) return direct;
  const projects = join(homedir(), "Projects", name);
  if (existsSync(projects)) return resolve(projects);
  return direct;
}

export const workspace = {
  mmt,
  server: resolveSibling(process.env.MC_HYPER_ROOT, "mc-hyper"),
  client: resolveSibling(process.env.MC_CLIENT_HYPER_ROOT ?? process.env.HORIZON_ROOT, "mc-client-hyper"),
};

export interface BloodTargets {
  serverRoot: string;
  clientRoot: string;
  bloodJvmDir: string;
  bloodMixinDir: string;
  bloodModAotDir: string;
  bloodServerDir: string;
  bloodClientRuntimeDir: string;
  bloodJvmBin: string | null;
  bloodServerBin: string | null;
  bloodClientRuntimeBin: string | null;
  jmodsDir: string | null;
}

function firstExisting(candidates: (string | undefined | null)[]): string | null {
  for (const c of candidates) {
    if (c && existsSync(c)) return resolve(c);
  }
  return null;
}

export function findJmods(explicit?: string): string | null {
  if (explicit) return existsSync(explicit) ? resolve(explicit) : null;
  const home = homedir();
  const direct = [
    process.env.MCHYPER_JMODS,
    process.env.MCHYPER_JDK ? join(process.env.MCHYPER_JDK, "jmods") : undefined,
    process.env.JAVA_HOME ? join(process.env.JAVA_HOME, "jmods") : undefined,
    process.env.JAVA21_HOME ? join(process.env.JAVA21_HOME, "jmods") : undefined,
    process.env.JAVA25_HOME ? join(process.env.JAVA25_HOME, "jmods") : undefined,
  ];
  const hit = firstExisting(direct);
  if (hit) return hit;
  const roots = [
    join(home, ".mmt", "jdks"),
    "/usr/lib/jvm",
    ...(process.platform === "win32"
      ? ["Microsoft", "Eclipse Adoptium", "Java", "JetBrains"].map((v) =>
          join(process.env.ProgramFiles ?? "C:/Program Files", v),
        )
      : []),
  ];
  // Prefer JDK 21/25 jmods first when multiple JDKs are installed.
  const found: string[] = [];
  for (const r of roots) {
    if (!existsSync(r)) continue;
    try {
      for (const child of readdirSync(r).sort()) {
        const jm = join(r, child, "jmods");
        if (existsSync(jm)) found.push(jm);
      }
    } catch {
      // ignore unreadable directories
    }
  }
  const preferred =
    found.find((p) => /jdk[-_ ]?21|java[-_ ]?21|temurin[-_ ]?21/i.test(p)) ??
    found.find((p) => /jdk[-_ ]?25|java[-_ ]?25|temurin[-_ ]?25/i.test(p)) ??
    found[0];
  return preferred ? resolve(preferred) : null;
}

/** Resolve active Blood runtime directories and binaries across mc-hyper and mc-client-hyper. */
export function bloodTargets(overrides?: {
  serverBin?: string;
  clientBin?: string;
  jmodsDir?: string;
}): BloodTargets {
  const ext = process.platform === "win32" ? ".exe" : "";
  const binCache = join(homedir(), ".cache", "blood-bins");
  const bloodJvmDir = join(workspace.server, "blood-jvm");
  const bloodClientRuntimeDir = join(workspace.client, "blood-client-runtime");

  const bloodJvmBin = firstExisting([
    overrides?.serverBin,
    process.env.MC_HYPER_BLOOD_JVM,
    join(bloodJvmDir, `blood-jvm${ext}`),
    join(bloodJvmDir, "build", `blood-jvm${ext}`),
    join(workspace.server, "build", `blood-jvm${ext}`),
    join(binCache, `blood-jvm${ext}`),
    join(homedir(), ".cache", "mc-hyper-pack-runner", "blood-jvm", `blood-jvm${ext}`),
  ]);

  const bloodServerBin = firstExisting([
    process.env.MCHYPER_BLOOD_BIN,
    join(workspace.server, `mchyper-blood${ext}`),
    join(workspace.server, "blood-server", `mchyper-blood${ext}`),
    join(binCache, `mchyper-blood${ext}`),
  ]);

  const bloodClientRuntimeBin = firstExisting([
    overrides?.clientBin,
    process.env.MC_CLIENT_BLOOD_RUNTIME,
    join(bloodClientRuntimeDir, "build", `blood-client-runtime${ext}`),
    join(bloodClientRuntimeDir, `blood-client-runtime${ext}`),
    join(workspace.client, "build", `blood-client-runtime${ext}`),
    join(binCache, `blood-client-runtime${ext}`),
  ]);

  return {
    serverRoot: workspace.server,
    clientRoot: workspace.client,
    bloodJvmDir,
    bloodMixinDir: join(workspace.server, "blood-mixin"),
    bloodModAotDir: join(workspace.server, "blood-mod-aot"),
    bloodServerDir: join(workspace.server, "blood-server"),
    bloodClientRuntimeDir,
    bloodJvmBin,
    bloodServerBin,
    bloodClientRuntimeBin,
    jmodsDir: findJmods(overrides?.jmodsDir),
  };
}

// Load only the runtime facilities needed by a live scenario. Offline replays
// and MMT's own tests do not require either engine to be checked out.
export function adapter(file: "bot/bot.ts" | "bot/proto.ts" | "bot/neoforge.ts" |
  "lib/proc.ts" | "lib/run.ts" | "lib/server.ts") {
  return import(pathToFileURL(resolve(workspace.server, "tools", file)).href);
}

// Cargo's per-invocation override tests a local MMT change without modifying
// either product manifest or its pinned Git dependency.
export function localLayer() {
  return ["--config", "paths=" + JSON.stringify([resolve(workspace.mmt, "crates/mmt-layer")])];
}
