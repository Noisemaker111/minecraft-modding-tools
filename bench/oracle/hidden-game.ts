/**
 * The real client on HotSpot, never on a person's screen: its own Xvfb display, a silent OpenAL device, a throwaway
 * game directory and no account. Oracles add an agent or instrumented jars and say when it has run long enough.
 */
import { mkdirSync, rmSync } from "node:fs";
import { join } from "node:path";
import type { McInputs } from "./mc-inputs.ts";

export function gameArgs(inputs: McInputs, gameDir: string): string[] {
  return [
    "--version", inputs.version, "--accessToken", "0", "--username", "MmtOracle",
    "--uuid", "00000000-0000-0000-0000-000000000000", "--gameDir", gameDir,
    "--assetsDir", inputs.assetsDir, "--assetIndex", inputs.assetIndex, "--versionType", "release",
  ];
}

/** Xvfb picks a free display and writes its number once it accepts connections. */
export async function startDisplay(): Promise<{ display: string; stop: () => void }> {
  if (!Bun.which("Xvfb")) throw new Error("a hidden client needs Xvfb (Linux package xvfb)");
  const server = Bun.spawn(["Xvfb", "-displayfd", "1", "-screen", "0", "1280x720x24", "-nolisten", "tcp"], { stdout: "pipe", stderr: "ignore" });
  let number = "";
  for await (const chunk of server.stdout) {
    number += new TextDecoder().decode(chunk);
    if (number.includes("\n")) break;
  }
  if (!number.trim()) throw new Error("Xvfb did not start");
  return { display: `:${number.trim()}`, stop: () => server.kill() };
}

export interface GameRun {
  inputs: McInputs;
  dir: string;
  jvmArgs: string[];
  /** Replaces the classpath (instrumented jars); defaults to the version's libraries and client. */
  classpath?: string[];
  timeoutSeconds: number;
  /** Resolves when the oracle has seen enough; the game then gets SIGTERM, so agents still write their results. */
  until?: Promise<unknown>;
}

export async function runGame(run: GameRun): Promise<{ log: string; seconds: number; stopped: "done" | "exit" | "timeout" }> {
  const { inputs, dir } = run;
  const gameDir = join(dir, "game");
  rmSync(gameDir, { recursive: true, force: true });
  mkdirSync(join(gameDir, "natives"), { recursive: true });
  const display = await startDisplay();
  const started = performance.now();
  const logPath = join(dir, "game.log");
  try {
    const argv = [
      join(inputs.javaHome, "bin", "java"), ...run.jvmArgs,
      `-Djava.library.path=${join(gameDir, "natives")}`, `-Dorg.lwjgl.system.SharedLibraryExtractPath=${join(gameDir, "natives")}`,
      ...(inputs.javaMajor >= 22 ? ["--enable-native-access=ALL-UNNAMED"] : []),
      "-cp", (run.classpath ?? [...inputs.libraries, ...inputs.nativeJars, inputs.clientJar]).join(":"),
      "net.minecraft.client.main.Main", ...gameArgs(inputs, gameDir),
    ];
    const env: Record<string, string> = { ...(process.env as Record<string, string>), DISPLAY: display.display, ALSOFT_DRIVERS: "null" };
    delete env.WAYLAND_DISPLAY;
    // Bun writes a file from its start without cutting it.
    for (const file of [logPath, logPath + ".err"]) rmSync(file, { force: true });
    const game = Bun.spawn(argv, { cwd: gameDir, env, stdout: Bun.file(logPath), stderr: Bun.file(logPath + ".err") });
    let timer: Timer | undefined;
    const stopped = await Promise.race([
      game.exited.then(() => "exit" as const),
      new Promise<"timeout">((done) => (timer = setTimeout(() => done("timeout"), run.timeoutSeconds * 1000))),
      ...(run.until ? [run.until.then(() => "done" as const)] : []),
    ]);
    clearTimeout(timer);
    if (stopped !== "exit") {
      game.kill("SIGTERM");
      const hard = setTimeout(() => game.kill("SIGKILL"), 30_000);
      await game.exited;
      clearTimeout(hard);
    }
    return { log: logPath, seconds: (performance.now() - started) / 1000, stopped };
  } finally {
    display.stop();
  }
}
