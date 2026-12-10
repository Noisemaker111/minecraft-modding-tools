// CLI proof with real class files and the three saved port receipt formats.
import { afterAll, beforeAll, expect, test } from "bun:test";
import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import { jdk } from "./run-tests.ts";

const cli = fileURLToPath(new URL("./inspect-port.ts", import.meta.url));
const root = mkdtempSync(join(tmpdir(), "mmt-inspect-"));
const game = join(root, "game cache");
const versions = ["1.20.1", "1.20.2"];
const pairArgs = ["--loader", "fabric", "--from", versions[0], "--to", versions[1]];
async function build(command: string, ...args: string[]) {
  const exe = join(jdk(25), "bin", process.platform === "win32" ? command + ".exe" : command);
  const proc = Bun.spawn([exe, "-J-XX:TieredStopAtLevel=1", ...args], { stdout: "pipe", stderr: "pipe" });
  const [stderr, exitCode] = await Promise.all([new Response(proc.stderr).text(), proc.exited]);
  if (exitCode !== 0) throw new Error(stderr);
}

async function runAsync(...args: string[]) {
  const proc = Bun.spawn([process.execPath, cli, ...args], { env: { ...process.env, MMT_GAME_CACHE: game }, stdout: "pipe", stderr: "pipe" });
  const [stdout, stderr, exitCode] = await Promise.all([new Response(proc.stdout).text(), new Response(proc.stderr).text(), proc.exited]);
  return { stdout, stderr, exitCode };
}

async function jsonAsync(...args: string[]) {
  const result = await runAsync(...args, "--json");
  if (result.exitCode !== 0) throw new Error(result.stderr);
  return JSON.parse(result.stdout);
}

function run(...args: string[]) {
  return Bun.spawnSync([process.execPath, cli, ...args], { env: { ...process.env, MMT_GAME_CACHE: game } });
}

function json(...args: string[]) {
  const result = run(...args, "--json");
  if (result.exitCode !== 0) throw new Error(result.stderr.toString());
  return JSON.parse(result.stdout.toString());
}

function receipt(name: string, value: unknown) {
  const path = join(root, name + ".json");
  writeFileSync(path, JSON.stringify(value));
  return path;
}

beforeAll(async () => {
  await Promise.all(versions.map(async (version, index) => {
    const dir = join(game, version);
    mkdirSync(dir, { recursive: true });
    const send = "public int send(String packet) { return packet.length(); }";
    const sources = ["Common", "Network", "Listener"].map((name) => join(dir, name + ".java"));
    writeFileSync(sources[0], "package game; public interface Common { default void announce() {} }");
    writeFileSync(sources[1], "package game; public class Network implements Common { " + (index ? send : "") + " }");
    writeFileSync(sources[2], "package game; public class Listener extends Network { " + (index ? "" : send) + " public static long VERSION = 1; }");
    await build("javac", "-d", dir, ...sources);
    await build("jar", "--create", "--file", join(dir, `minecraft-${version}-named.jar`), "-C", dir, "game");
  }));
});

afterAll(() => rmSync(root, { recursive: true, force: true }));

test("reads real class flags and resolves exact methods through superclasses and interfaces", async () => {
  const [cls, result, announce, changed, text] = await Promise.all([
    jsonAsync("class", "game/Listener", ...pairArgs),
    jsonAsync("member", "mixin target gone: game.Listener.send(Ljava/lang/String;)I (in addon.Mixin)", ...pairArgs, "--bytecode"),
    jsonAsync("member", "game.Listener.announce", ...pairArgs),
    jsonAsync("member", "game.Listener.send(I)I", ...pairArgs),
    runAsync("member", "game.Listener.send", ...pairArgs),
  ]);
  expect(cls.after.class).toMatchObject({ owner: "game.Listener", superclass: "game.Network", flags: ["ACC_PUBLIC", "ACC_SUPER"] });
  expect(cls.after.class.jar).toBe(join(game, versions[1], "minecraft-1.20.2-named.jar"));
  expect(cls.after.class.members.find((row: { name: string }) => row.name === "VERSION")).toMatchObject({
    descriptor: "J", flags: ["ACC_PUBLIC", "ACC_STATIC"],
  });

  expect(result.before.matches).toMatchObject([{ owner: "game.Listener", descriptor: "(Ljava/lang/String;)I", flags: ["ACC_PUBLIC"] }]);
  expect(result.after.matches).toMatchObject([{ owner: "game.Network", descriptor: "(Ljava/lang/String;)I", flags: ["ACC_PUBLIC"] }]);
  expect(result.after.matches[0].bytecode).toContain("java/lang/String.length:()I");
  expect(announce.after.matches[0].owner).toBe("game.Common");
  expect(changed.after.matches).toEqual([]);
  expect(changed.after.otherSignatures[0].descriptor).toBe("(Ljava/lang/String;)I");
  expect(text.stdout).toContain("Declaration moved: game.Listener -> game.Network");
}, 30_000);

