// Exercise the source launcher, action aliases, and the published scoreboard shape.
import { afterAll, expect, test } from "bun:test";
import { copyFileSync, mkdtempSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join, resolve } from "node:path";
import { boardReport, boardText, translate } from "./dev.ts";

const root = resolve(import.meta.dir, "..");
const scratch = mkdtempSync(join(tmpdir(), "mmt dev "));
const windows = process.platform === "win32";
const launcher = windows ? "mmt.cmd" : "mmt";

afterAll(() => rmSync(scratch, { recursive: true, force: true }));

function launch(dir: string, ...args: string[]) {
  const path = join(dir, launcher);
  return Bun.spawnSync(windows ? ["cmd.exe", "/d", "/c", "call", path, "dev", ...args] : [path, "dev", ...args], {
    cwd: scratch,
    env: { ...process.env, JAVA_TOOL_OPTIONS: "-XX:MMTDevMustNotStartJava" },
  });
}

test("source launcher serves help and checks copies from outside the checkout without Java", () => {
  const help = launch(root, "help");
  const output = help.stdout.toString();
  expect(help.exitCode).toBe(0);
  expect(launch(root).stdout.toString()).toBe(output);
  expect(help.stderr.toString()).toBe("");
  for (const command of ["test", "oracle", "copies", "ab", "inspect", "start", "board", "cloud", "rules", "releases"]) {
    expect(output).toContain(`mmt dev ${command}`);
  }
  expect(output).toContain("-p/--pair");
  const copies = launch(root, "copies");
  expect(copies.exitCode).toBe(0);
  expect(copies.stdout.toString()).toContain("ok: no file has more copied lines than recorded");
});

test("launcher explains missing source checkout and suggests a misspelled action", () => {
  copyFileSync(join(root, launcher), join(scratch, launcher));
  const packaged = launch(scratch, "help");
  expect(packaged.exitCode).toBe(2);
  expect(packaged.stderr.toString()).toContain("mmt dev is source-checkout-only");
  const misspelled = launch(root, "baord");
  expect(misspelled.exitCode).toBe(2);
  expect(misspelled.stderr.toString()).toContain("Unknown dev action baord. Did you mean board?");
});

test("short flags preserve underlying arguments and pair shorthand works in both forms", () => {
  const pair = "fabric:1.21.1:1.21.2";
  const expanded = ["--loader", "fabric", "--from", "1.21.1", "--to", "1.21.2"];
  expect(translate("test", ["-a", "-o", "zip", "-b", "HEAD^", "-l"]))
    .toEqual(["--all", "--only", "zip", "--base", "HEAD^", "--list"]);
  expect(translate("copies", ["--record"])).toEqual(["--update"]);
  expect(translate("ab", ["-r", "a saved base", "-a", "-j", "--out", "ab.json"]))
    .toEqual(["--base-receipt", "a saved base", "--affected", "--json", "--out", "ab.json"]);
  expect(translate("inspect", ["member", "Owner.send", "-p", pair, "-c", "-j", "--from-jar", "old jar.jar"]))
    .toEqual(["member", "Owner.send", ...expanded, "--bytecode", "--json", "--from-jar", "old jar.jar"]);
  expect(translate("start", ["--pair", pair, "-m", "a,b", "-o", "a report.json", "--against", "load.json", "-j"]))
    .toEqual([...expanded, "--mods", "a,b", "--out", "a report.json", "--against", "load.json", "--json"]);
  expect(() => translate("inspect", ["-p", "fabric:1.21.1", "-c"])).toThrow("LOADER:FROM:TO");
});

const scoreboard = JSON.parse(`{
  "date": "2026-12-01",
  "total": {
    "mods": 50, "link": 35, "small": {"mods": 30, "link": 27, "updates": 1},
    "big": {"mods": 20, "link": 8, "updates": 1}, "jumps": {"mods": 18, "link": 2, "jumps": 1},
    "newest": {"mods": 18, "link": 2, "jumps": 1}, "loader": {"modsHeldOnlyByLoader": 5}
  },
  "updates": [
    {"loader": "fabric", "from": "1.21.1", "to": "1.21.2", "modsRead": 20, "modsThatLink": 8, "modsHeldOnlyByLoader": 5, "big": true},
    {"loader": "neoforge", "from": "1.21.3", "to": "1.21.4", "modsRead": 30, "modsThatLink": 27, "big": false}
  ],
  "jumps": [{"loader": "fabric", "from": "1.21.1", "to": "1.21.4", "modsRead": 18, "modsThatLink": 2, "updatesCrossed": 3}]
}`);

test("scoreboard shows totals and ranks hops by blocked mods, including jumps", () => {
  const report = boardReport(scoreboard, 2);
  expect(report.pairs.map(({ to, blocked }) => [to, blocked])).toEqual([["1.21.4", 16], ["1.21.2", 12]]);
  expect(boardText(report)).toBe([
    "Jar scoreboard (2026-12-01)",
    "  Total updates    35/50 link (70.0%)",
    "  Small updates    27/30 link (90.0%)",
    "  Big updates      8/20 link (40.0%)",
    "  Jumps            2/18 link (11.1%)",
    "  Newest jumps     2/18 link (11.1%)",
    "  Loader-only      5 blocked on loader API alone",
    "",
    "Loader  Pair              Linked  Blocked  Loader-only",
    "fabric  1.21.1 -> 1.21.4    2/18       16            -",
    "fabric  1.21.1 -> 1.21.2    8/20       12            5",
  ].join("\n"));
  const pair = boardReport(scoreboard, 1, "neoforge:1.21.3:1.21.4");
  expect(pair.pairs.map(({ from, blocked }) => [from, blocked])).toEqual([["1.21.3", 3]]);
  expect(pair.total).toBeUndefined();
  expect(() => boardReport(scoreboard, 1, "fabric:1.21.2:1.21.3")).toThrow("No scoreboard row for fabric:1.21.2:1.21.3");
});
