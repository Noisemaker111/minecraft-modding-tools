import { resolve } from "node:path";
import { pathToFileURL } from "node:url";

const mmt = resolve(import.meta.dir, "../..");
export const workspace = {
  mmt,
  server: resolve(process.env.MC_HYPER_ROOT ?? resolve(mmt, "../mc-hyper")),
  client: resolve(process.env.HORIZON_ROOT ?? resolve(mmt, "../mc-client-hyper")),
};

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
