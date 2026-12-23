import { join } from "node:path";
import { workspace } from "./workspace.ts";

const commands = [
  "blood-compat", "blood-replay",
  "api-demand", "api-path", "api-bench", "api-parity", "compiled-proof", "dispatch-proof", "enum-proof",
  "registry-proof", "registry-calls", "configuration-proof", "menu-proof", "stock-reopen",
  "neoforge-reference", "neoforge-wire", "neoforge-replay", "channel-proof", "frozen-proof",
  "play-codecs", "oracle-diff", "compare", "verify-inputs", "layer-check", "check",
];

const [name, ...args] = Bun.argv.slice(2);
if (!name || ["--help", "-h", "help"].includes(name)) {
  console.log("mmt dev oracle COMMAND [args]\n" + commands.join("  ") +
    "\nSee bench/oracle/README.md for Blood + Java oracle workflows, prerequisites and evidence.");
  process.exit(0);
}
if (!commands.includes(name)) {
  console.error("Unknown Minecraft comparison", name);
  process.exit(2);
}
const result = Bun.spawnSync([process.execPath, join(import.meta.dir, name + ".ts"), ...args], {
  stdin: "inherit", stdout: "inherit", stderr: "inherit",
  env: {
    ...process.env,
    MMT_ROOT: workspace.mmt,
    MC_HYPER_ROOT: workspace.server,
    MC_CLIENT_HYPER_ROOT: workspace.client,
    HORIZON_ROOT: workspace.client,
  },
});
process.exit(result.exitCode ?? 1);
