import { workspace } from "./workspace.ts";
import assert from "node:assert/strict";
import { neoClasspath } from "./parity/neo-classpath.ts";
import { homedir } from "node:os";
import { delimiter, join, resolve } from "node:path";

const run = resolve(process.argv[2] ?? "");
const verified = await Bun.file(join(run, "verified.json")).json();
assert.equal(verified.pins["server.jar"], "59353fb40c36d304f2035d51e7d6e6baa98dc05c");
const install = resolve(process.argv[3] ?? join(homedir(), "curseforge/minecraft/Install"));
const cp = await neoClasspath(install, run);
const stock = Bun.spawnSync(["java", "-cp", cp.join(delimiter), join(import.meta.dir, "parity/StockChannels.java")],
  {cwd:run, stdout:"pipe", stderr:"pipe"});
assert.ok(stock.success, stock.stderr.toString());
const vectors = stock.stdout.toString().split(/\r?\n/).filter(line => line.startsWith("VECTOR "));
assert.equal(vectors.length, 23);
const path = join(run, "channels.tsv");
await Bun.write(path, vectors.join("\n") + "\n");
const rust = Bun.spawnSync(["cargo", "run", "--locked", "-q", "-p", "horizon-mmt-net", "--example",
  "stock_channels", "--", path], {cwd:workspace.client, stdout:"pipe", stderr:"pipe"});
assert.ok(rust.success, rust.stderr.toString());
console.log(rust.stdout.toString().trim());
