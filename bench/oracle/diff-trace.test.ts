import { describe, expect, test } from "bun:test";
import { mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { drillTarget } from "./diff-trace.ts";
import { compare, parseSites, sameValue } from "./difftrace/compare.ts";
import { findJdk } from "./mc-inputs.ts";

const sites = parseSites([
  "1\tm\ta/Game.run()V\t\t0",
  "2\tr\ta/Game.run()V\ta/Lib.size()I\t4",
  "3\tm\ta/Table.<clinit>()V\t\t0",
  "4\tr\ta/Table.<clinit>()V\ta/Lib.load()V\t2",
  "5\tr\ta/Game.run()V\tjava/lang/System.nanoTime()J\t5",
  "6\tm\ta/Key.hashCode()I\t\t0",
  "7\tr\ta/Game.run()V\ta/Lib.name()Ljava/lang/String;\t6",
  "8\tr\ta/Game.run()V\ta/Lib.make()V\t7",
].join("\n"));

const stream = (...lines: string[]) => lines.map((l) => `mmt ${l}`);
const base = stream("e I1", "r I2 I3", "r I5 J100", "r I7 sdirt", "x I1");

describe("diff-trace comparison", () => {
  test("equal runs agree, and clocks and identities do not count", () => {
    const other = stream("e I1", "r I2 I3", "r I5 J999", "r I7 sdirt", "x I1");
    expect(compare(base, other, sites).divergence).toBeNull();
    expect(sameValue("oa/Block", "oa/Item")).toBe(false);
    expect(sameValue("ojava/util/ImmutableCollections$ListN", "o")).toBe(true);
  });

  test("names the first different value and the call it came from", () => {
    const d = compare(base, stream("e I1", "r I2 I4", "r I5 J1"), sites).divergence!;
    expect(d.kind).toBe("value");
    expect([d.hotspot!.value, d.blood!.value]).toEqual(["I3", "I4"]);
    expect(drillTarget(compare(base, stream("e I1", "r I2 I4"), sites), sites, [])).toBe("a/Lib.size()I");
  });

  test("a stream that ends early names what Blood was inside", () => {
    const hotspot = stream("e I1", "r I2 I3", "v I8", "x I1");
    const result = compare(hotspot, stream("e I1", "r I2 I3"), sites);
    expect(result.divergence!.kind).toBe("stopped");
    expect(drillTarget(result, sites, [])).toBe("a/Lib.make()V");
    // A class Blood says it cannot load is the finding itself: rewriting it would hand Blood a copy and hide it.
    expect(drillTarget(result, sites, [], "PROBE_RESULT: ClassNotFound(a/Lib)")).toBeNull();
  });

  test("tolerates a class initializing earlier on one side, and hash callbacks a different map makes", () => {
    const hotspot = stream("e I1", "r I2 I3", "e I3", "v I4", "x I3", "r I7 sdirt", "x I1");
    const blood = stream("e I1", "e I6", "x I6", "r I2 I3", "r I7 sdirt", "x I1");
    const result = compare(hotspot, blood, sites);
    expect(result.divergence).toBeNull();
    expect(result.skewCount).toBe(1);
  });

  test("a caught exception unwinds to the method that catches it", () => {
    const s = parseSites("1\tm\ta/A.run()V\t\t0\n2\tm\ta/A.boom()V\t\t0\n3\tc\ta/A.run()V\t\t9");
    const a = stream("e I1", "e I2", "c I3 ojava/lang/IllegalStateException", "x I1");
    const b = stream("e I1", "e I2", "c I3 ojava/lang/NullPointerException", "x I1");
    expect(compare(a, a, s).divergence).toBeNull();
    expect(compare(a, b, s).divergence!.kind).toBe("value");
  });
});

let jdk: string | null = null;
try {
  jdk = findJdk((major) => major >= 24);
} catch {
  jdk = null;
}

describe.skipIf(!jdk)("diff-trace on a real JVM (JDK 24+)", () => {
  test("rewritten classes report a changed value at the exact call", async () => {
    const dir = mkdtempSync(join(tmpdir(), "mmt-difftrace-"));
    try {
      const here = join(import.meta.dir, "difftrace");
      const run = (argv: string[], input?: string) => {
        const r = Bun.spawnSync(argv, { stdin: input === undefined ? undefined : Buffer.from(input), stderr: "pipe" });
        if (r.exitCode !== 0) throw new Error(r.stderr.toString() + r.stdout.toString());
        return r.stdout.toString();
      };
      const bin = (name: string) => join(jdk!, "bin", name);
      writeFileSync(join(dir, "Demo.java"), `public class Demo {
  static int limit() { return Integer.getInteger("demo.limit", 3); }
  public static void main(String[] args) {
    long total = 0;
    for (int i = 0; i < limit(); i++) total += i;
    try { Object.class.getMethod("nope"); } catch (NoSuchMethodException e) { total++; }
    System.out.println(total);
  }
}`);
      run([bin("javac"), "-d", join(dir, "classes"), join(dir, "Demo.java")]);
      run([bin("jar"), "--create", "--file", join(dir, "in.jar"), "-C", join(dir, "classes"), "."]);
      mkdirSync(join(dir, "sink"));
      run([bin("javac"), "--patch-module", `java.base=${here}`, "-d", join(dir, "sink"), join(here, "MmtTrace.java")]);
      const reply = run([bin("java"), join(here, "Instrument.java"), "--jdk", jdk!],
        `--sites\t${join(dir, "sites.tsv")}\t--jar\t${join(dir, "in.jar")}=${join(dir, "out.jar")}\n`);
      expect(reply.trim()).toBe("ok");

      const trace = (name: string, ...props: string[]) => {
        const out = join(dir, name);
        const printed = run([bin("java"), `--patch-module=java.base=${join(dir, "sink")}`, "-Xshare:off", "-Xverify:all",
          `-Dmmt.trace=${out}`, ...props, "-cp", join(dir, "out.jar"), "Demo"]);
        return { printed: printed.trim(), lines: readFileSync(out, "utf8").split("\n") };
      };
      const map = parseSites(readFileSync(join(dir, "sites.tsv"), "utf8"));
      const first = trace("a.trace");
      const same = trace("b.trace");
      const changed = trace("c.trace", "-Ddemo.limit=4");
      expect(first.printed).toBe("4");
      expect(compare(first.lines, same.lines, map).divergence).toBeNull();
      const d = compare(first.lines, changed.lines, map).divergence!;
      expect(map.get(d.hotspot!.site)!.what).toContain("java/lang/Integer.getInteger");
    } finally {
      rmSync(dir, { recursive: true, force: true });
    }
  }, 180_000);
});
