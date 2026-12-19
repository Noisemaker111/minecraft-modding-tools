import assert from "node:assert/strict";
import { createHash } from "node:crypto";
import { readFileSync, readdirSync } from "node:fs";
import { join } from "node:path";
import { workspace } from "./workspace.ts";

export const hash = (bytes: Uint8Array | string) => createHash("sha256").update(bytes).digest("hex");

// The same class set is packed on the Java-to-Horizon replay path.
export function replayClasses(dir: string) {
  const files = readdirSync(dir).filter(name =>
    /^(DispatchFixture|StateFixture|IndexOfFixture|StackFixture|Isolated)(\$\w+)?\.class$/.test(name)).sort();
  assert(files.length > 0, "No executable replay classes");
  return Object.fromEntries(files.map(name => [name, hash(readFileSync(join(dir, name)))]));
}

export function contracts(root = workspace.mmt, version = "1.21.1") {
  return Object.fromEntries(["crafting-remainders", "neoforge-network", "registry"].map(kind => {
    const name = kind + "-" + version + ".json";
    return [name, hash(readFileSync(join(root, "knowledge", name)))];
  }));
}

export function checkContracts(recorded: Record<string, string>, root = workspace.mmt) {
  assert.deepEqual(recorded, contracts(root), "MMT contract changed. Record a fresh reference.");
}

// Events are ordered and may repeat. Preserve raw bytes for diagnosis, even
// when the independent receiver allows a different encoding of identical data.
export type Event = {
  step: string;
  phase: "configuration" | "play";
  direction: "clientbound" | "serverbound";
  packet: string;
  hex: string;
  fields?: Record<string, unknown>;
};

export type Session = {
  scenario: string;
  version: string;
  protocol: number;
  inputs: Record<string, string>;
  events: Event[];
  state: Record<string, unknown>;
};

function validate(session: Session) {
  assert(session.scenario && session.version && Number.isInteger(session.protocol) && session.protocol > 0);
  assert(Object.keys(session.inputs).length && Object.values(session.inputs).every(h => /^[a-f0-9]{64}$/.test(h)),
    "Missing or invalid input hashes");
  assert(Array.isArray(session.events) && session.events.length, "No packets recorded");
  assert(Object.keys(session.state).length, "Missing final observations");
  for (const e of session.events) {
    assert(e.step && e.packet && ["configuration", "play"].includes(e.phase));
    assert(["serverbound", "clientbound"].includes(e.direction));
    assert(typeof e.hex === "string" && /^(?:[a-f0-9]{2})+$/.test(e.hex), "Invalid packet bytes");
  }
}

export function compare(reference: Session, candidate: Session) {
  validate(reference);
  validate(candidate);
  for (const key of ["scenario", "version", "protocol", "inputs"] as const)
    assert.deepEqual(candidate[key], reference[key], "Different " + key);
  for (const [index, expected] of reference.events.entries()) {
    const actual = candidate.events[index];
    const at = `event ${index} (${expected.step} ${expected.packet})`;
    assert(actual, "Missing " + at);
    for (const field of ["step", "phase", "direction", "packet", "fields", "hex"] as const)
      assert.deepEqual(actual[field], expected[field], `${at} differs at ${field}`);
  }
  assert.equal(candidate.events.length, reference.events.length, "Extra packet after final step");
  assert.deepEqual(candidate.state, reference.state, "Final state differs");
  return { scenario: reference.scenario, matched: reference.events.length, state: "matched" };
}
