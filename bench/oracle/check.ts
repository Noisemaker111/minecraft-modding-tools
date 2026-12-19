import { join } from "node:path";
import { workspace } from "./workspace.ts";

// One reference, three executors. Keep the transcript and pass the exact
// directory to Horizon instead of guessing from the latest run on disk.
function run(args: string[], capture = false) {
  const p = Bun.spawnSync([process.execPath, ...args], {
    cwd: workspace.mmt, stdout: capture ? "pipe" : "inherit", stderr: "inherit",
  });
  const text = capture ? p.stdout.toString() : "";
  if (capture) process.stdout.write(text);
  if (!p.success) process.exit(p.exitCode ?? 1);
  return text;
}
if (Bun.argv.length > 3 || (Bun.argv[2] && Bun.argv[2] !== "--offline")) {
  throw Error("Usage: mmt dev oracle check [--offline]");
}
run(["test", "./bench/oracle"]);
if (Bun.argv[2] !== "--offline") {
  const proof = run([join(import.meta.dir, "compiled-proof.ts")], true);
  const transcript = /^Evidence (.+)$/m.exec(proof)?.[1];
  if (!transcript) throw Error("Missing compiled proof directory");
  run([join(import.meta.dir, "dispatch-proof.ts"), transcript]);
  run([join(import.meta.dir, "layer-check.ts")]);
}
