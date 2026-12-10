/**
 * Offline proof of bench/smallest-first.ts: every wide cloud workflow proves its setup on its smallest real case before
 * its matrix starts, refuses bad cache keys (comma, >512 chars, uncheckable step outputs) and broken script imports
 * before any job starts, skips the matrix hop on single-item runs, and never duplicates the canary entry.
 * Run: bun test bench/smallest-first.test.ts
 */
import { expect, test } from "bun:test";
import { mkdtempSync, mkdirSync, readdirSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join, relative } from "node:path";
import { affected, CHECKS } from "./run-tests.ts";
import {
  entryPointProblems,
  exposureEntries,
  jobNeeds,
  keyProblems,
  loadWorkflow,
  main,
  orderProblems,
  plan,
  ROOT,
  split,
  updateEntrySize,
  version,
  wideJobs,
  WORKFLOWS,
  type Workflow,
} from "./smallest-first.ts";

const PYTHON_EXE = process.env.PYTHON ?? (process.platform === "win32" ? "python" : "python3");

function allWorkflows(): Map<string, Workflow> {
  const out = new Map<string, Workflow>();
  for (const name of readdirSync(WORKFLOWS).filter((f) => f.endsWith(".yml")).sort()) {
    out.set(name, loadWorkflow(join(WORKFLOWS, name)));
  }
  return out;
}

function wfRunning(script: string): Workflow {
  return {
    on: { workflow_dispatch: {} },
    jobs: { summary: { steps: [{ run: script }] } },
  };
}

let cachedUpdates: string[] | null = null;
function realUpdates(): string[] {
  if (cachedUpdates) return cachedUpdates;
  const done = Bun.spawnSync([PYTHON_EXE, join(ROOT, "bench", "exposure.py"), "updates"], {
    cwd: ROOT,
    stdout: "pipe",
    stderr: "pipe",
  });
  expect(done.exitCode).toBe(0);
  return (cachedUpdates = JSON.parse(done.stdout.toString()) as string[]);
}

test("every workflow YAML parses cleanly and every wide matrix waits on its smallest-first job with valid imports", () => {
  const workflows = allWorkflows();
  for (const name of [
    "cloud-exposure.yml",
    "cloud-load.yml",
    "cloud-ports.yml",
    "cloud-packs.yml",
    "cloud-convert.yml",
    "stonecutter-nodes.yml",
    "port-check.yml",
  ]) {
    const wf = workflows.get(name)!;
    expect(wf).toBeDefined();
    expect(wideJobs(wf).length).toBeGreaterThan(0);
  }
  for (const [name, wf] of workflows) {
    expect(orderProblems(wf), `${name} order problems`).toEqual([]);
    expect(entryPointProblems(wf), `${name} entry point problems`).toEqual([]);
  }
}, 30_000);

test("a failing canary blocks matrix fan-out and summary jobs in every wide workflow", () => {
  const workflows = allWorkflows();
  for (const name of [
    "cloud-exposure.yml",
    "cloud-load.yml",
    "cloud-ports.yml",
    "cloud-packs.yml",
    "cloud-convert.yml",
    "stonecutter-nodes.yml",
    "port-check.yml",
  ]) {
    const wf = workflows.get(name)!;
    for (const [jobName, job] of wideJobs(wf)) {
      const expr = JSON.stringify(job.strategy?.matrix ?? "");
      if (expr.includes(".outputs.first")) continue;
      const firstNeed = jobNeeds(job).find((n) => n.endsWith("-first"));
      expect(firstNeed, `${name}:${jobName} needs a *-first canary job`).toBeDefined();
      // Without always() in if:, GitHub Actions skips the matrix job whenever its needed *-first job fails.
      expect(String(job.if ?? "")).not.toContain("always()");
      expect(String(job.if ?? "")).toContain(".outputs.rest != '[]'");
    }
  }
});

