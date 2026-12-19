import { expect, test } from "bun:test";
import { compare, contracts, checkContracts, hash, replayClasses, type Session } from "./evidence.ts";
import { mkdtempSync, mkdirSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";

function recording(): Session {
  return {
    scenario: "inventory", version: "1.21.1", protocol: 767, inputs: {fixture:hash("fixture")},
    events: [
      {step:"take", phase:"play", direction:"serverbound", packet:"click", hex:"0102"},
      {step:"take", phase:"play", direction:"clientbound", packet:"slot", hex:"0304", fields:{count:3}},
    ],
    state:{inventory:{planks:3},reopened:{planks:3}},
  };
}

test("ordered events and observed writes survive a JSON round trip", () => {
  const expected = recording();
  expect(compare(expected, JSON.parse(JSON.stringify(expected))).matched).toBe(2);
  for (const change of [
    (s: Session) => s.events.reverse(),
    (s: Session) => s.events.push(s.events[1]),
    (s: Session) => s.events.pop(),
    (s: Session) => s.events[1].hex = "03ff",
    (s: Session) => s.events[1].fields = {count:4},
    (s: Session) => s.state.reopened = {},
    (s: Session) => s.inputs.fixture = hash("different"),
    (s: Session) => s.protocol++,
  ]) {
    const changed = recording();
    change(changed);
    expect(() => compare(expected, changed)).toThrow();
  }
  const empty = {...expected, events:[]};
  expect(() => compare(empty, empty)).toThrow("No packets");
});

test("a stale version contract cannot reuse a receipt", () => {
  const root = mkdtempSync(join(tmpdir(), "oracle-input-"));
  try {
    mkdirSync(join(root, "knowledge"));
    for (const name of Object.keys(contracts())) writeFileSync(join(root, "knowledge", name), name);
    const original = contracts(root);
    checkContracts(original, root);
    for (const name of Object.keys(original)) {
      writeFileSync(join(root, "knowledge", name), "changed");
      expect(() => checkContracts(original, root)).toThrow("contract changed");
      writeFileSync(join(root, "knowledge", name), name);
    }
  } finally { rmSync(root, {recursive:true, force:true}); }
});

test("a different starting window revision is allowed but a skipped update fails", async () => {
  const {menuSession} = await import("./menu.ts");
  const inputs = {fixture:hash("player")};
  const make = (first:number, second:number) => menuSession("stone", 3, inputs,
    [["0203","03"],["0405","06"]], slots => ({slots, window:0, revision:slots === "03" ? first : second}));
  expect(compare(make(7,8), make(4,5)).matched).toBe(4);
  expect(() => compare(make(7,8), make(4,6))).toThrow("event 3");
});

test("replay identifies changed class files even when the transcript is unchanged", () => {
  const dir = mkdtempSync(join(tmpdir(), "oracle-classes-"));
  try {
    const path = join(dir, "StateFixture$Provider.class");
    expect(() => replayClasses(dir)).toThrow("No executable");
    writeFileSync(path, Buffer.from([1,2,3]));
    const before = replayClasses(dir);
    writeFileSync(path, Buffer.from([1,2,4]));
    expect(replayClasses(dir)).not.toEqual(before);
  } finally { rmSync(dir, {recursive:true, force:true}); }
});
