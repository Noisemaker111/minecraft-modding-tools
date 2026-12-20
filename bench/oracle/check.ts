import { readFileSync } from "node:fs";
import { join } from "node:path";
import { workspace } from "./workspace.ts";

// One reference, three executors. Keep the transcript and pass the exact
// directory to Horizon instead of guessing from the latest run on disk.
function run(command: string[], capture = false) {
  const p = Bun.spawnSync(command, {
    cwd: workspace.mmt, stdout: capture ? "pipe" : "inherit", stderr: "inherit", windowsHide: true,
  });
  const text = capture ? p.stdout.toString() : "";
  if (capture) process.stdout.write(text);
  if (!p.success) process.exit(p.exitCode ?? 1);
  return text;
}
if (Bun.argv.length > 3 || (Bun.argv[2] && Bun.argv[2] !== "--offline")) {
  throw Error("Usage: mmt dev oracle check [--offline]");
}
const bun = process.execPath;
run([bun, "test", "./bench/oracle"]);
if (Bun.argv[2] !== "--offline") {
  const layerSources = [workspace.server, workspace.client].map(root => {
    const lock = Bun.TOML.parse(readFileSync(join(root, "Cargo.lock"), "utf8")) as {
      package?: { name: string; source?: string }[];
    };
    const layers = lock.package?.filter(pkg => pkg.name === "mmt-layer");
    if (layers?.length !== 1 || !layers[0].source?.startsWith("git+")) {
      throw Error(`Expected one Git-pinned mmt-layer in ${root}/Cargo.lock`);
    }
    return layers[0].source;
  });
  if (layerSources[0] !== layerSources[1]) {
    throw Error(`Server and Horizon pin different versions of mmt-layer:\n${layerSources.join("\n")}`);
  }
  run([bun, join(workspace.client, "tools/hyper/sync-dispatch.ts"), "--check", workspace.server]);
  run(["cargo", "test", "--manifest-path", "crates/mmt-layer/Cargo.toml"]);
  const proof = run([bun, join(import.meta.dir, "compiled-proof.ts")], true);
  const transcript = /^Evidence (.+)$/m.exec(proof)?.[1];
  if (!transcript) throw Error("Missing compiled proof directory");
  run([bun, join(import.meta.dir, "dispatch-proof.ts"), transcript]);
  run([bun, join(import.meta.dir, "layer-check.ts")]);
}