test("orderProblems catches missing canary, drifted steps, drifted env, missing empty-rest gate, and mismatched plan", () => {
  const exposure = loadWorkflow(join(WORKFLOWS, "cloud-exposure.yml"));

  const loose = structuredClone(exposure);
  loose.jobs!.update.needs = ["plan"];
  expect(orderProblems(loose).some((p) => p.includes("nothing proven first"))).toBe(true);

  const drifted = structuredClone(exposure);
  drifted.jobs!["update-first"].steps = drifted.jobs!["update-first"].steps!.slice(0, -1);
  expect(orderProblems(drifted).some((p) => p.includes("nothing proven first"))).toBe(true);

  const badEnv = structuredClone(exposure);
  badEnv.jobs!["update-first"].env = { UPDATE: "x" };
  expect(orderProblems(badEnv).some((p) => p.includes("other env"))).toBe(true);

  const noSkip = structuredClone(exposure);
  delete noSkip.jobs!.update.if;
  expect(orderProblems(noSkip).some((p) => p.includes("single-item runs skip the matrix"))).toBe(true);

  const wrongPlan = structuredClone(exposure);
  (wrongPlan.jobs!["update-first"].strategy!.matrix as Record<string, string>).update = "${{ fromJSON(needs.other.outputs.first) }}";
  expect(orderProblems(wrongPlan).some((p) => p.includes("same plan job"))).toBe(true);

  const prOnly = structuredClone(loose);
  prOnly.on = { pull_request: {} };
  expect(orderProblems(prOnly)).toEqual([]);
});

