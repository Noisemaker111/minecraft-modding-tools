import { validateEnum } from "./enum-values.ts";
import { expect, test } from "bun:test";
import { mkdirSync, mkdtempSync, readFileSync, rmSync, unlinkSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";

const home = process.env.MCHYPER_JDK;
const tool = (name: string) => home ? join(home, "bin", name + (process.platform === "win32" ? ".exe" : "")) : name;

test.skipIf(!home && (!Bun.which("javac") || !Bun.which("java")))("runtime callers see annotation removal and channel mutations", () => {
  const cwd = mkdtempSync(join(tmpdir(), "mmt-runtime-"));
  const run = (command: string, ...args: string[]) => {
    const result = Bun.spawnSync([tool(command), ...args], {cwd});
    if (!result.success) throw Error(result.stderr.toString());
    return result.stdout.toString().trim().split(/\r?\n/);
  };
  try {
    const sources = ["HeapShortCalls", "ChannelCalls"].map(name => join(import.meta.dir, "parity", name + ".java"));
    run("javac", "-proc:none", "-d", cwd, ...sources);
    const before = run("java", "-cp", cwd, "HeapShortCalls");
    expect(before.slice(0, 2)).toEqual(["9", "13"]);
    for (const name of ["Gone", "Missing"]) unlinkSync(join(cwd, name + ".class"));
    const after = run("java", "-cp", cwd, "HeapShortCalls");
    expect(after.slice(0, 2)).toEqual(["7", "11"]);
    expect(after.slice(2)).toEqual(before.slice(2));
    expect(after.at(-1)).toBe("4660");
    mkdirSync(join(cwd, "config"));
    const rows = run("java", "-Dstdout.encoding=UTF-8", "-cp", cwd, "ChannelCalls", cwd);
    expect(rows.map(row => row.split("\t")[0])).toEqual(["created", "written", "seeked", "ordered"]);
    expect(rows.every(row => !row.includes("\t!"))).toBe(true);
    expect(rows[2]).toContain("NonWritableChannelException");
    expect([...readFileSync(join(cwd, "config", "seek.bin"))]).toEqual([8, 9, 3, 6]);
    expect(rows[3]).toBe("ordered\t" + readFileSync(join(cwd, "config", "keys.txt"), "utf8"));
  } finally {
    rmSync(cwd, {recursive:true, force:true});
  }
}, 30000);

test("enum evidence requires a negative control and preserves the original sequence", () => {
  const names = ["A", "B", "C"];
  const old = ["VALUE A 0 a", "VALUE B 1 b"];
  const before = [...old, "ABSENT C"];
  const after = [...old, "VALUE C 2 c"];
  expect(validateEnum(names, before, after)).toEqual({original: old, values: after});
  expect(() => validateEnum(names, old, after)).toThrow();
  expect(() => validateEnum(names, before, old)).toThrow();
  expect(() => validateEnum(names, before, [old[1], old[0], after[2]])).toThrow();
  expect(() => validateEnum(names, before, [old[0], "VALUE B 1 changed", after[2]])).toThrow();
  expect(() => validateEnum(names, before, [...old, "VALUE C 4 c"])).toThrow();
  expect(() => validateEnum(["A", "B", "B"], before, after)).toThrow();
});
