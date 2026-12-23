/**
 * Extracts implemented JVM/JDK/LWJGL/Loader boundary symbols directly from
 * Blood runtime sources (`mc-hyper/blood-jvm/`, `mc-client-hyper/blood-client-runtime/`)
 * and diffs external method references from real pack JARs or HotSpot boot traces
 * against actual Blood coverage.
 */
import { existsSync, readFileSync, readdirSync } from "node:fs";
import { join } from "node:path";

export interface BloodSymbolIndex {
  label: string;
  rootDir: string | null;
  filesScanned: string[];
  owners: Set<string>;
  /** Exact `owner.method` pairs implemented in Blood source. */
  methods: Set<string>;
}

export interface CoverageSummary {
  totalRefs: number;
  serverMethodCovered: number;
  serverOwnerCovered: number;
  clientMethodCovered: number;
  clientOwnerCovered: number;
  combinedMethodCovered: number;
  combinedOwnerCovered: number;
  missingCombined: string[];
}

const JVM_OWNER_RE =
  /^(?:java|javax|jdk|sun|com\/sun|org\/lwjgl|org\/slf4j|org\/apache\/logging|com\/mojang|net\/minecraft|net\/neoforged|net\/minecraftforge|net\/fabricmc|org\/quiltmc|org\/bukkit|io\/papermc|org\/spigotmc|cpw\/mods|org\/spongepowered|com\/llamalad7|org\/objectweb|io\/netty)\/[A-Za-z0-9_$/]+$/;

export function isBoundaryClassOwner(owner: string): boolean {
  return (
    owner.startsWith("java/") ||
    owner.startsWith("javax/") ||
    owner.startsWith("jdk/") ||
    owner.startsWith("sun/") ||
    owner.startsWith("org/lwjgl/") ||
    owner.startsWith("org/slf4j/") ||
    owner.startsWith("org/apache/logging/") ||
    owner.startsWith("com/mojang/logging/") ||
    owner.startsWith("com/mojang/blaze3d/") ||
    owner.startsWith("cpw/mods/") ||
    owner.startsWith("net/neoforged/") ||
    owner.startsWith("net/minecraftforge/") ||
    owner.startsWith("net/fabricmc/") ||
    owner.startsWith("org/quiltmc/") ||
    owner.startsWith("org/bukkit/") ||
    owner.startsWith("io/papermc/") ||
    owner.startsWith("org/spigotmc/") ||
    owner.startsWith("org/spongepowered/asm/") ||
    owner.startsWith("com/llamalad7/mixinextras/") ||
    owner.startsWith("org/objectweb/asm/") ||
    owner.startsWith("io/netty/")
  );
}

/**
 * Parse a Blood source file to extract handled JVM internal owner classes and
 * `owner.method` dispatch arms (e.g. `if owner == "java/lang/String" { if name == "charAt" ... }`).
 */
