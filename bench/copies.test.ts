// The Bun copies check catches new clones, reports where they are, and shares no report files across runs.
import { expect, test } from "bun:test";
import { copyFileSync, mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { measure } from "./copies.ts";

const block = Array.from({ length: 20 }, (_, i) => "    int value" + i + " = input(" + i + ") + step(" + (i + 1) + ");").join("\n");
const java = (name: string, body: string) => "class " + name + " {\n  void run() {\n" + body + "\n  }\n}\n";
const record = "bench/copies.json";

async function check(root: string, ...args: string[]) {
  // The executable is Bun's absolute path. There is no Node, npm, or npx on PATH.
  const run = Bun.spawn([process.execPath, "bench/copies.ts", ...args], {
    cwd: root, env: { ...process.env, PATH: "", Path: "" }, stdout: "pipe", stderr: "pipe",
  });
  const [code, out, err] = await Promise.all([run.exited, new Response(run.stdout).text(), new Response(run.stderr).text()]);
  return { code, out, err };
}

test("two clean checks or two checks with an injected 20-line block agree with an empty PATH", async () => {
  const root = mkdtempSync(join(tmpdir(), "mmt-copies-"));
  try {
    mkdirSync(join(root, "bench"));
    mkdirSync(join(root, "tools"));
    copyFileSync(join(import.meta.dir, "copies.ts"), join(root, "bench/copies.ts"));
    writeFileSync(join(root, record), '{"copiedLines":{}}\n');
    writeFileSync(join(root, "tools/First.java"), java("First", block));
    writeFileSync(join(root, "tools/Second.java"), java("Second", block.replaceAll("input(", "lookup(")));
    const clean = await Promise.all([check(root), check(root)]);
    for (const result of clean) {
      expect(result.code).toBe(0);
      expect(result.out).toContain("0 lines in 0 files");
    }

    writeFileSync(join(root, "tools/Second.java"), java("Second", block.replaceAll("    ", "\t")));
    const copied = await Promise.all([check(root), check(root, "--update")]);
    for (const result of copied) {
      expect(result.code).toBe(1);
      expect(result.err).toContain("more copied lines than recorded");
      expect(result.err).toMatch(/tools\/First\.java:\d+-\d+ is tools\/Second\.java:\d+-\d+/);
    }
    expect(readFileSync(join(root, record), "utf8")).toBe('{"copiedLines":{}}\n');

    writeFileSync(join(root, record), JSON.stringify({ copiedLines: measure(root).copiedLines }));
    rmSync(join(root, "tools/Second.java"));
    expect((await check(root)).err).toContain("copied lines are gone");
    expect((await check(root, "--update")).out).toContain("recorded 0 copied lines");
    expect(JSON.parse(readFileSync(join(root, record), "utf8")).copiedLines).toEqual({});
  } finally {
    rmSync(root, { recursive: true, force: true, maxRetries: 5 });
  }
});

test("short Python duplicates within one file count once per line and excluded sources stay out", () => {
  const root = mkdtempSync(join(tmpdir(), "mmt-copies-python-"));
  try {
    for (const dir of ["bench", "tools/tests", "tools/stubs", "tools/packcheck/game", "tools/packcheck/fingerprint"]) {
      mkdirSync(join(root, dir), { recursive: true });
    }
    const body = Array.from({ length: 6 }, (_, i) => "    data[" + i + "] = first(" + i + ") + second(" + (i + 1) + ")").join("\n");
    writeFileSync(join(root, "bench/example.py"), "def left():  # before\n" + body + "\n\ndef right():  # after\n" + body + "\n");
    for (const path of ["bench/test_example.py", "tools/tests/helper.py", "tools/stubs/helper.py",
      "tools/packcheck/game/Port.java", "tools/packcheck/fingerprint/Port.java", "bench/Port.java"]) {
      writeFileSync(join(root, path), path.endsWith(".java") ? java("Port", block + "\n" + block) : body);
    }
    expect(measure(root).copiedLines).toEqual({ "bench/example.py": 12 });
  } finally {
    rmSync(root, { recursive: true, force: true, maxRetries: 5 });
  }
});
