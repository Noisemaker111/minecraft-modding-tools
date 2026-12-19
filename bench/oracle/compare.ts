import assert from "node:assert/strict";
import { compare } from "./evidence.ts";

const [reference, candidate, ...extra] = Bun.argv.slice(2);
assert(reference && candidate && !extra.length, "mmt dev oracle compare REFERENCE.json CANDIDATE.json");
console.log(JSON.stringify(compare(await Bun.file(reference).json(), await Bun.file(candidate).json())));