export function extractSymbolsFromBloodText(text: string, owners: Set<string>, methods: Set<string>): void {
  const lines = text.split(/\r?\n/);
  // Track nested brace scopes carrying active owner names.
  let braceDepth = 0;
  const scopeStack: { depth: number; owners: string[] }[] = [];

  const activeOwners = (): string[] => {
    const out = new Set<string>();
    for (const s of scopeStack) {
      for (const o of s.owners) out.add(o);
    }
    return [...out];
  };

  for (const rawLine of lines) {
    // Strip line comments outside strings (good enough for Blood dispatch code).
    const commentAt = rawLine.indexOf("//");
    const line = commentAt >= 0 ? rawLine.slice(0, commentAt) : rawLine;

    // 1. Direct string literals that look like JVM internal class owners or `owner.method`
    for (const m of line.matchAll(/"([A-Za-z0-9_$/]+(?:\.[A-Za-z0-9_$<>]+)?)"/g)) {
      const lit = m[1];
      const dot = lit.indexOf(".");
      if (dot > 0) {
        const own = lit.slice(0, dot);
        const meth = lit.slice(dot + 1);
        if (JVM_OWNER_RE.test(own) && meth.length > 0) {
          owners.add(own);
          methods.add(`${own}.${meth}`);
        }
      } else if (JVM_OWNER_RE.test(lit)) {
        owners.add(lit);
      }
    }

    // 2. Detect owner condition on this line (`owner == "java/..."`, `cls == "..."`, `m_owner == "..."`)
    const lineOwners: string[] = [];
    for (const m of line.matchAll(/\b(?:owner|cls|owner_cls|m_owner|target_owner|class_name)\s*==\s*"([A-Za-z0-9_$/]+)"/g)) {
      if (JVM_OWNER_RE.test(m[1])) {
        lineOwners.push(m[1]);
        owners.add(m[1]);
      }
    }

    // 3. Detect method name matches on this line (`name == "foo"`, `mname == "foo"`, `"foo" =>`, `"foo" | "bar" =>`)
    const lineMethods: string[] = [];
    for (const m of line.matchAll(/\b(?:name|mname|method|method_name|m)\s*==\s*"([A-Za-z0-9_$<>]+)"/g)) {
      lineMethods.push(m[1]);
    }
    if (line.includes("=>")) {
      const lhs = line.slice(0, line.indexOf("=>"));
      for (const m of lhs.matchAll(/"([A-Za-z0-9_$<>]+)"/g)) {
        const tok = m[1];
        if (!tok.includes("/")) lineMethods.push(tok);
      }
    }

    // Bind methods to either same-line owners or enclosing owner scopes.
    const currentOwners = lineOwners.length > 0 ? lineOwners : activeOwners();
    if (lineMethods.length > 0 && currentOwners.length > 0) {
      for (const own of currentOwners) {
        for (const meth of lineMethods) {
          methods.add(`${own}.${meth}`);
        }
      }
    }

    // Update brace depth and owner scope stack.
    let opens = 0;
    let closes = 0;
    for (let i = 0; i < line.length; i++) {
      if (line[i] === "{") opens++;
      else if (line[i] === "}") closes++;
    }
    if (lineOwners.length > 0 && opens > closes) {
      scopeStack.push({ depth: braceDepth + 1, owners: lineOwners });
    }
    braceDepth = Math.max(0, braceDepth + opens - closes);
    while (scopeStack.length > 0 && scopeStack[scopeStack.length - 1].depth > braceDepth) {
      scopeStack.pop();
    }
  }
}

export function extractBloodRuntimeSymbols(dir: string | null, label: string): BloodSymbolIndex {
  const owners = new Set<string>();
  const methods = new Set<string>();
  const filesScanned: string[] = [];
  if (!dir || !existsSync(dir)) {
    return { label, rootDir: dir, filesScanned, owners, methods };
  }
  const preferred = [
    "shims.blood",
    "interp.blood",
    "jdk_boundary.blood",
    "native_boundary.blood",
    "runtime_vm.blood",
    "jar.blood",
    "pack.blood",
    "aot.blood",
  ];
  const entries = readdirSync(dir)
    .filter((f) => f.endsWith(".blood") && !f.endsWith("_tests.blood"))
    .sort((a, b) => {
      const ia = preferred.indexOf(a);
      const ib = preferred.indexOf(b);
      if (ia >= 0 && ib >= 0) return ia - ib;
      if (ia >= 0) return -1;
      if (ib >= 0) return 1;
      return a.localeCompare(b);
    });

  for (const file of entries) {
    const full = join(dir, file);
    try {
      const text = readFileSync(full, "utf8");
      extractSymbolsFromBloodText(text, owners, methods);
      filesScanned.push(file);
    } catch {
      // ignore unreadable source file
    }
  }
  return { label, rootDir: dir, filesScanned, owners, methods };
}

/**
 * Extract unique external `owner.method` references from a JVMS §4 `.class` file's
 * constant pool (`CONSTANT_Methodref` tag 10 and `CONSTANT_InterfaceMethodref` tag 11).
 */
