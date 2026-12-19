// Prove that both real consumers notice a change in each version contract.
// Use a disposable copy so neither a concurrent test nor MMT sees our edits.
import assert from "node:assert/strict";
import { copyFileSync, cpSync, mkdirSync, mkdtempSync, readFileSync, readdirSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { contracts, hash } from "./evidence.ts";
import { workspace, localLayer } from "./workspace.ts";

function build(cwd: string, pkg: string) {
  const result = Bun.spawnSync(["cargo", ...localLayer(), "build", "--locked", "--message-format=json",
    "-p", pkg, "--example", "registry_probe"], {cwd});
  assert(result.success, result.stderr.toString() + result.stdout.toString().slice(-2000));
  const artifact = result.stdout.toString().trim().split(/\r?\n/).map(line => JSON.parse(line))
    .find(row => row.target?.name === "registry_probe" && row.executable);
  assert(artifact, "Missing registry_probe for " + pkg);
  return artifact.executable as string;
}

const programs = [build(workspace.server, "mchyper-mmt"), build(workspace.client, "horizon-mmt-net")];
const temp = mkdtempSync(join(tmpdir(), "mmt-layer-check-"));
const knowledge = join(temp, "knowledge");
const fixture = join(knowledge, "registry-1.21.1.json");

function probe() {
  const results = programs.map(program => {
    const p = Bun.spawnSync([program, fixture], {cwd:temp, env:{...process.env, MMT_ROOT:temp}});
    assert(p.success, p.stderr.toString());
    return JSON.parse(p.stdout.toString());
  });
  assert.deepEqual(results[0], results[1], "Rust consumers disagree");
  const first = results[0];
  assert.equal(first.fixture, hash(readFileSync(fixture)));
  assert.equal(first.protocol, 767);
  assert.equal(first.wire, 300);
  assert.match(first.mmt, /^[a-f0-9]{64}$/);
  return first.mmt;
}

try {
  mkdirSync(knowledge);
  const source = join(workspace.mmt, "knowledge");
  for (const name of readdirSync(source).filter(f => f.endsWith(".json")))
    copyFileSync(join(source, name), join(knowledge, name));
  cpSync(join(workspace.mmt, "coverage/changes"), join(temp, "coverage/changes"), {recursive:true});
  const original = probe();
  const observed = new Set([original]);
  for (const name of Object.keys(contracts(temp))) {
    const path = join(knowledge, name);
    const bytes = readFileSync(path);
    const body = JSON.parse(bytes.toString());
    // Keep the item under test valid. The aggregate must still notice this
    // input edit, even if the runtime only reads one field from that file.
    body["mmt:control"] = "minecraft:stone";
    writeFileSync(path, JSON.stringify(body));
    const changed = probe();
    assert(!observed.has(changed), "Unchanged runtime fingerprint for " + name);
    observed.add(changed);
    writeFileSync(path, bytes);
  }
  assert.equal(probe(), original, "Restoring inputs must restore the initial fingerprint");
  console.log("Local MMT layer matched in both Rust probes. Distinct contract changes:", observed.size - 1);
} finally {
  rmSync(temp, {recursive:true, force:true});
}
