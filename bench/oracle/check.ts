import { readFileSync } from "node:fs";
import { join } from "node:path";
import { contracts } from "./evidence.ts";
import { bloodTargets, workspace } from "./workspace.ts";

// One reference, shared across runtimes.
// - `--offline`: MMT oracle unit tests only (no sibling checkouts or JDK required).
// - `--blood`: Blood-era check targeting mc-hyper/blood-jvm + mc-client-hyper/blood-client-runtime.
// - default: legacy Rust/Horizon lock + compiled-proof + dispatch-proof + layer-check.
function run(command: string[], capture = false) {
  const p = Bun.spawnSync(command, {
    cwd: workspace.mmt, stdout: capture ? "pipe" : "inherit", stderr: "inherit", windowsHide: true,
  });
  const text = capture ? p.stdout.toString() : "";
  if (capture) process.stdout.write(text);
  if (!p.success) process.exit(p.exitCode ?? 1);
  return text;
}

const mode = Bun.argv[2];
const USAGE = "Usage: mmt dev oracle check [--offline | --blood]\n  --offline  checks that need no game files or network\n  --blood    Java-vs-Blood oracle checks";
if (mode === "--help" || mode === "-h") {
  console.log(USAGE);
  process.exit(0);
}
if (Bun.argv.length > 3 || (mode && mode !== "--offline" && mode !== "--blood")) {
  console.error(USAGE);
  process.exit(2);
}
const bun = process.execPath;
run([bun, "test", "./bench/oracle"]);

if (mode === "--blood") {
  const pins = contracts(workspace.mmt);
  console.log("MMT version contracts pinned:", Object.keys(pins).join(", "));
  const targets = bloodTargets();
  if (targets.bloodClientRuntimeBin) {
    run([targets.bloodClientRuntimeBin, "verify-boundary"]);
  } else {
    console.log("Blood client runtime binary not found locally; skipping verify-boundary (pass MC_CLIENT_BLOOD_RUNTIME to enable)");
  }
  run([bun, join(import.meta.dir, "blood-compat.ts"), "--all-known"]);
} else if (mode !== "--offline") {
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
    throw Error(`Server and Client pin different versions of mmt-layer:\n${layerSources.join("\n")}`);
  }
  run([bun, join(workspace.client, "tools/hyper/sync-dispatch.ts"), "--check", workspace.server]);
  run(["cargo", "test", "--manifest-path", "crates/mmt-layer/Cargo.toml"]);
  const proof = run([bun, join(import.meta.dir, "compiled-proof.ts")], true);
  const transcript = /^Evidence (.+)$/m.exec(proof)?.[1];
  if (!transcript) throw Error("Missing compiled proof directory");
  run([bun, join(import.meta.dir, "dispatch-proof.ts"), transcript]);
  run([bun, join(import.meta.dir, "layer-check.ts")]);
}
