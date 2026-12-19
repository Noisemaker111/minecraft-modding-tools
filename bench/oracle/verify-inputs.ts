import assert from "node:assert/strict";
import { checkContracts } from "./evidence.ts";

const [receipt, ...extra] = Bun.argv.slice(2);
assert(receipt && !extra.length, "mmt dev oracle verify-inputs RECEIPT.json");
checkContracts((await Bun.file(receipt).json()).inputs);
console.log("MMT version contracts match");
