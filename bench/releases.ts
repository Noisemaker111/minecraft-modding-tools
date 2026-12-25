// mmt dev releases: add every Minecraft release Mojang has published since the change index's newest one.
// It compares each new pair of game jars (tools/port/names/ChangeIndex.java) and rebuilds the routes
// (bench/change_routes.py), so `mmt port` can cross them. --check only says whether the index is behind.
import { join, resolve } from "node:path";
import { ASM, compiledPorterStep, java, jdk, type Command } from "./run-tests.ts";

const ROOT = resolve(import.meta.dir, "..");
const PYTHON = process.env.PYTHON ?? (process.platform === "win32" ? "python" : "python3");
export const MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";

type Release = { id: string; type: string; releaseTime: string };
type Row = { id: string; status: string };

/** The neighbouring release pairs from the newest indexed release to Mojang's newest one, oldest first. */
export function newPairs(published: Release[], indexed: Row[]): [string, string][] {
  const releases = published.filter((v) => v.type === "release").sort((a, b) => a.releaseTime.localeCompare(b.releaseTime));
  const have = new Set(indexed.filter((v) => v.status === "indexed").map((v) => v.id));
  const newest = releases.findLastIndex((v) => have.has(v.id));
  if (newest < 0) throw new Error("No indexed release is in Mojang's version list: coverage/changes/versions.json is not the index this command extends.");
  return releases.slice(newest + 1).map((v, i) => [releases[newest + i].id, v.id]);
}

async function run(command: Command): Promise<void> {
  const code = await Bun.spawn(command.argv, { cwd: ROOT, stdout: "inherit", stderr: "inherit", env: { ...process.env, ...command.env } }).exited;
  if (code) throw new Error(`${command.argv[0]} failed (exit ${code}).`);
  command.onSuccess?.();
}

if (import.meta.main) {
  const args = process.argv.slice(2);
  if (args.some((a) => a !== "--check")) {
    console.log("Usage: mmt dev releases [--check]\nAdds Minecraft releases newer than the change index. --check writes nothing and exits 1 when it is behind.");
    process.exit(args.includes("--help") || args.includes("-h") ? 0 : 2);
  }
  const response = await fetch(MANIFEST);
  if (!response.ok) throw new Error(`Mojang's version list answered HTTP ${response.status}: ${MANIFEST}`);
  const published = ((await response.json()) as { versions: Release[] }).versions;
  const pairs = newPairs(published, (await Bun.file(join(ROOT, "coverage/changes/versions.json")).json()).versions);
  if (!pairs.length) {
    console.log("The change index is current: it has Mojang's newest release.");
  } else if (args.includes("--check")) {
    console.log(`The change index is behind by ${pairs.length}: ${pairs.map(([, to]) => to).join(", ")}. Run: mmt dev releases`);
    process.exit(1);
  } else {
    console.log(`Adding ${pairs.map(([a, b]) => `${a} -> ${b}`).join(", ")}`);
    const home = jdk(25);
    const porter = compiledPorterStep(home);
    if (porter.step) await run(porter.step);
    const classpath = [porter.dir, ...ASM.map((a) => join(ROOT, a))].join(process.platform === "win32" ? ";" : ":");
    await run({ argv: java(["-cp", classpath, "ChangeIndex", ...pairs.flatMap(([a, b]) => ["--pair", a, b])], home) });
    await run({ argv: [PYTHON, "bench/change_routes.py"] });
    // The scoreboard reads the most used mods of every release it ports from: without the list no run can sample the pair.
    for (const [from] of pairs) await run({ argv: [PYTHON, "bench/exposure.py", "pin", "--version", from] });
    console.log("Added. Commit coverage/changes and bench/exposure/mods, and update the newest release named in README.md and SCOPE.md after porting a real jar to it.");
  }
}