test("maps exact blockers to mod slugs, including refs below a jars receipt's top list", () => {
  const blocker = "call: game.Listener.send(Ljava/lang/String;)I";
  const other = "call: game.Listener.other()V";
  const jars = receipt("jars", {
    loader: "fabric", from: versions[0], to: versions[1], modsRead: 3, modsThatLink: 1,
    againstMain: { "newly link": ["freed--one.jar"] },
    verdicts: { "first--one.jar": { left: [blocker, other] }, "second--two.jar": { left: [blocker] } },
    top: [{ member: other, mods: 1, game: "renamed", part: "call" }],
  });
  const ab = receipt("ab", {
    mode: "files",
    pairs: [{ pair: { loader: "fabric", from: versions[0], to: versions[1] }, newlyLinkedSlugs: ["freed"],
      remainingBlockers: [{ member: blocker, before: 3, after: 2 }] }],
  });
  expect(json("receipt", jars, "--blocker", "Listener.send").reports[0]).toMatchObject({
    newlyLinkedSlugs: ["freed"], blockers: [{ member: blocker, mods: 2, slugs: ["first", "second"] }],
  });
  expect(json("receipt", ab, "--after-jars", jars, "--blocker", "send").reports[0].blockers).toEqual([
    { member: blocker, mods: 2, before: 3, slugs: ["first", "second"] },
  ]);
  expect(json("receipt", ab).reports[0].blockers[0].slugs).toBeNull();
});

test("joins startup verdicts and failure logs without treating later successful retries as failures", () => {
  const mod = "example--first.jar";
  const runs = [
    { failed: [mod], log: "/remote/server-1.log" },
    { again: mod, starts: true, log: "/remote/server-2.log" },
    { again: mod, starts: false, log: "/remote/server-3.log" },
  ];
  const startup = receipt("start", {
    command: "start-check", receipt: "/remote/result.json",
    result: {
      sides: { client: { runs: [{ log: "/remote/client.log", ended: "the game asked for its window" }] }, server: { runs } },
      verdicts: { [mod]: { client: "passed: dependencies; mixins", server: "failed: missing dependency" } },
    },
  });
  const bench = receipt("bench-start", {
    loader: "fabric", from: versions[0], to: versions[1], run: "startup",
    verdicts: { [mod]: "failed: missing dependency" },
    client: { verdicts: { [mod]: "passed: dependencies; mixins" } }, runs: { server: runs, client: [] },
  });
  for (const path of [startup, bench]) {
    const report = json("receipt", path).reports[0];
    expect(report.sides.client.verdicts).toEqual({ [mod]: "passed: dependencies; mixins" });
    expect(report.sides.server.verdicts).toEqual({ [mod]: "failed: missing dependency" });
    expect(report.sides.server.failureLogs).toEqual([
      { path: "/remote/server-1.log", jars: [mod] },
      { path: "/remote/server-3.log", jars: [mod] },
    ]);
  }
  const bad = run("receipt", receipt("bad", { unrelated: true }));
  expect(bad.exitCode).toBe(2);
  expect(bad.stderr.toString()).toContain("expected an A/B, jars, or start-check receipt");
});
