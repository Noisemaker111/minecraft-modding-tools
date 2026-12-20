import { checkContracts, replayClasses } from "./evidence.ts";
import { workspace } from "./workspace.ts";
// Replay a verified compiled-proof run without launching Minecraft or a JVM per call.
import assert from "node:assert/strict";
import { mkdtempSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join, resolve } from "node:path";

const root = workspace.client;
const runs = Bun.argv.slice(2).map(arg => resolve(arg));
assert(runs.length, "bun tools/hyper/dispatch-proof.ts COMPILED_RUN [...]");
const build = Bun.spawnSync(["cargo", "test", "--locked", "-p", "horizon-mmt-runtime", "--lib",
  "--no-run", "--message-format=json"], { cwd: root });
assert(build.success, build.stderr.toString() + build.stdout.toString());
const program = build.stdout.toString().trim().split(/\r?\n/).map(row => JSON.parse(row))
  .find(item => item.target?.name === "horizon_mmt_runtime" && item.executable)?.executable;
assert(program, "Missing runtime test binary");

for (const run of runs) {
  const receipt = await Bun.file(join(run, "replay.json")).json();
  if ("inputs" in receipt) checkContracts(receipt.inputs);
  else console.warn("Legacy transcript without version contract hashes. Checking compiled calls only.");
  const cases = await Bun.file(join(run, "calls.tsv")).bytes();
  assert.equal(new Bun.CryptoHasher("sha256").update(cases).digest("hex"), receipt.oracleSha256);
  const expected = receipt.stockCalls + receipt.fixtureCalls + (receipt.predicateCalls ?? 0);
  assert(Number.isSafeInteger(expected) && expected > 0);
  assert.equal(new TextDecoder().decode(cases).trimEnd().split(/\r?\n/).length, expected, "Transcript length");
  const classes = join(run, "classes");
  const actual = replayClasses(classes);
  if ("classes" in receipt) assert.deepEqual(actual, receipt.classes, "Compiled replay classes changed");
  else console.warn("Legacy transcript without class hashes");
  const files = Object.keys(actual);
  const temp = mkdtempSync(join(tmpdir(), "horizon-replay-"));
  try {
    function pack(name: string, entries: string[]) {
      const path = join(temp, name + ".jar");
      const p = Bun.spawnSync(["jar", "cf", path, ...entries], { cwd: classes });
      assert(p.success, p.stderr.toString());
      return path;
    }
    const jar = pack("calls", files);
    function replay(file: string, input = jar, failure?: RegExp) {
      const p = Bun.spawnSync([program, "--ignored", "--exact", "dispatch::compiled_transcript", "--nocapture"], {
        cwd: root,
        env: { ...process.env, HORIZON_PROBE_JAR: input, HORIZON_PROBE_CASES: join(run, file + ".tsv") },
      });
      const log = p.stdout.toString() + p.stderr.toString();
      assert.equal(p.success, !failure, log);
      if (failure) assert.match(log, failure);
      else {
        assert(log.includes("matched " + expected + " compiled calls"), log);
        console.log(receipt.side, log.split(/\r?\n/).filter(s => /^(matched |compiled methods=)/.test(s)).join(", "));
      }
    }
    replay("calls");
    replay("wrong-return", jar, /first mismatch/);
    replay("wrong-exception", jar, /first mismatch/);
    replay("wrong-trace", jar, /state mismatch/);
    if (receipt.controls.includes("repeated comparison")) replay("repeated-comparison", jar, /state mismatch/);
    if (receipt.controls.includes("repeated factory")) replay("repeated-factory", jar, /state mismatch/);
    if (receipt.controls.includes("aliased copy")) replay("aliased-copy", jar, /state mismatch/);
    if (receipt.stockCalls) replay("wrong-receiver", jar, /state mismatch/);
    if (receipt.controls.includes("wrong stack")) replay("wrong-stack", jar, /first mismatch/);
    if (receipt.controls.includes("wrong sound")) replay("wrong-sound", jar, /first mismatch/);
    if (receipt.controls.includes("wrong default")) replay("wrong-default", jar, /state mismatch/);
    if (receipt.controls.includes("repeated path")) replay("repeated-path", jar, /state mismatch/);
    if (receipt.controls.includes("wrong block")) replay("wrong-block", jar, /first mismatch/);
    if (receipt.controls.includes("wrong key")) replay("wrong-key", jar, /first mismatch/);
    if (receipt.controls.includes("wrong tag")) replay("wrong-tag", jar, /state mismatch/);
    if (receipt.controls.includes("wrong property")) replay("wrong-property", jar, /first mismatch/);
    if (receipt.controls.includes("wrong registry")) replay("wrong-registry", jar, /first mismatch/);
    if (receipt.controls.includes("wrong location")) replay("wrong-location", jar, /first mismatch/);
    if (receipt.controls.includes("wrong payload")) replay("wrong-payload", jar, /first mismatch/);
    if (receipt.controls.includes("repeated callback")) replay("repeated-callback", jar, /state mismatch/);
    if (receipt.controls.includes("wrong predicate")) replay("wrong-predicate", jar, /first mismatch/);
    const incomplete = pack("missing", files.filter(name => name !== "StateFixture$Provider.class"));
    replay("missing-provider", incomplete, /(?:ClassNotFound|MethodNotFound).*StateFixture\$Provider/);
    if (receipt.controls.includes("missing null target")) {
      const missingTarget = pack("missing-null-target", files.filter(name => name !== "StateFixture$Cell.class"));
      replay("missing-null-target", missingTarget, /(?:ClassNotFound|MethodNotFound).*StateFixture\$Cell/);
    }
    console.log("Rejected changed results, exception, state and missing provider");
  } finally {
    rmSync(temp, { recursive: true, force: true });
  }
}
