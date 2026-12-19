import assert from "node:assert/strict";

// A successful process alone does not prove that the requested extensions ran.
export function validateEnum(fields: string[], before: string[], after: string[]) {
  const original = before.filter(line => line.startsWith("VALUE "));
  const values = after.filter(line => line.startsWith("VALUE "));
  assert(fields.length > 0 && new Set(fields).size === fields.length, "Missing or duplicate enum fields");
  assert(before.includes("ABSENT " + fields.at(-1)), "Missing untransformed control");
  assert(original.length > 0 && original.length < values.length, "No extension");
  assert.deepEqual(values.slice(0, original.length), original);
  assert.equal(values.length, fields.length);
  for (const [i, line] of values.entries()) {
    const prefix = "VALUE " + fields[i] + " " + i + " ";
    assert(line.startsWith(prefix) && line.length > prefix.length, "Invalid enum value at " + i);
  }
  return {original, values};
}
