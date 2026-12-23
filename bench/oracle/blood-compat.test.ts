import { describe, expect, test } from "bun:test";
import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import {
  buildGapMatrixAndBatches,
  classifyBlocker,
  formatReport,
  loadPackLoaderKnowledge,
  parseArgs,
  parseBloodClientOutput,
  parseBloodJvmOutput,
  scanClassConstantPoolFamilies,
  scanPackDirectory,
  type BloodCompatReport,
  type PackCompatRow,
} from "./blood-compat.ts";
import {
  diffSymbolsAgainstBlood,
  extractSymbolsFromBloodText,
  parseClassExternalMethodRefs,
  type BloodSymbolIndex,
} from "./blood-symbols.ts";
import { parseHotSpotTrace } from "./hotspot-trace.ts";

/** Build a tiny valid uncompressed ZIP archive containing the given entries. */
function buildStoredZip(entries: { name: string; data: Buffer }[]): Buffer {
  const localParts: Buffer[] = [];
  const centralParts: Buffer[] = [];
  let offset = 0;
  for (const e of entries) {
    const nameBuf = Buffer.from(e.name, "utf8");
    const lh = Buffer.alloc(30 + nameBuf.length);
    lh.writeUInt32LE(0x04034b50, 0);
    lh.writeUInt16LE(20, 4);
    lh.writeUInt16LE(0, 8);
    lh.writeUInt32LE(e.data.length, 18);
    lh.writeUInt32LE(e.data.length, 22);
    lh.writeUInt16LE(nameBuf.length, 26);
    nameBuf.copy(lh, 30);
    localParts.push(lh, e.data);

    const ch = Buffer.alloc(46 + nameBuf.length);
    ch.writeUInt32LE(0x02014b50, 0);
    ch.writeUInt16LE(20, 4);
    ch.writeUInt16LE(20, 6);
    ch.writeUInt16LE(0, 10);
    ch.writeUInt32LE(e.data.length, 20);
    ch.writeUInt32LE(e.data.length, 24);
    ch.writeUInt16LE(nameBuf.length, 28);
    ch.writeUInt32LE(offset, 42);
    nameBuf.copy(ch, 46);
    centralParts.push(ch);

    offset += lh.length + e.data.length;
  }
  const cd = Buffer.concat(centralParts);
  const eocd = Buffer.alloc(22);
  eocd.writeUInt32LE(0x06054b50, 0);
  eocd.writeUInt16LE(entries.length, 8);
  eocd.writeUInt16LE(entries.length, 10);
  eocd.writeUInt32LE(cd.length, 12);
  eocd.writeUInt32LE(offset, 16);
  return Buffer.concat([...localParts, cd, eocd]);
}

/** Build a minimal JVMS §4 classfile header containing Utf8 and optional Methodref constant-pool entries. */
function buildMinimalClass(utf8s: string[], methodRefs: [string, string, string][] = []): Buffer {
  const pool: Buffer[] = [];
  const utfIdx = new Map<string, number>();
  const addUtf8 = (s: string): number => {
    const existing = utfIdx.get(s);
    if (existing !== undefined) return existing;
    const sb = Buffer.from(s, "utf8");
    const b = Buffer.alloc(3 + sb.length);
    b[0] = 1;
    b.writeUInt16BE(sb.length, 1);
    sb.copy(b, 3);
    pool.push(b);
    const id = pool.length;
    utfIdx.set(s, id);
    return id;
  };

  for (const s of utf8s) addUtf8(s);

  for (const [owner, name, desc] of methodRefs) {
    const oIdx = addUtf8(owner);
    const nIdx = addUtf8(name);
    const dIdx = addUtf8(desc);
    const cls = Buffer.alloc(3);
    cls[0] = 7;
    cls.writeUInt16BE(oIdx, 1);
    pool.push(cls);
    const clsId = pool.length;

    const nat = Buffer.alloc(5);
    nat[0] = 12;
    nat.writeUInt16BE(nIdx, 1);
    nat.writeUInt16BE(dIdx, 3);
    pool.push(nat);
    const natId = pool.length;

    const mr = Buffer.alloc(5);
    mr[0] = 10;
    mr.writeUInt16BE(clsId, 1);
    mr.writeUInt16BE(natId, 3);
    pool.push(mr);
  }

  const head = Buffer.alloc(10);
  head.writeUInt32BE(0xcafebabe, 0);
  head.writeUInt16BE(0, 4);
  head.writeUInt16BE(65, 6);
  head.writeUInt16BE(pool.length + 1, 8);
  return Buffer.concat([head, ...pool]);
}

