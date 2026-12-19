// Apply the pinned NeoForge loader to a patched enum, then compare fresh JVMs.
import assert from "node:assert/strict";
import { mkdtempSync } from "node:fs";
import { basename, delimiter, dirname, join, resolve } from "node:path";
import { validateEnum } from "./enum-values.ts";
import { workspace } from "./workspace.ts";

const [previous, patched, owner, ...ids] = Bun.argv.slice(2);
assert(ids.length && new Set(ids).size === ids.length && /^[\w$]+(?:\/[\w$]+)+$/.test(owner),
  "enum-proof CONSTRUCTOR_RUN PATCHED_GAME_JAR INTERNAL_NAME ARCHIVE_ID...");
const input = (name: string) => Bun.file(resolve(previous, name)).text();
const rows = (value: string) => value.trimEnd().split(/\r?\n/).map(l => l.split("\t"));
const digest = (value: string | Uint8Array) => new Bun.CryptoHasher("sha256").update(value).digest("hex");
const verify = async ([hash, path]: string[]) => {
  assert.equal(digest(await Bun.file(path).bytes()), hash, path);
  return resolve(path);
};
const receipt = JSON.parse(await input("report.json"));
const libs = await input("libraries.tsv"), manifest = await input("inputs.tsv");
assert.equal(digest(libs), receipt.libraryDigest);
assert.equal(digest(manifest), receipt.inputDigest);
const [gamePin] = rows(await input("declarations.tsv"));
assert.equal(gamePin[0], receipt.declarationDigest);
const mapped = await verify(gamePin);
const patch = resolve(patched);
const patchHash = digest(await Bun.file(patch).bytes());
assert.equal(patchHash, "374997701b28d3c9374d5dd5fa8bdd96e4143a6786ccba660246b4451a0be23d",
  "Select the verified NeoForge 21.1.268 patched client jar");
const libraries = [];
for (const row of rows(libs)) libraries.push(await verify(row));
const providers = [];
for (const id of ids) {
  const row = rows(manifest).find(r => r[0] === id);
  assert(row, "Unknown archive " + id);
  providers.push(await verify(row.slice(1)));
}
const base = libraries.find(p => basename(p) === "java.base.jmod");
assert(base, "Missing pinned JDK");
const bin = resolve(dirname(base), "../bin");
const cwd = mkdtempSync(join(workspace.server, ".runs/enum-proof-"));
const result = join(cwd, "result");
const cp = [cwd, patch, mapped, ...libraries, ...providers].join(delimiter);
function run(name: string, ...args: string[]) {
  const p = Bun.spawnSync([join(bin, name + (process.platform === "win32" ? ".exe" : "")), ...args], {cwd});
  if (!p.success) throw Error(p.stderr.toString() + p.stdout.toString());
  return p.stdout.toString().split(/\r?\n/);
}
run("javac", "-proc:none", "-classpath", cp, "-d", cwd, join(import.meta.dir, "parity/EnumTransform.java"));
const fields = run("java", "-cp", cp, "EnumTransform", owner, result, ...providers)
  .filter(line => line.startsWith("FIELD ")).map(line => line.slice(6));
assert(fields.length > 0);
const negative = run("java", "-cp", cp, "EnumRead", owner, fields.at(-1)!);
const {original, values} = validateEnum(fields, negative, run("java", "-cp", result + delimiter + cp, "EnumRead", owner));
const classDigest = digest(await Bun.file(join(result, owner + ".class")).bytes());
const proof = {owner, ids, patchHash, classDigest, original, values, inputDigest:receipt.inputDigest,
  libraryDigest:receipt.libraryDigest, declarationDigest:receipt.declarationDigest};
await Bun.write(join(cwd, "enum.json"), JSON.stringify(proof, null, 2));
console.log(values.join("\n"));
console.log("Evidence", cwd);