test("cache keys pass for every real exposure and load entry, and reject commas, >512 chars, and step outputs", () => {
  const exposure = loadWorkflow(join(WORKFLOWS, "cloud-exposure.yml"));
  const load = loadWorkflow(join(WORKFLOWS, "cloud-load.yml"));
  const updates = realUpdates();

  expect(updates.length).toBeGreaterThan(50);
  expect(keyProblems(exposure, exposureEntries(updates))).toEqual([]);
  expect(keyProblems(load, ["fabric:1.21.1:1.21.2", "neoforge:1.21.1:1.21.2"])).toEqual([]);

  // Comma key refused both directly in cloud-exposure and through ./.github/actions/downloads in cloud-load.
  const commaDirect = keyProblems(exposure, [{ update: "fabric:1.20.1:1.21,1.21.1", key: "fabric:1.20.1:1.21,1.21.1", prefix: "fabric:1.20.1:" }]);
  expect(commaDirect.length).toBeGreaterThan(0);
  expect(commaDirect.every((p) => p.includes("comma"))).toBe(true);

  const commaDownload = keyProblems(load, ["fabric:1.20.1:1.21,1.21.1"]);
  expect(commaDownload.length).toBeGreaterThan(0);
  expect(commaDownload.every((p) => p.includes("comma"))).toBe(true);

  const tooLong = keyProblems(exposure, [{ update: "u", key: "fabric:1.20.1:" + Array(120).fill("1.21").join("+"), prefix: "fabric:1.20.1:" }]);
  expect(tooLong.some((p) => p.includes("over GitHub's 512"))).toBe(true);

  // Uncheckable step output in cache key is refused.
  const hidden = structuredClone(exposure);
  for (const step of hidden.jobs!.update.steps!) {
    if (step.uses?.startsWith("actions/cache")) {
      step.with!.key = "${{ steps.release.outputs.job }}-${{ github.run_id }}";
    }
  }
  expect(keyProblems(hidden, exposureEntries(updates.slice(0, 1))).some((p) => p.includes("build the key from matrix values"))).toBe(true);

  // Local composite action cache key checked with its given inputs.
  mkdirSync(join(ROOT, ".runs"), { recursive: true });
  const dir = mkdtempSync(join(ROOT, ".runs", "sf-action-"));
  try {
    writeFileSync(
      join(dir, "action.yml"),
      "runs:\n  using: composite\n  steps:\n    - uses: actions/cache/restore@v4\n      with:\n        key: k-${{ inputs.what }}\n",
      "utf8",
    );
    const relAction = "./" + relative(ROOT, dir).replaceAll("\\", "/");
    const wf: Workflow = {
      on: { workflow_dispatch: {} },
      jobs: {
        m: {
          strategy: { matrix: { u: "${{ fromJSON(needs.plan.outputs.rest) }}" } },
          steps: [{ uses: relAction, with: { what: "${{ matrix.u }}" } }],
        },
      },
    };
    expect(keyProblems(wf, ["a,b"]).length).toBeGreaterThan(0);
    expect(keyProblems(wf, ["a+b"])).toEqual([]);
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
}, 30_000);

test("entryPointProblems catches broken Python and Bun/TS scripts and imports before any job starts", () => {
  const real = `python -c "import sys; sys.path.insert(0, 'bench'); from portboard.gameload import load_plan; print(load_plan)"`;
  expect(entryPointProblems(wfRunning(real))).toEqual([]);

  const moved = real.replace("load_plan", "plan_load");
  expect(entryPointProblems(wfRunning(moved)).some((p) => p.includes("has no plan_load"))).toBe(true);

  const heredoc = `python3 - <<'EOF' >> "$GITHUB_OUTPUT"\nimport sys\nsys.path.insert(0, 'bench')\nfrom portboard import nosuchmodule\nEOF\n`;
  expect(entryPointProblems(wfRunning(heredoc)).some((p) => p.includes("nosuchmodule"))).toBe(true);

  expect(entryPointProblems(wfRunning("python bench/no_such_script.py run")).some((p) => p.includes("not there"))).toBe(true);
  expect(entryPointProblems(wfRunning("bun bench/no_such_script.ts run")).some((p) => p.includes("not there"))).toBe(true);

  // Follow lazy imports inside functions of called Python scripts, and relative imports inside TS scripts.
  const dir = mkdtempSync(join(ROOT, "bench", ".sf-tmp-"));
  try {
    const pyScript = join(dir, "entry.py");
    writeFileSync(pyScript, "import sys\n\ndef later():\n    from portboard.board import no_such_name\n", "utf8");
    const pyRel = relative(ROOT, pyScript).replaceAll("\\", "/");
    expect(entryPointProblems(wfRunning(`python ${pyRel} x`)).some((p) => p.includes("has no no_such_name"))).toBe(true);

    const tsScript = join(dir, "entry.ts");
    writeFileSync(tsScript, `import { missing } from "./no-such-helper.ts";\nconsole.log(missing);\n`, "utf8");
    const tsRel = relative(ROOT, tsScript).replaceAll("\\", "/");
    expect(entryPointProblems(wfRunning(`bun ${tsRel}`)).some((p) => p.includes("not there"))).toBe(true);
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
});

test("split picks the smallest canary first, fans out remaining items without duplication, and skips matrix on single-item runs", () => {
  const updates = realUpdates();
  const [first, rest] = split(updates, updateEntrySize);
  expect(rest).not.toContain(first);
  expect(rest.length).toBe(updates.length - 1);
  const [loader, frm, to] = first.split(":");
  expect(loader).toBe("fabric");
  expect(to).not.toContain(",");
  expect(version(frm).slice(0, 2)).toEqual(version(to).slice(0, 2));

  // Jump vs same-family update; multi-target batch vs single-target update.
  expect(split(["neoforge:1.21.1:26.3", "neoforge:1.21.1:1.21.2"], updateEntrySize)[0]).toBe("neoforge:1.21.1:1.21.2");
  expect(split(["fabric:1.15:1.15.1,1.15.2", "fabric:1.15:1.15.1"], updateEntrySize)[0]).toBe("fabric:1.15:1.15.1");

  const dir = mkdtempSync(join(tmpdir(), "sf-plan-"));
  try {
    // Single-item run emits rest=[] so the matrix job is skipped (no extra canary hop).
    const singleOut = join(dir, "single.out");
    const res = plan(["neoforge:1.21.1:1.21.2"], updateEntrySize, "single", {
      workflow: join(WORKFLOWS, "cloud-load.yml"),
      out: singleOut,
    });
    expect(res).toEqual({ first: ["neoforge:1.21.1:1.21.2"], rest: [] });
    expect(readFileSync(singleOut, "utf8")).toBe('first=["neoforge:1.21.1:1.21.2"]\nrest=[]\n');

    // Empty plan with allowEmpty emits first=[] and rest=[]; without allowEmpty throws.
    const emptyOut = join(dir, "empty.out");
    plan([], updateEntrySize, "empty", { workflow: join(WORKFLOWS, "cloud-load.yml"), out: emptyOut, allowEmpty: true });
    expect(readFileSync(emptyOut, "utf8")).toBe("first=[]\nrest=[]\n");
    expect(() =>
      plan([], updateEntrySize, "empty", { workflow: join(WORKFLOWS, "cloud-load.yml"), out: join(dir, "unused") }),
    ).toThrow("no entry");

    // Bad cache key aborts before writing GITHUB_OUTPUT.
    const badOut = join(dir, "bad.out");
    expect(() =>
      plan(["fabric:1.20.1:1.21,1.21.1"], updateEntrySize, "bad", {
        workflow: join(WORKFLOWS, "cloud-load.yml"),
        out: badOut,
      }),
    ).toThrow("comma");
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
}, 30_000);

test("CLI subcommands produce valid first/rest outputs for real repo corpora", () => {
  const dir = mkdtempSync(join(tmpdir(), "sf-cli-"));
  const origRef = process.env.GITHUB_WORKFLOW_REF;
  const origOut = process.env.GITHUB_OUTPUT;
  const origSum = process.env.GITHUB_STEP_SUMMARY;
  delete process.env.GITHUB_STEP_SUMMARY;
  try {
    const runCmd = (wfName: string, argv: string[]) => {
      const outFile = join(dir, `${wfName}-${Math.random().toString(36).slice(2)}.out`);
      process.env.GITHUB_WORKFLOW_REF = `owner/repo/.github/workflows/${wfName}@refs/heads/main`;
      process.env.GITHUB_OUTPUT = outFile;
      expect(main(argv)).toBe(0);
      const parsed: Record<string, unknown> = {};
      for (const line of readFileSync(outFile, "utf8").trim().split(/\r?\n/)) {
        const eq = line.indexOf("=");
        parsed[line.slice(0, eq)] = JSON.parse(line.slice(eq + 1));
      }
      return parsed;
    };

    const exp = runCmd("cloud-exposure.yml", ["exposure", JSON.stringify(["neoforge:1.21.1:26.3", "fabric:1.20.1:1.21,1.21.1", "fabric:1.21.1:1.21.2"])]);
    expect(exp.first).toEqual([{ update: "fabric:1.21.1:1.21.2", key: "fabric:1.21.1:1.21.2", prefix: "fabric:1.21.1:" }]);
    expect((exp.rest as { key: string }[]).map((x) => x.key)).toEqual(["neoforge:1.21.1:26.3", "fabric:1.20.1:1.21+1.21.1"]);

    const conv = runCmd("cloud-convert.yml", ["convert", "all"]);
    expect((conv.first as string[]).length).toBe(1);
    expect((conv.rest as string[])).not.toContain((conv.first as string[])[0]);

    const packs = runCmd("cloud-packs.yml", ["packs", "all", "bench/pack-sweep/corpus.json"]);
    expect((packs.first as string[]).length).toBe(1);
    expect((packs.rest as string[])).not.toContain((packs.first as string[])[0]);

    const board = runCmd("cloud-ports.yml", ["ports", "board", "all"]);
    expect((board.first as string[]).length).toBe(1);
    expect((board.rest as string[])).not.toContain((board.first as string[])[0]);

    const srcBase = runCmd("cloud-ports.yml", ["source-baseline", JSON.stringify(["neoforge:a,b,c", "fabric:d", "fabric:e,f"])]);
    expect(srcBase.first).toEqual(["fabric:d"]);
    expect(srcBase.rest).toEqual(["neoforge:a,b,c", "fabric:e,f"]);

    const srcEmpty = runCmd("cloud-ports.yml", ["source-ports", "[]"]);
    expect(srcEmpty).toEqual({ first: [], rest: [] });

    const nodesFile = join(dir, "nodes.json");
    writeFileSync(nodesFile, JSON.stringify([{ mod: "ias-all", node: "1.20.1-forge" }, { mod: "diorama-all", node: "1.21.1-fabric" }]));
    const stone = runCmd("stonecutter-nodes.yml", ["stonecutter", nodesFile]);
    expect(stone.first).toEqual([{ mod: "diorama-all", node: "1.21.1-fabric" }]);
    expect(stone.rest).toEqual([{ mod: "ias-all", node: "1.20.1-forge" }]);

    const pcFile = join(dir, "pc.json");
    writeFileSync(pcFile, JSON.stringify({ jobs: [{ loader: "neoforge", from: "1.21.1", to: "26.3" }, { loader: "fabric", from: "1.21.1", to: "1.21.2" }] }));
    const pc = runCmd("port-check.yml", ["port-check", pcFile]);
    expect(pc.first).toEqual([{ loader: "fabric", from: "1.21.1", to: "1.21.2" }]);
    expect(pc.rest).toEqual([{ loader: "neoforge", from: "1.21.1", to: "26.3" }]);
    expect((pc.jobs as unknown[]).length).toBe(2);
  } finally {
    if (origRef === undefined) delete process.env.GITHUB_WORKFLOW_REF;
    else process.env.GITHUB_WORKFLOW_REF = origRef;
    if (origOut === undefined) delete process.env.GITHUB_OUTPUT;
    else process.env.GITHUB_OUTPUT = origOut;
    if (origSum !== undefined) process.env.GITHUB_STEP_SUMMARY = origSum;
    rmSync(dir, { recursive: true, force: true });
  }
}, 30_000);

test("bench/run-tests.ts schedules bun-tests whenever a workflow or local action changes", () => {
  const names = Object.keys(CHECKS);
  expect(affected([".github/workflows/cloud-exposure.yml"], names).checks.has("bun-tests")).toBe(true);
  expect(affected([".github/actions/downloads/action.yml"], names).checks.has("bun-tests")).toBe(true);
});