describe("blood-compat", () => {
  test("parses CLI arguments including --hotspot-trace and --trace-seconds", () => {
    const opts = parseArgs([
      "--pack", "atm10=./a",
      "--packs", "./b,./c",
      "--all-known",
      "--target", "client",
      "--max-steps", "10000",
      "--hotspot-trace",
      "--trace-seconds", "6",
      "--json",
    ]);
    expect(opts.packs.map((p) => p.label)).toEqual(["atm10", "b", "c"]);
    expect(opts.allKnown).toBe(true);
    expect(opts.target).toBe("client");
    expect(opts.maxSteps).toBe(10000);
    expect(opts.hotspotTrace).toBe(true);
    expect(opts.traceSeconds).toBe(6);
    expect(opts.json).toBe(true);
    expect(() => parseArgs(["--target", "invalid"])).toThrow();
  });

  test("extracts implemented Blood symbols and diffs external class Methodrefs accurately", () => {
    const owners = new Set<string>();
    const methods = new Set<string>();
    extractSymbolsFromBloodText(
      `
      if owner == "java/lang/String" {
          if name == "charAt" { return 1 }
          match name {
              "length" | "isEmpty" => return 2
          }
      }
      if owner == "org/lwjgl/glfw/GLFW" && name == "glfwInit" { return 3 }
      `,
      owners,
      methods,
    );
    expect(owners.has("java/lang/String")).toBe(true);
    expect(methods.has("java/lang/String.charAt")).toBe(true);
    expect(methods.has("java/lang/String.length")).toBe(true);
    expect(methods.has("java/lang/String.isEmpty")).toBe(true);
    expect(methods.has("org/lwjgl/glfw/GLFW.glfwInit")).toBe(true);

    const cls = buildMinimalClass([], [
      ["java/lang/String", "charAt", "(I)C"],
      ["java/lang/String", "codePointAt", "(I)I"],
      ["org/lwjgl/glfw/GLFW", "glfwInit", "()Z"],
      ["com/example/MyMod", "ignored", "()V"],
    ]);
    const refs = parseClassExternalMethodRefs(cls);
    expect(refs).toEqual(["java/lang/String.charAt", "java/lang/String.codePointAt", "org/lwjgl/glfw/GLFW.glfwInit"]);

    const serverIdx: BloodSymbolIndex = {
      label: "blood-jvm",
      rootDir: null,
      filesScanned: ["shims.blood"],
      owners: new Set(["java/lang/String"]),
      methods: new Set(["java/lang/String.charAt"]),
    };
    const clientIdx: BloodSymbolIndex = {
      label: "blood-client-runtime",
      rootDir: null,
      filesScanned: ["native_boundary.blood"],
      owners: new Set(["org/lwjgl/glfw/GLFW"]),
      methods: new Set(["org/lwjgl/glfw/GLFW.glfwInit"]),
    };
    const diff = diffSymbolsAgainstBlood(refs, serverIdx, clientIdx);
    expect(diff.totalRefs).toBe(3);
    expect(diff.serverMethodCovered).toBe(1);
    expect(diff.clientMethodCovered).toBe(1);
    expect(diff.combinedMethodCovered).toBe(2);
    expect(diff.missingCombined).toEqual(["java/lang/String.codePointAt"]);
  });

  test("parses HotSpot BootTraceAgent TSV output in exact boot order", () => {
    const parsed = parseHotSpotTrace(
      [
        "CLASS\t1\tnet/minecraft/server/Main",
        "CLASS\t2\tnet/minecraft/SharedConstants",
        "CALL\t2\t15\tjava/nio/file/Files\texists\t(Ljava/nio/file/Path;[Ljava/nio/file/LinkOption;)Z",
        "CALL\t1\t3\tjava/lang/System\tgetProperty\t(Ljava/lang/String;)Ljava/lang/String;",
      ].join("\n"),
    );
    expect(parsed.classesLoaded).toBe(2);
    expect(parsed.orderedCalls.map((c) => c.key)).toEqual(["java/lang/System.getProperty", "java/nio/file/Files.exists"]);
    expect(parsed.orderedCalls[1].count).toBe(15);
  });

  test("scans synthetic NeoForge + Paper packs reusing MMT pack-loaders.json", () => {
    const knowledge = loadPackLoaderKnowledge();
    expect(Object.keys(knowledge.loaders)).toContain("neoforge");
    expect(Object.keys(knowledge.loaders)).toContain("fabric");

    const root = mkdtempSync(join(tmpdir(), "mmt-blood-compat-"));
    try {
      const nfDir = join(root, "nf-pack");
      mkdirSync(join(nfDir, "mods"), { recursive: true });
      const nestedJar = buildStoredZip([
        { name: "nested/Helper.class", data: buildMinimalClass(["org/spongepowered/asm/mixin/Mixin"]) },
      ]);
      const modJar = buildStoredZip([
        { name: "META-INF/neoforge.mods.toml", data: Buffer.from("modLoader='javafml'\n") },
        { name: "demo.mixins.json", data: Buffer.from('{"package":"demo.mixin"}') },
        { name: "META-INF/accesstransformer.cfg", data: Buffer.from("public net.minecraft.Foo\n") },
        {
          name: "demo/DemoMod.class",
          data: buildMinimalClass(
            ["net/neoforged/fml/common/Mod", "org/lwjgl/glfw/GLFW", "java/nio/file/Files"],
            [["java/nio/file/Files", "exists", "(Ljava/nio/file/Path;[Ljava/nio/file/LinkOption;)Z"]],
          ),
        },
        { name: "META-INF/jarjar/nested-1.0.jar", data: nestedJar },
      ]);
      writeFileSync(join(nfDir, "mods", "demo-1.21.1.jar"), modJar);
      writeFileSync(join(nfDir, "run.sh"), "java @libraries/net/neoforged/neoforge/21.1.268/unix_args.txt\n");

      const nfScan = scanPackDirectory(nfDir, knowledge);
      expect(nfScan.loader).toBe("neoforge");
      expect(nfScan.mcVersion).toBe("1.21.1");
      expect(nfScan.modJars).toBe(1);
      expect(nfScan.nestedJars).toBe(1);
      expect(nfScan.classes).toBe(2);
      expect(nfScan.mixinConfigs).toBe(1);
      expect(nfScan.accessTransformers).toBe(1);
      expect(nfScan.families["loader-neoforge-fml"]).toBe(1);
      expect(nfScan.families["client-lwjgl-render"]).toBe(1);
      expect(nfScan.families["mixin-asm"]).toBe(1);
      expect(nfScan.methodRefJarCounts["java/nio/file/Files.exists"]).toBe(1);

      const paperDir = join(root, "paper-1.21.1");
      mkdirSync(join(paperDir, "plugins"), { recursive: true });
      const paperJar = buildStoredZip([
        { name: "META-INF/MANIFEST.MF", data: Buffer.from("Manifest-Version: 1.0\nMain-Class: io.papermc.paperclip.Main\n") },
      ]);
      const pluginJar = buildStoredZip([
        { name: "paper-plugin.yml", data: Buffer.from("name: DemoPlugin\n") },
        { name: "demo/Plugin.class", data: buildMinimalClass(["org/bukkit/plugin/java/JavaPlugin"]) },
      ]);
      writeFileSync(join(paperDir, "paper-1.21.1.jar"), paperJar);
      writeFileSync(join(paperDir, "plugins", "demo.jar"), pluginJar);

      const paperScan = scanPackDirectory(paperDir, knowledge);
      expect(paperScan.loader).toBe("paper");
      expect(paperScan.mainClass).toBe("io.papermc.paperclip.Main");
      expect(paperScan.pluginJars).toBe(1);
      expect(paperScan.families["loader-paper-bukkit"]).toBe(1);
    } finally {
      rmSync(root, { recursive: true, force: true });
    }
  });

  test("constant-pool scan ignores non-UTF8 bytes outside class constant pool", () => {
    const cls = buildMinimalClass(["java/lang/Thread"]);
    const want = new Set(["jdk-threads-classloading", "client-lwjgl-render"]);
    expect(scanClassConstantPoolFamilies(cls, want)).toEqual(["jdk-threads-classloading"]);
    expect(scanClassConstantPoolFamilies(Buffer.from("not-a-classfile org/lwjgl/glfw/GLFW"), want)).toEqual([]);
  });

  test("parses blood-jvm and blood-client-runtime structured outputs accurately", () => {
    const serverOut = [
      "PACK_DISCOVER dir=/packs/atm10 | loader=NeoForge(21.1.268) | main=cpw/mods/bootstraplauncher/BootstrapLauncher | args=[]",
      "PACK_INDEX archives=512 classes=171300(woven=0,server=8200,lib=26000,mod=136726,jmod=374) services=42 | 120.5 ms",
      "PACK_PROGRESS classes_loaded=84(woven=0,server=0,lib=12,mod=0,jmod=72) clinits=19 ops=45210 native=38 indy=4 lambdas=1 | exec=21.4 ms total=145.0 ms",
      "PACK_BLOCKER NativeMethodNotImplemented(java/lang/ClassLoader.defineClass1:(Ljava/lang/ClassLoader;Ljava/lang/String;[BIILjava/security/ProtectionDomain;Ljava/lang/String;)Ljava/lang/Class;)",
      "PACK_STACK_TRACE (2 frames):",
      "  at cpw/mods/bootstraplauncher/BootstrapLauncher.main([Ljava/lang/String;)V",
    ].join("\n");
    const sp = parseBloodJvmOutput(serverOut, "", 1, "/bin/blood-jvm");
    expect(sp.status).toBe("blocked");
    expect(sp.classesLoaded).toBe(84);
    expect(sp.ops).toBe(45210);
    expect(sp.blocker).toContain("ClassLoader.defineClass1");
    expect(sp.stackTop).toContain("BootstrapLauncher.main");

    const clientOut = [
      "CLASSPATH_INDEXED archives=118 classes=61258 (jmod_classes=26684) resources=20221 | index_ms=276.0",
      "PROBE_RESULT: NativeBoundaryMissing(java/lang/Thread.start0:()V | caller=java/lang/ref/Reference.<clinit>)",
      "EXEC_STATS ops=114681 loaded_classes=179 clinits=51 indy=160 lambdas=5 boundary_handled=109 boundary_unhandled=1 | exec_ms=40.5",
      "FIRST_UNHANDLED_BOUNDARY: java/lang/Thread.start0:()V (caller=java/lang/ref/Reference.<clinit>)",
    ].join("\n");
    const cp = parseBloodClientOutput(clientOut, "", 0, "/bin/blood-client-runtime", "/game/1.21.1", true);
    expect(cp.status).toBe("blocked");
    expect(cp.ops).toBe(114681);
    expect(cp.classesLoaded).toBe(179);
    expect(cp.firstUnhandledBoundary).toBe("java/lang/Thread.start0:()V");
    expect(cp.caller).toBe("java/lang/ref/Reference.<clinit>");
  });

  test("ranks live blockers and hotspot missing calls into <=8 disjoint parallel batches", () => {
    expect(classifyBlocker("NativeBoundaryMissing(java/lang/Thread.start0:()V | caller=x)").subsystem).toBe("jdk-threads-classloading");
    expect(classifyBlocker("NativeBoundaryMissing(org/lwjgl/glfw/GLFW.glfwInit:()Z)").subsystem).toBe("client-lwjgl-window-render");

    const mkRow = (
      label: string,
      loader: PackCompatRow["scan"]["loader"],
      serverBlocker: string | null,
      clientBlocker: string | null,
      families: Record<string, number>,
      hotspotMissing: string[] = [],
    ): PackCompatRow => ({
      label,
      path: `/tmp/${label}`,
      scan: {
        loader,
        loaderDetail: loader,
        mcVersion: "1.21.1",
        mainClass: "Main",
        launchArtifact: null,
        topJars: 1,
        modJars: 10,
        pluginJars: 0,
        nestedJars: 0,
        classes: 100,
        mixinConfigs: 2,
        accessWideners: 0,
        accessTransformers: 0,
        coremods: 0,
        unreadableJars: 0,
        families,
        externalMethodRefCount: 2,
        methodRefJarCounts: { "java/nio/file/Files.exists": 5 },
        elapsedMs: 5,
      },
      staticCoverage: {
        totalRefs: 2,
        serverMethodCovered: 1,
        serverOwnerCovered: 1,
        clientMethodCovered: 1,
        clientOwnerCovered: 1,
        combinedMethodCovered: 1,
        combinedOwnerCovered: 1,
        missingCombined: ["java/nio/file/Files.exists"],
      },
      hotspotTrace: {
        status: hotspotMissing.length ? "ok" : "skipped",
        command: [],
        durationMs: 100,
        classesLoaded: 50,
        uniqueBoundaryCalls: hotspotMissing.length,
        orderedCalls: hotspotMissing.map((k, idx) => ({
          firstSeq: idx + 1,
          count: 4,
          owner: k.split(".")[0],
          name: k.split(".")[1],
          descriptor: "()V",
          key: k,
        })),
        error: null,
      },
      hotspotCoverage: hotspotMissing.length
        ? {
            totalRefs: hotspotMissing.length,
            serverMethodCovered: 0,
            serverOwnerCovered: 0,
            clientMethodCovered: 0,
            clientOwnerCovered: 0,
            combinedMethodCovered: 0,
            combinedOwnerCovered: 0,
            missingCombined: hotspotMissing,
          }
        : null,
      javaRef: { status: "ok", javaVersion: "openjdk 25", mainClass: "Main", protocolVersion: 767, detail: "ok" },
      bloodServer: {
        status: serverBlocker ? "blocked" : "ok",
        binary: "blood-jvm",
        discoveredLoader: loader,
        mainClass: "Main",
        archivesIndexed: 10,
        classesIndexed: 1000,
        classesLoaded: 50,
        clinits: 10,
        ops: 5000,
        nativeCalls: 12,
        execMs: 10,
        blocker: serverBlocker,
        stackTop: null,
      },
      bloodClient: {
        status: clientBlocker ? "blocked" : "unavailable",
        binary: "blood-client-runtime",
        clientDir: "/game/1.21.1",
        boundaryVerifyOk: true,
        archivesIndexed: 10,
        classesIndexed: 1000,
        classesLoaded: 60,
        clinits: 12,
        ops: 9000,
        boundaryHandled: 20,
        boundaryUnhandled: clientBlocker ? 1 : 0,
        execMs: 15,
        blocker: clientBlocker,
        firstUnhandledBoundary: clientBlocker,
        caller: null,
      },
      firstBlocker: serverBlocker ?? clientBlocker,
      blockerSubsystem: serverBlocker ? classifyBlocker(serverBlocker).subsystem : null,
    });

    const rows = [
      mkRow(
        "atm10",
        "neoforge",
        "NativeMethodNotImplemented(java/lang/Thread.start0:()V)",
        "java/lang/Thread.start0:()V",
        { "loader-neoforge-fml": 400, "mixin-asm": 200 },
        ["java/lang/ClassLoader.defineClass1"],
      ),
      mkRow("fabric-pack", "fabric", "NativeMethodNotImplemented(java/lang/Thread.start0:()V)", "org/lwjgl/glfw/GLFW.glfwInit:()Z", {
        "loader-fabric-quilt": 50,
        "mixin-asm": 30,
      }),
    ];

    const { rankedGaps, parallelBatches } = buildGapMatrixAndBatches(rows);
    expect(rankedGaps[0].kind).toBe("live-blocker");
    expect(rankedGaps[0].id).toBe("java/lang/Thread.start0:()V");
    expect(rankedGaps[0].packsBlocked).toBe(2);
    expect(rankedGaps.some((g) => g.kind === "hotspot-missing" && g.id === "java/lang/ClassLoader.defineClass1")).toBe(true);
    expect(parallelBatches.length).toBeLessThanOrEqual(8);
    expect(parallelBatches[0].priority).toBe("P0");
    expect(parallelBatches[0].subsystem).toBe("jdk-threads-classloading");
    expect(new Set(parallelBatches.map((b) => b.subsystem)).size).toBe(parallelBatches.length);

    const report: BloodCompatReport = {
      schema: "mmt-blood-compat-v2",
      generatedAt: "2026-12-23T00:00:00.000Z",
      mmtContracts: {},
      bloodImpl: {
        serverDir: "/mc-hyper/blood-jvm",
        serverFiles: 5,
        serverOwners: 80,
        serverMethods: 350,
        clientDir: "/mc-client-hyper/blood-client-runtime",
        clientFiles: 3,
        clientOwners: 60,
        clientMethods: 220,
      },
      targets: {
        serverRoot: "/mc-hyper",
        clientRoot: "/mc-client-hyper",
        bloodJvmBin: "/bin/blood-jvm",
        bloodClientRuntimeBin: "/bin/blood-client-runtime",
        jmodsDir: "/jdk/jmods",
        javaVersion: "openjdk 25",
      },
      packs: rows,
      rankedGaps,
      parallelBatches,
    };
    const rendered = formatReport(report);
    expect(rendered).toContain("Pack Compatibility & Blood Coverage Matrix:");
    expect(rendered).toContain("Ranked Gap Matrix");
    expect(rendered).toContain("Parallelizable Subsystem Batches");
  });
});
