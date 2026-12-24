/**
 * Proof that the generated bindings are real: the package compiles with Blood, its symbols resolve in the version's
 * own LWJGL libraries, and real STB, OpenAL, GLFW and OpenGL calls through the table print what HotSpot prints.
 */
import { cpSync, existsSync, mkdirSync, readdirSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { homedir } from "node:os";
import { join } from "node:path";
import { startDisplay } from "../hidden-game.ts";
import type { McInputs } from "../mc-inputs.ts";
import { workspace } from "../workspace.ts";

export interface Verification {
  ok: boolean;
  lines: string[];
}

export function findBlood(): string | null {
  const local = join(homedir(), ".blood", "bin", "blood");
  return process.env.BLOOD ?? Bun.which("blood") ?? (existsSync(local) ? local : null);
}

function sh(argv: string[], cwd: string, env?: Record<string, string>) {
  const r = Bun.spawnSync(argv, { cwd, env: { ...(process.env as Record<string, string>), ...env }, stdout: "pipe", stderr: "pipe" });
  return { code: r.exitCode, out: r.stdout.toString(), err: r.stderr.toString() };
}

/** The .so files inside the version's natives jars. */
export function extractNatives(inputs: McInputs, dir: string): string[] {
  rmSync(dir, { recursive: true, force: true });
  mkdirSync(dir, { recursive: true });
  for (const jar of inputs.nativeJars) sh(["unzip", "-o", "-q", "-j", jar, "*.so", "-d", dir], dir);
  return readdirSync(dir).filter((f) => f.endsWith(".so")).sort().map((f) => join(dir, f));
}

/** Blood's client runtime with the adapter dropped in must still type-check. */
function checkAdapter(pkg: string, dir: string, blood: string): string | null {
  const runtime = join(workspace.client, "blood-client-runtime");
  if (!existsSync(runtime)) return null;
  const copy = join(dir, "adapter-check");
  rmSync(copy, { recursive: true, force: true });
  cpSync(runtime, copy, { recursive: true, filter: (p) => !/\/(\.blood|build)(\/|$)/.test(p) });
  cpSync(join(pkg, "..", "adapter", "generated_lwjgl.blood"), join(copy, "generated_lwjgl.blood"));
  cpSync(join(pkg, "c", "mmt_lwjgl.c"), join(copy, "c", "mmt_lwjgl.c"));
  const manifest = join(copy, "package.blood");
  writeFileSync(manifest, readFileSync(manifest, "utf8").replace('symbols: ["gl_host_*"]', 'symbols: ["gl_host_*", "mmt_*"]'));
  sh([blood, "pkg", "fetch"], copy);
  const r = sh([blood, "check"], copy);
  return r.code === 0
    ? "Adapter: blood-client-runtime type-checks with the generated adapter dropped in."
    : `Adapter: FAILED to type-check in blood-client-runtime:\n${(r.out + r.err).slice(0, 2000)}`;
}

export async function verifyPackage(pkg: string, inputs: McInputs, dir: string): Promise<Verification> {
  const blood = findBlood();
  if (!blood) return { ok: true, lines: ["Verification skipped: no Blood compiler on this machine."] };
  const lines: string[] = [];
  const binary = join(dir, "lwjgl-bindings");
  const built = sh([blood, "build", "-o", binary, "."], pkg);
  if (built.code !== 0) return { ok: false, lines: [`Build FAILED:\n${(built.out + built.err).slice(0, 4000)}`] };
  lines.push("Compiled: the generated Blood package and C table build.");
  const libraries = extractNatives(inputs, join(dir, "natives"));
  if (existsSync("/lib/x86_64-linux-gnu/libGL.so.1")) libraries.push("/lib/x86_64-linux-gnu/libGL.so.1");

  let ok = true;
  const resolved = sh([binary, "resolve", ...libraries], dir);
  writeFileSync(join(dir, "resolve.log"), resolved.out + resolved.err);
  const summary = resolved.out.match(/RESOLVE total=(\d+) named=(\d+) resolved=(\d+) dyncall_shapes=(\d+) needs_env=(\d+)/);
  if (!summary) ok = false;
  const unresolved = [...resolved.out.matchAll(/^UNRESOLVED \d (.+)$/gm)].map((m) => m[1]);
  const elsewhere = unresolved.filter((key) => /^org\/lwjgl\/(system\/(windows|macosx)|opengl\/(WGL|CGL))/.test(key)).length;
  lines.push(summary
    ? `Resolved: ${summary[3]} of ${summary[2]} name-bound functions in the real libraries; of the ${unresolved.length} others, ${elsewhere} are Windows or macOS only and ${unresolved.length - elsewhere} are driver extensions or need their address passed in (resolve.log).`
    : `Resolve FAILED: ${(resolved.out + resolved.err).slice(-1000)}`);

  const png = join(dir, "smoke.png");
  const unzip = Bun.spawnSync(["unzip", "-p", inputs.clientJar, "assets/minecraft/textures/block/dirt.png"]);
  writeFileSync(png, unzip.stdout);
  const refDir = join(dir, "ref");
  mkdirSync(refDir, { recursive: true });
  const cp = [...inputs.libraries, ...inputs.nativeJars];
  const glfw = cp.some((p) => p.includes("lwjgl-glfw"));
  const sources = ["SmokeRef.java", ...(glfw ? ["SmokeRefGl.java"] : [])].map((f) => join(import.meta.dir, f));
  const javac = sh([join(inputs.javaHome, "bin", "javac"), "-d", refDir, "-cp", cp.join(":"), ...sources], dir);
  if (javac.code !== 0) return { ok: false, lines: [...lines, `Reference did not compile:\n${javac.err.slice(0, 2000)}`] };

  const display = await startDisplay();
  try {
    const env = { DISPLAY: display.display, ALSOFT_DRIVERS: "null" };
    const blooded = sh([binary, "smoke", png, ...libraries], dir, env);
    const reference = sh(
      [join(inputs.javaHome, "bin", "java"), `-Dorg.lwjgl.system.SharedLibraryExtractPath=${join(refDir, "natives")}`,
        "-cp", [refDir, ...cp].join(":"), "SmokeRef", png, ...(glfw ? ["SmokeRefGl"] : [])],
      dir, env,
    );
    const pick = (text: string) => text.split("\n").filter((l) => /^(STB|AL|GLFW|GL) /.test(l));
    const got = pick(blooded.out), want = pick(reference.out);
    writeFileSync(join(dir, "smoke.log"), `# Blood\n${blooded.out}${blooded.err}\n# HotSpot\n${reference.out}${reference.err}`);
    const expected = glfw ? 4 : 2;
    const same = want.length === expected && got.slice(0, expected).join("\n") === want.join("\n");
    if (!same) ok = false;
    lines.push(same
      ? `Smoke: ${expected} real result lines identical through the generated table and through LWJGL on HotSpot${glfw ? "" : " (no GLFW in this version, so no GL calls)"}: ${want.join(" | ")}`
      : `Smoke DIFFERS.\n  Blood:   ${got.join(" | ") || blooded.err.slice(0, 500)}\n  HotSpot: ${want.join(" | ") || reference.err.slice(0, 500)}`);
  } finally {
    display.stop();
  }
  const adapter = checkAdapter(pkg, dir, blood);
  if (adapter) {
    lines.push(adapter);
    if (adapter.includes("FAILED")) ok = false;
  }
  return { ok, lines };
}