export function parseClassExternalMethodRefs(bytes: Buffer): string[] {
  if (bytes.length < 10 || bytes[0] !== 0xca || bytes[1] !== 0xfe || bytes[2] !== 0xba || bytes[3] !== 0xbe) {
    return [];
  }
  const count = bytes.readUInt16BE(8);
  const utf8 = new Map<number, string>();
  const classNameIdx = new Map<number, number>();
  const nameAndType = new Map<number, [number, number]>();
  const methodRefs: [number, number][] = [];

  let off = 10;
  let i = 1;
  while (i < count && off < bytes.length) {
    const tag = bytes[off++];
    if (tag === 1) {
      if (off + 2 > bytes.length) break;
      const len = bytes.readUInt16BE(off);
      off += 2;
      if (off + len > bytes.length) break;
      utf8.set(i, bytes.toString("utf8", off, off + len));
      off += len;
    } else if (tag === 7) {
      if (off + 2 > bytes.length) break;
      classNameIdx.set(i, bytes.readUInt16BE(off));
      off += 2;
    } else if (tag === 10 || tag === 11) {
      if (off + 4 > bytes.length) break;
      methodRefs.push([bytes.readUInt16BE(off), bytes.readUInt16BE(off + 2)]);
      off += 4;
    } else if (tag === 12) {
      if (off + 4 > bytes.length) break;
      nameAndType.set(i, [bytes.readUInt16BE(off), bytes.readUInt16BE(off + 2)]);
      off += 4;
    } else if (tag === 8 || tag === 16 || tag === 19 || tag === 20) {
      off += 2;
    } else if (tag === 15) {
      off += 3;
    } else if (tag === 3 || tag === 4 || tag === 9 || tag === 17 || tag === 18) {
      off += 4;
    } else if (tag === 5 || tag === 6) {
      off += 8;
      i++;
    } else {
      break;
    }
    i++;
  }

  const out = new Set<string>();
  for (const [clsIdx, natIdx] of methodRefs) {
    const cUtf = classNameIdx.get(clsIdx);
    const nat = nameAndType.get(natIdx);
    if (cUtf === undefined || !nat) continue;
    const owner = utf8.get(cUtf);
    const name = utf8.get(nat[0]);
    if (!owner || !name || owner.startsWith("[")) continue;
    if (!isBoundaryClassOwner(owner)) continue;
    out.add(`${owner}.${name}`);
  }
  return [...out];
}

/** Diff a set of `owner.method` (or `owner.method:desc`) keys against Blood server & client symbols. */
export function diffSymbolsAgainstBlood(
  refs: Iterable<string>,
  serverImpl: BloodSymbolIndex,
  clientImpl: BloodSymbolIndex,
): CoverageSummary {
  const unique = new Set<string>();
  for (const raw of refs) {
    const colon = raw.indexOf(":");
    unique.add(colon > 0 ? raw.slice(0, colon) : raw);
  }
  let serverMethodCovered = 0;
  let serverOwnerCovered = 0;
  let clientMethodCovered = 0;
  let clientOwnerCovered = 0;
  let combinedMethodCovered = 0;
  let combinedOwnerCovered = 0;
  const missingCombined: string[] = [];

  for (const key of unique) {
    const dot = key.indexOf(".");
    const owner = dot > 0 ? key.slice(0, dot) : key;
    const sMeth = serverImpl.methods.has(key);
    const sOwn = sMeth || serverImpl.owners.has(owner);
    const cMeth = clientImpl.methods.has(key);
    const cOwn = cMeth || clientImpl.owners.has(owner);
    if (sMeth) serverMethodCovered++;
    if (sOwn) serverOwnerCovered++;
    if (cMeth) clientMethodCovered++;
    if (cOwn) clientOwnerCovered++;
    if (sMeth || cMeth) {
      combinedMethodCovered++;
    } else {
      missingCombined.push(key);
    }
    if (sOwn || cOwn) combinedOwnerCovered++;
  }

  missingCombined.sort();
  return {
    totalRefs: unique.size,
    serverMethodCovered,
    serverOwnerCovered,
    clientMethodCovered,
    clientOwnerCovered,
    combinedMethodCovered,
    combinedOwnerCovered,
    missingCombined,
  };
}
