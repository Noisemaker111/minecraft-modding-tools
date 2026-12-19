import { workspace } from "./workspace.ts";
import { neoClasspath } from "./parity/neo-classpath";
import { join, resolve, delimiter } from "node:path";
import { homedir } from "node:os";
import { mkdtempSync } from "node:fs";
import assert from "node:assert/strict";

const root = workspace.server;
const cp=await neoClasspath(join(homedir(),"curseforge/minecraft/Install"),resolve(process.argv[2]));
const manifest=await Bun.file(join(workspace.client,"fixtures/golden/tier1/manifest.json")).json();
for (const entry of manifest.jars) {
  const jar=resolve(process.argv[3],entry.file);
  assert.equal(new Bun.CryptoHasher("sha256").update(await Bun.file(jar).bytes()).digest("hex"),entry.sha256);
  cp.push(jar);
}
const cwd=mkdtempSync(join(root,".runs/play-codecs-"));
console.log(cwd);
const result=Bun.spawnSync(["java","-cp",cp.join(delimiter),join(import.meta.dir, "parity/StockPlay.java"),resolve(process.argv[4])],{cwd,stdout:"inherit",stderr:"inherit"});
assert.equal(result.exitCode,0);
const file=join(cwd,"play.json");
const rows=await Bun.file(file).json();
assert.equal(rows.length,12);
assert.equal(new Set(rows.map((r:{id:string})=>r.id)).size,12);
console.log("Java verified",rows.length,"decodes and truncation controls,",rows.filter((r:{stockReencoded:boolean})=>r.stockReencoded).length,"re-encodes");
const rust=Bun.spawnSync(["cargo","run","--locked","-q","-p","horizon-mmt-net","--example","play_codecs","--",file,join(cwd,"rust.json")],{cwd:workspace.client,stdout:"inherit",stderr:"inherit"});
assert.equal(rust.exitCode,0);
const verify=Bun.spawnSync(["java","-cp",cp.join(delimiter),join(import.meta.dir, "parity/StockPlay.java"),resolve(process.argv[4]),join(cwd,"rust.json")],{cwd,stdout:"inherit",stderr:"inherit"});
assert.equal(verify.exitCode,0);
console.log("Stock decoded all Horizon replies with identical fields and no trailing data");

// Java independently verified all fields above. Keep permitted differences
// visible rather than counting those replies as byte-identical.
const replies = await Bun.file(join(cwd, "rust.json")).json();
const wireDifferences = rows.filter((row: {id:string, hex:string}) => replies[row.id] !== row.hex)
  .map((row: {id:string}) => row.id);
assert.deepEqual(Object.keys(replies).sort(), rows.map((r: {id:string}) => r.id).sort());
// A correct decoder must consume the complete body. Exercise this on the
// actual return path so an ignored Rust result cannot turn into a pass.
const changed = join(cwd, "trailing-byte.json");
const id = rows[0].id;
await Bun.write(changed, JSON.stringify({...replies, [id]: replies[id] + "00"}));
const control = Bun.spawnSync(["java", "-cp", cp.join(delimiter), join(import.meta.dir,"parity/StockPlay.java"),
  resolve(process.argv[4]), changed], {cwd});
assert(!control.success && control.stderr.toString().includes("AssertionError: " + id + " trailing bytes"),
  "Java failed to reject the extra byte at the expected message");
const report = {trailingByteRejected:id, decoded: rows.length, exact: rows.length - wireDifferences.length, wireDifferences};
await Bun.write(join(cwd, "comparison.json"), JSON.stringify(report, null, 2));
console.log(report);
