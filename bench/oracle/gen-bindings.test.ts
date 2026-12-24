import { describe, expect, test } from "bun:test";
import { mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { emitC, needsEnv, parseDesc, shapeOf, type Binding } from "./bindings/codegen.ts";
import { joinRows, parseHits, subsystemOf, type Census } from "./gen-bindings.ts";
import { findJdk, minecraftMarkers } from "./mc-inputs.ts";

const binding = (over: Partial<Binding>): Binding => ({
  owner: "org/lwjgl/x/X", name: "f", desc: "()V", kind: "fnptr", symbol: "f", cdesc: "()V",
  pointers: 0, byMods: false, reachable: true, callSites: 1, chain: "", ...over,
});

describe("gen-bindings", () => {
  test("descriptors become C signatures", () => {
    expect(parseDesc("(I[FLjava/lang/String;J)Z")).toEqual({ params: ["I", "P", "P", "J"], ret: "Z" });
    expect(shapeOf(binding({ kind: "jni", cdesc: "(FD)F" }))).toBe("N(FD)F");
    expect(needsEnv(binding({ kind: "jni", desc: "(J[I)V" }))).toBe(true);
    expect(needsEnv(binding({ kind: "jni", desc: "(JIJ)J" }))).toBe(false);
  });

  test("join keeps what the game hit even when the static walk missed it", () => {
    const census = { natives: [], lwjgl: [binding({ reachable: false })] } as unknown as Census;
    const hits = parseHits("#phase\t2\njdk/internal/misc/Unsafe\tputInt\t(JI)V\t1\t7\t1\t2\t3\n");
    const { rows, missed } = joinRows(census, hits, (_, name) => name !== "putInt");
    expect(missed).toEqual(["jdk/internal/misc/Unsafe.putInt(JI)V"]);
    expect(rows).toHaveLength(1);
    expect(rows[0]).toMatchObject({ subsystem: "jdk-unsafe", inBlood: false });
    expect(subsystemOf("org/lwjgl/system/JNI")).toBe("lwjgl-core");
    expect(subsystemOf("org/lwjgl/util/freetype/FreeType")).toBe("freetype");
  });

  test("markers read past the mapping file's comment lines", () => {
    const map = "net.minecraft.client.Minecraft -> fgo:\n# {\"fileName\":\"x\"}\n    void run() -> f\n# {}\n    864:907:void runTick(boolean) -> c\nnet.minecraft.Other -> a:\n";
    expect(minecraftMarkers(map)).toEqual({ init: "fgo.<init>", loop: "fgo.c" });
    expect(minecraftMarkers(null).loop).toBe("net/minecraft/client/Minecraft.runTick");
  });

  test.skipIf(!Bun.which("cc") || process.platform !== "linux")("the generated table makes real C calls", async () => {
    const { dlopen, ptr } = await import("bun:ffi");
    const dir = mkdtempSync(join(tmpdir(), "mmt-bindings-"));
    try {
      const rows = [
        binding({ name: "labs", desc: "(J)J", cdesc: "(J)J", symbol: "labs" }),
        binding({ name: "fabsf", desc: "(F)F", cdesc: "(F)F", symbol: "fabsf" }),
        binding({ owner: "org/lwjgl/system/JNI", name: "invokePP", desc: "(JJ)J", cdesc: "(J)J", kind: "dyncall", symbol: "" }),
      ];
      writeFileSync(join(dir, "t.c"), emitC(rows).source);
      const so = join(dir, "t.so");
      const cc = Bun.spawnSync(["cc", "-std=c11", "-shared", "-fPIC", join(dir, "t.c"), "-o", so, "-ldl", "-lm"], { stderr: "pipe" });
      expect(cc.stderr.toString()).toBe("");
      const { symbols } = dlopen(so, {
        mmt_add_library: { args: ["ptr", "usize"], returns: "i32" },
        mmt_find: { args: ["ptr", "usize"], returns: "u32" },
        mmt_proc: { args: ["ptr", "usize"], returns: "u64" },
        mmt_call: { args: ["u32", "u64", "ptr", "usize"], returns: "u64" },
        mmt_failed: { args: [], returns: "i32" },
      });
      for (const lib of ["libc.so.6", "libm.so.6"]) {
        const name = Buffer.from(lib);
        expect(symbols.mmt_add_library(ptr(name), name.length)).toBe(0);
      }
      const call = (key: string, args: bigint[]) => {
        const k = Buffer.from(key);
        const id = symbols.mmt_find(ptr(k), k.length);
        expect(id).toBeGreaterThan(0);
        const out = symbols.mmt_call(id, 0n, ptr(new BigUint64Array(args)), args.length);
        expect(symbols.mmt_failed()).toBe(0);
        return BigInt(out);
      };
      expect(call("org/lwjgl/x/X.labs(J)J", [BigInt.asUintN(64, -41n)])).toBe(41n);
      const bits = (f: number) => BigInt(new Uint32Array(new Float32Array([f]).buffer)[0]);
      expect(call("org/lwjgl/x/X.fabsf(F)F", [bits(-2.5)])).toBe(bits(2.5));
      // A JNI invoker's last argument is the function to call.
      const strlen = Buffer.from("labs");
      const fn = BigInt(symbols.mmt_proc(ptr(strlen), strlen.length));
      expect(call("org/lwjgl/system/JNI.invokePP(JJ)J", [BigInt.asUintN(64, -7n), fn])).toBe(7n);
    } finally {
      rmSync(dir, { recursive: true, force: true });
    }
  });
});

let jdk: string | null = null;
try {
  jdk = findJdk((major) => major >= 24);
} catch {
  jdk = null;
}

describe.skipIf(!jdk)("census on real classfiles (JDK 24+)", () => {
  test("finds reachable natives through dispatch and lambdas, and reads LWJGL's bindings from its bytecode", () => {
    const dir = mkdtempSync(join(tmpdir(), "mmt-census-"));
    try {
      const src = join(dir, "src");
      const write = (path: string, text: string) => {
        mkdirSync(join(src, path, ".."), { recursive: true });
        writeFileSync(join(src, path), text);
        return join(src, path);
      };
      const files = [
        write("org/lwjgl/system/JNI.java", "package org.lwjgl.system; public class JNI { public static native int invokeI(int a, long fn); }"),
        write("org/lwjgl/demo/Demo.java", `package org.lwjgl.demo; import org.lwjgl.system.JNI;
public class Demo {
  public static final class Functions { public static final long Open = load("demoOpen"); static long load(String n) { return n.length(); } }
  public static int demoOpen(int flags) { long f = Functions.Open; return JNI.invokeI(flags, f); }
  public static native void ndemoFill(long address);
  public static native void unused();
}`),
        write("Main.java", `public class Main {
  interface Shape { void draw(); }
  static final class Used implements Shape { public void draw() { org.lwjgl.demo.Demo.demoOpen(1); } }
  static final class Never implements Shape { public void draw() { org.lwjgl.demo.Demo.unused(); } }
  public static void main(String[] args) { Shape s = new Used(); s.draw(); Runnable r = () -> org.lwjgl.demo.Demo.ndemoFill(0); r.run(); }
}`),
      ];
      const sh = (argv: string[]) => {
        const r = Bun.spawnSync(argv, { stderr: "pipe" });
        if (r.exitCode !== 0) throw new Error(r.stderr.toString());
      };
      sh([join(jdk!, "bin", "javac"), "-d", join(dir, "classes"), ...files]);
      sh([join(jdk!, "bin", "jar"), "--create", "--file", join(dir, "app.jar"), "-C", join(dir, "classes"), "."]);
      sh([join(jdk!, "bin", "java"), join(import.meta.dir, "bindings", "Census.java"), "--jdk", jdk!, "--jar", join(dir, "app.jar"),
        "--main", "Main", "--out", join(dir, "census.json")]);
      const census = JSON.parse(readFileSync(join(dir, "census.json"), "utf8")) as Census;
      const by = (name: string) => census.lwjgl.find((b) => b.name === name)!;
      expect(by("demoOpen")).toMatchObject({ kind: "fnptr", symbol: "demoOpen", cdesc: "(I)I", reachable: true });
      expect(by("ndemoFill")).toMatchObject({ kind: "jni", reachable: true });
      expect(by("unused").reachable).toBe(false);
      expect(census.natives.some((n) => n.owner === "java/lang/Object" && n.name === "hashCode")).toBe(true);
    } finally {
      rmSync(dir, { recursive: true, force: true });
    }
  }, 180_000);
});
