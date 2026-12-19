import { describe, expect, test } from "bun:test";
import { comparePillars, loadLocal, type Golden } from "./oracle-diff.ts";
import { mkdtempSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";

const golden: Golden = {
  blocks: { "pipez:item_pipe": {}, "torchmaster:megatorch": {} },
  items: { "pipez:item_pipe": {}, "torchmaster:frozen_pearl": {} },
  wire: ["pipez:CustomPacketPayloadThing"],
  shims: ["torchmaster:net/minecraft/client/gui/screens/Screen"],
};

describe("oracle-diff comparePillars", () => {
  test("a malformed row invalidates the entire inventory, even beside a matching entry", () => {
    const dir = mkdtempSync(join(tmpdir(), "mmt-oracle-"));
    try {
      for (const key of ["models", "wire", "shims"] as const) {
        const file = join(dir, key + ".json");
        writeFileSync(file, JSON.stringify({ entries: ["probe:item"] }));
        expect(loadLocal(dir)[key]).toEqual(["probe:item"]);
        writeFileSync(file, JSON.stringify({ entries: ["probe:item", null] }));
        expect(loadLocal(dir)[key]).toBeUndefined();
      }
      const file = join(dir, "registry.json");
      for (const bad of [{blocks: []}, [], {items: [], blocks: [false]}]) {
        writeFileSync(file, JSON.stringify(bad));
        expect(loadLocal(dir).registry).toBeUndefined();
      }
      writeFileSync(file, JSON.stringify({blocks: ["probe:block"], items: []}));
      expect(loadLocal(dir).registry).toEqual({blocks: ["probe:block"], items: []});
    } finally {
      rmSync(dir, {recursive: true, force: true});
    }
  });
  test("exact match is GREEN (0 divergences on every pillar)", () => {
    const r = comparePillars(golden, {
      registry: { blocks: ["pipez:item_pipe", "torchmaster:megatorch"], items: ["pipez:item_pipe", "torchmaster:frozen_pearl"] },
      models: ["pipez:item_pipe", "torchmaster:megatorch"],
      wire: ["pipez:CustomPacketPayloadThing"],
      shims: ["torchmaster:net/minecraft/client/gui/screens/Screen"],
    }, ["registry", "models", "wire", "shims"]);
    for (const p of ["registry", "models", "wire", "shims"] as const) expect(r[p]?.divergences).toBe(0);
    expect(r.registry?.expected).toBe(4);
  });

  test("missing local output fails RED with exact counts (honest Wave-1 default)", () => {
    const r = comparePillars(golden, {}, ["registry", "models", "wire", "shims"]);
    expect(r.registry).toMatchObject({ expected: 4, divergences: 4 });
    expect(r.models).toMatchObject({ expected: 2, divergences: 2 });
    expect(r.wire).toMatchObject({ expected: 1, divergences: 1 });
    expect(r.shims).toMatchObject({ expected: 1, divergences: 1 });
    expect(r.registry?.first[0]).toContain("(no local output)");
  });

  test("unexpected local entries diverge too; first list capped at 8", () => {
    const many = Array.from({ length: 20 }, (_, i) => `x:${i}`);
    const r = comparePillars({ blocks: {}, items: {}, wire: [], shims: [] }, { wire: many }, ["wire"]);
    expect(r.wire?.divergences).toBe(20);
    expect(r.wire?.first.length).toBe(8);
  });
});
