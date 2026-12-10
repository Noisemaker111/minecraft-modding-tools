#!/usr/bin/env bun
/**
 * Smallest first: every wide cloud workflow proves its setup on its smallest real case before its matrix starts.
 *
 *     bun bench/smallest-first.ts exposure '<updates-json>'                cloud-exposure.yml: {update, key, prefix}
 *     bun bench/smallest-first.ts updates '<updates-json>'                 cloud-load.yml: LOADER:FROM:TO entries
 *     bun bench/smallest-first.ts convert '<mods-csv>'                     cloud-convert.yml: corpus + last run times
 *     bun bench/smallest-first.ts packs '<packs-csv>' '<corpus-path>'      cloud-packs.yml: fewest bytes first, rest biggest-first
 *     bun bench/smallest-first.ts ports <board|sweep> '<cases-csv>' [file] cloud-ports.yml: board or sweep entries
 *     bun bench/smallest-first.ts source-baseline '<jobs-json>'            cloud-ports.yml: source baseline jobs
 *     bun bench/smallest-first.ts source-ports '<jobs-json>'               cloud-ports.yml: source port jobs (empty allowed)
 *     bun bench/smallest-first.ts stonecutter '<nodes-json-file>'          stonecutter-nodes.yml: non-Forge oldest first
 *     bun bench/smallest-first.ts port-check '<plan-json-file>'            port-check.yml: smallest pair first (empty allowed)
 *     bun bench/smallest-first.ts check [WORKFLOW ...]                     offline check of workflows (order + entry points)
 *
 * On 2026-11-23 hours of cloud runs died on setup that one small job would have shown in two minutes: a 73-job scoreboard
 * on a comma in a cache key (GitHub refuses the key before any port runs), a step importing a function a file split had
 * moved, a server and a client racing on one install folder. Each showed only after the whole matrix had started.
 *
 * Every workflow a person or a release starts with a dynamic (fromJSON) matrix runs that matrix in two jobs sharing the
 * same steps and env via YAML anchors: a *-first job runs the single smallest real entry, and the matrix runs the rest
 * only after *-first passes (or is skipped when rest is empty). The first entry is a real result that joins the summary,
 * so the order costs no runner time, only the smallest case's wall minutes. bench/smallest-first.test.ts enforces this.
 *
 * Before any job starts, plan() also checks in seconds what one entry cannot prove for the rest:
 * - every actions/cache key and restore-key (including inside local composite actions) for every entry against GitHub's
 *   rules (no comma, at most 512 chars, at most 10 keys, and no uncheckable step outputs);
 * - every Bun/TypeScript and Python script or inline snippet any job of the workflow runs, verifying every file exists
 *   and every Python import resolves through the repository's own modules.
 */
import { appendFileSync, existsSync, readdirSync, readFileSync } from "node:fs";
import { dirname, join, relative, resolve } from "node:path";

export const ROOT = resolve(import.meta.dir, "..");
export const WORKFLOWS = join(ROOT, ".github", "workflows");
const WINDOWS = process.platform === "win32";
const PYTHON_EXE = process.env.PYTHON ?? (WINDOWS ? "python" : "python3");

/** What @actions/cache's checkKey refuses: >512 chars, a comma, or >10 keys in one step. */
export const KEY_LENGTH = 512;
export const KEY_COUNT = 10;

/** Triggers that start a sweep or on-demand run; pull_request-only workflows are sized to the PR. */
export const STARTED = new Set([
  "workflow_dispatch",
  "push",
  "schedule",
  "workflow_call",
  "release",
  "repository_dispatch",
]);

export type WorkflowStep = {
  id?: string;
  name?: string;
  uses?: string;
  run?: string;
  if?: string;
  with?: Record<string, unknown>;
  env?: Record<string, unknown>;
};

export type WorkflowJob = {
  name?: string;
  needs?: string | string[];
  if?: string;
  "runs-on"?: unknown;
  strategy?: {
    matrix?: string | Record<string, unknown>;
    "fail-fast"?: boolean;
    "max-parallel"?: number;
  };
  env?: Record<string, unknown>;
  steps?: WorkflowStep[];
  outputs?: Record<string, unknown>;
};

export type Workflow = {
  name?: string;
  on?: string | string[] | Record<string, unknown>;
  jobs?: Record<string, WorkflowJob>;
};

export type SizeKey = (number | string)[];

// ---------------------------------------------------------------------------------------------- YAML loading & structure

/** Parses a workflow or composite action YAML file with Bun's native YAML 1.2 parser (resolving anchors/aliases). */
export function loadWorkflow(path: string): Workflow {
  const text = readFileSync(path, "utf8");
  const data = Bun.YAML.parse(text) as Record<string, unknown> | null;
  if (!data || typeof data !== "object") {
    throw new Error(`${path}: YAML did not parse to a mapping`);
  }
  if ("true" in data && !("on" in data)) {
    data.on = data.true;
    delete data.true;
  }
  return data as Workflow;
}

export function triggers(wf: Workflow): Set<string> {
  const on = wf.on;
  if (!on) return new Set();
  if (typeof on === "string") return new Set([on]);
  if (Array.isArray(on)) return new Set(on.map(String));
  return new Set(Object.keys(on));
}

export function dynamicMatrix(job: WorkflowJob): [string, string] | null {
  const matrix = job.strategy?.matrix;
  if (typeof matrix === "string" && matrix.includes("fromJSON(")) {
    return ["include", matrix];
  }
  if (matrix && typeof matrix === "object") {
    for (const [name, value] of Object.entries(matrix)) {
      if (typeof value === "string" && value.includes("fromJSON(")) {
        return [name, value];
      }
    }
  }
  return null;
}

export function jobNeeds(job: WorkflowJob): string[] {
  const n = job.needs;
  if (!n) return [];
  return typeof n === "string" ? [n] : [...n];
}

/** Dynamic matrix jobs in workflows started by a person, push, schedule, call, or release. */
export function wideJobs(wf: Workflow): [string, WorkflowJob][] {
  const tr = triggers(wf);
  if (![...tr].some((t) => STARTED.has(t))) return [];
  const jobs = wf.jobs ?? {};
  return Object.entries(jobs).filter(([, job]) => dynamicMatrix(job) !== null);
}

function outputSource(expr: string): string | null {
  const m = /needs\.([\w-]+)\.outputs\.(first|rest)\b/.exec(expr);
  return m ? m[1] : null;
}

/** Verifies every wide matrix job waits on a *-first job with identical steps and env, and skips when rest is empty. */
export function orderProblems(wf: Workflow): string[] {
  const jobs = wf.jobs ?? {};
  const out: string[] = [];
  for (const [name, job] of wideJobs(wf)) {
    const dyn = dynamicMatrix(job);
    if (!dyn) continue;
    const [variable, expr] = dyn;
    if (expr.includes(".outputs.first")) continue;

    const firsts = jobNeeds(job).filter(
      (n) => n in jobs && Bun.deepEquals(jobs[n].steps, job.steps) && dynamicMatrix(jobs[n]) !== null,
    );
    if (!firsts.length) {
      out.push(
        `job ${name}: its matrix (${expr}) starts with nothing proven first. Give it a job with the same steps ` +
          `(steps: &${name}-steps here, steps: *${name}-steps there) whose matrix is the plan's first entry, ` +
          `and list that job in ${name}'s needs (bench/smallest-first.ts)`,
      );
      continue;
    }
    const firstName = firsts[0];
    const first = jobs[firstName];
    const fdyn = dynamicMatrix(first)!;
    const [fvar, fexpr] = fdyn;
    if (fvar !== variable || !fexpr.includes(".outputs.first") || !expr.includes(".outputs.rest")) {
      out.push(
        `job ${name}: its matrix must be the plan's rest (${expr}) and ${firstName}'s the plan's first (${fexpr}), over the same variable`,
      );
    } else if (outputSource(expr) !== outputSource(fexpr)) {
      out.push(
        `job ${name}: its matrix (${expr}) and ${firstName}'s (${fexpr}) must come from the same plan job`,
      );
    }
    if (!Bun.deepEquals(first.env, job.env)) {
      out.push(
        `job ${name}: ${firstName} runs with other env than it does; share it (env: &${name}-env / env: *${name}-env)`,
      );
    }
    const gate = String(job.if ?? "");
    if (!gate.includes(".outputs.rest != '[]'") && !gate.includes('.outputs.rest != "[]"')) {
      out.push(
        `job ${name}: must skip when rest is empty (add needs.<plan>.outputs.rest != '[]' to if:) so single-item runs skip the matrix`,
      );
    }
  }
  return out;
}

// ---------------------------------------------------------------------------------------------- sizing & splitting

export function version(v: string): number[] {
  return (v.match(/\d+/g) ?? []).map(Number);
}

/** Lexicographic comparator over mixed number/string size keys. */
export function compareSize(a: SizeKey, b: SizeKey): number {
  const len = Math.max(a.length, b.length);
  for (let i = 0; i < len; i++) {
    const av = a[i];
    const bv = b[i];
    if (av === bv) continue;
    if (av === undefined) return -1;
    if (bv === undefined) return 1;
    if (typeof av === "number" && typeof bv === "number") return av - bv;
    return String(av).localeCompare(String(bv));
  }
  return 0;
}

function compareVersions(a: number[], b: number[]): number {
  const len = Math.max(a.length, b.length);
  for (let i = 0; i < len; i++) {
    const d = (a[i] ?? 0) - (b[i] ?? 0);
    if (d !== 0) return d;
  }
  return 0;
}

/**
 * Smallest-first order for a port update: Fabric before NeoForge (no decompiling), single-target before multi-target
 * batches, forward update within one release family (fewest changes), forward before backport, then oldest game.
 */
export function updateSize(loader: string, frm: string, to: string): SizeKey {
  const targets = to.split(",").map((s) => s.trim()).filter(Boolean);
  const firstTo = targets[0] ?? to;
  const f = version(frm);
  const t = version(firstTo);
  const sameFamily = f[0] === t[0] && f[1] === t[1];
  const cmp = compareVersions(t, f);
  const forwardSameFamily = sameFamily && cmp > 0;
  const backport = cmp < 0;
  return [
    loader !== "fabric" ? 1 : 0,
    targets.length,
    forwardSameFamily ? 0 : 1,
    backport ? 1 : 0,
    f[0] ?? 0,
    f[1] ?? 0,
    f[2] ?? 0,
    t[0] ?? 0,
    t[1] ?? 0,
    t[2] ?? 0,
  ];
}

export function updateEntrySize(entry: string | { update: string }): SizeKey {
  const raw = typeof entry === "string" ? entry : entry.update;
  const [loader, frm, to] = raw.split(":");
  return updateSize(loader, frm, to);
}

/** Returns [smallest, remaining] preserving the plan's original order for remaining, with no duplicates. */
export function split<T>(entries: T[], size: (entry: T) => SizeKey): [T, T[]] {
  if (!entries.length) {
    throw new Error("the plan has no entry to run");
  }
  let best = 0;
  let bestSize = size(entries[0]);
  for (let i = 1; i < entries.length; i++) {
    const cur = size(entries[i]);
    if (compareSize(cur, bestSize) < 0) {
      best = i;
      bestSize = cur;
    }
  }
  return [entries[best], [...entries.slice(0, best), ...entries.slice(best + 1)]];
}

// ---------------------------------------------------------------------------------------------- cache key checks

const EXPR = /\$\{\{\s*(.*?)\s*\}\}/g;
const PLACEHOLDERS: Record<string, string> = {
  "github.run_id": "9".repeat(11),
  "github.run_attempt": "99",
  "github.run_number": "99999",
  "github.sha": "f".repeat(40),
  "strategy.job-index": "999",
  "runner.os": "Windows",
  "runner.arch": "ARM64",
};

class UnknownExpr extends Error {
  constructor(public readonly expr: string) {
    super(expr);
  }
}

export function expandExpr(text: unknown, values: Record<string, string>): string {
  return String(text ?? "").replace(EXPR, (_, rawExpr: string) => {
    const expr = rawExpr.trim();
    if (expr in values) return values[expr];
    if (expr in PLACEHOLDERS) return PLACEHOLDERS[expr];
    if (/^hashFiles\(.*\)$/.test(expr)) return "f".repeat(64);
    throw new UnknownExpr(expr);
  });
}

type CacheStep = {
  where: string;
  given: Record<string, unknown>;
  scope: Record<string, string>;
};

function collectCacheSteps(steps: WorkflowStep[] | undefined, values: Record<string, string>, where: string): CacheStep[] {
  const out: CacheStep[] = [];
  for (let i = 0; i < (steps?.length ?? 0); i++) {
    const step = steps![i];
    const uses = step.uses ?? "";
    const label = `${where} step ${step.name || uses || i + 1}`;
    if (uses.startsWith("actions/cache")) {
      out.push({ where: label, given: (step.with ?? {}) as Record<string, unknown>, scope: values });
    } else if (uses.startsWith("./")) {
      const actionPath = join(ROOT, uses, "action.yml");
      const action = loadWorkflow(actionPath) as Record<string, unknown>;
      const given: Record<string, string> = {};
      for (const [k, v] of Object.entries(step.with ?? {})) {
        given[`inputs.${k}`] = expandExpr(v, values);
      }
      const inputsSpec = (action.inputs ?? {}) as Record<string, { default?: unknown }>;
      for (const [k, spec] of Object.entries(inputsSpec)) {
        if (!(`inputs.${k}` in given) && spec && typeof spec === "object" && "default" in spec) {
          given[`inputs.${k}`] = String(spec.default);
        }
      }
      const runs = (action.runs ?? {}) as { steps?: WorkflowStep[] };
      out.push(...collectCacheSteps(runs.steps, { ...values, ...given }, `${label} (${uses})`));
    }
  }
  return out;
}

/** Validates every actions/cache key and restore-key (including inside composite actions) for every planned entry. */
export function keyProblems(wf: Workflow, entries: unknown[], onlyJobs?: string[]): string[] {
  const out = new Set<string>();
  for (const [name, job] of wideJobs(wf)) {
    if (onlyJobs && !onlyJobs.includes(name)) continue;
    const dyn = dynamicMatrix(job);
    if (!dyn) continue;
    const [variable, expr] = dyn;
    if (expr.includes(".outputs.first")) continue;

    for (const entry of entries) {
      const values: Record<string, string> = { "github.job": name };
      if (entry && typeof entry === "object" && !Array.isArray(entry)) {
        const prefix = variable === "include" ? "matrix." : `matrix.${variable}.`;
        for (const [k, v] of Object.entries(entry as Record<string, unknown>)) {
          values[prefix + k] = String(v);
        }
      } else {
        values[`matrix.${variable}`] = String(entry);
      }
      const labelEntry = typeof entry === "string" ? entry : JSON.stringify(entry);
      let cacheSteps: CacheStep[];
      try {
        cacheSteps = collectCacheSteps(job.steps, values, `job ${name}`);
      } catch (e) {
        if (e instanceof UnknownExpr) {
          out.add(
            `job ${name}: composite action input uses \${{ ${e.expr} }}, which the plan cannot work out for every entry; ` +
              `build the key from matrix values (the plan can give each entry one)`,
          );
          break;
        }
        throw e;
      }
      for (const { where, given, scope } of cacheSteps) {
        let keys: string[];
        try {
          keys = [expandExpr(given.key ?? "", scope)];
          const restore = expandExpr(given["restore-keys"] ?? "", scope);
          for (const line of restore.split(/\r?\n/)) {
            if (line.trim()) keys.push(line.trim());
          }
        } catch (e) {
          if (e instanceof UnknownExpr) {
            out.add(
              `${where}: the cache key uses \${{ ${e.expr} }}, which the plan cannot work out for every entry; ` +
                `build the key from matrix values (the plan can give each entry one)`,
            );
            break;
          }
          throw e;
        }
        for (const key of keys) {
          if (key.includes(",")) {
            out.add(`${where}, entry ${labelEntry}: cache key ${JSON.stringify(key)} holds a comma, which GitHub refuses`);
          }
          if (key.length > KEY_LENGTH) {
            out.add(
              `${where}, entry ${labelEntry}: cache key ${JSON.stringify(key.slice(0, 60))}... is ${key.length} characters, over GitHub's ${KEY_LENGTH}`,
            );
          }
        }
        if (keys.length > KEY_COUNT) {
          out.add(`${where}, entry ${labelEntry}: ${keys.length} cache keys, over GitHub's ${KEY_COUNT}`);
        }
      }
    }
  }
  return [...out];
}

// ---------------------------------------------------------------------------------------------- script & import checks

const PY_FILE = /\bpython3?(?:\s+-[A-Za-z]+)*\s+((?:\.\/)?(?:bench|tools)\/[\w./-]+\.py)\b/g;
const PY_HEREDOC = /\bpython3?\s+-(?:[ \t]+[^\n<]*?)?[ \t]*<<-?[ \t]*['"]?(\w+)['"]?[^\n]*\n([\s\S]*?)\n[ \t]*\1[ \t]*(?=\r?\n|$)/gm;
const PY_INLINE = /\bpython3?\s+-c\s+("(?:[^"\\]|\\.)*"|'[^']*')/g;
const BUN_FILE = /\bbun(?:\s+run)?\s+((?:\.\/)?(?:bench|tools)\/[\w./-]+\.ts)\b/g;
const TS_REL_IMPORT = /(?:import|export)\s+(?:[^'"]*?\s+from\s+)?["'](\.[^"']+)["']/g;

function runScripts(steps: WorkflowStep[] | undefined, where: string): [string, string][] {
  const out: [string, string][] = [];
  for (let i = 0; i < (steps?.length ?? 0); i++) {
    const step = steps![i];
    const label = `${where} step ${step.name || step.uses || i + 1}`;
    if (typeof step.run === "string") {
      out.push([label, step.run]);
    }
    const uses = step.uses ?? "";
    if (uses.startsWith("./")) {
      const action = loadWorkflow(join(ROOT, uses, "action.yml")) as { runs?: { steps?: WorkflowStep[] } };
      out.push(...runScripts(action.runs?.steps, `${label} (${uses})`));
    }
  }
  return out;
}

/** Checks that a TypeScript file and its relative local imports exist on disk. */
function tsFileProblems(where: string, relPath: string, seen: Set<string>): string[] {
  const full = join(ROOT, relPath);
  if (!existsSync(full)) {
    return [`${where}: runs ${relPath}, which is not there`];
  }
  if (seen.has(full)) return [];
  seen.add(full);
  const out: string[] = [];
  const text = readFileSync(full, "utf8");
  for (const m of text.matchAll(TS_REL_IMPORT)) {
    const spec = m[1];
    const base = resolve(dirname(full), spec);
    const candidates = [base, `${base}.ts`, `${base}.js`, join(base, "index.ts")];
    const found = candidates.find((c) => existsSync(c));
    if (!found) {
      out.push(`${where}: ${relPath} imports ${spec}, which is not there`);
    } else if (found.endsWith(".ts")) {
      out.push(...tsFileProblems(where, relative(ROOT, found).replaceAll("\\", "/"), seen));
    }
  }
  return out;
}

/**
 * Python AST + importlib verifier run once per workflow check via stdin JSON, so Python syntax errors, missing
 * modules, moved names, and lazy imports inside functions are caught against the real Python stdlib & repo modules.
 */
const PY_CHECK_SCRIPT = `
import ast, importlib.util, json, sys
from pathlib import Path

req = json.loads(sys.stdin.read())
ROOT = Path(req["root"])
roots = [ROOT / "bench", ROOT / "tools", ROOT]

def find_module(name, search):
    for root in search:
        base = root.joinpath(*name.split("."))
        if base.with_suffix(".py").is_file(): return base.with_suffix(".py")
        if (base / "__init__.py").is_file(): return base / "__init__.py"
        if base.is_dir() and any(base.glob("*.py")): return base
    return None

def defined(tree):
    names = set()
    def walk(body):
        for node in body:
            if isinstance(node, (ast.FunctionDef, ast.AsyncFunctionDef, ast.ClassDef)):
                names.add(node.name)
                if node.name == "__getattr__": return False
            elif isinstance(node, (ast.Assign, ast.AnnAssign, ast.AugAssign)):
                targets = node.targets if isinstance(node, ast.Assign) else [node.target]
                for target in targets:
                    names.update(n.id for n in ast.walk(target) if isinstance(n, ast.Name))
            elif isinstance(node, (ast.Import, ast.ImportFrom)):
                for alias in node.names:
                    if alias.name == "*": return False
                    names.add(alias.asname or alias.name.split(".")[0])
            elif isinstance(node, (ast.If, ast.Try, ast.With, ast.For, ast.While)):
                for part in ("body", "orelse", "finalbody"):
                    if walk(getattr(node, part, []) or []) is False: return False
                for handler in getattr(node, "handlers", []):
                    if walk(handler.body) is False: return False
        return True
    return names if walk(tree.body) else None

def guarded(tree):
    out = set()
    for node in ast.walk(tree):
        if isinstance(node, ast.Try) and any(
            h.type is None or any(isinstance(n, ast.Name) and n.id in ("ImportError", "ModuleNotFoundError", "Exception") for n in ast.walk(h.type))
            for h in node.handlers
        ):
            for part in node.body:
                out.update(id(n) for n in ast.walk(part) if isinstance(n, (ast.Import, ast.ImportFrom)))
    return out

def import_problems(source, path, seen):
    try:
        tree = ast.parse(source, filename=str(path or "<inline>"))
    except SyntaxError as e:
        return [f"{path or 'inline Python'}: does not parse ({e.msg}, line {e.lineno}); a script the plan cannot read cannot be checked"]
    optional = guarded(tree)
    out = []
    here = [path.parent] if path else []
    for node in ast.walk(tree):
        if not isinstance(node, (ast.Import, ast.ImportFrom)) or id(node) in optional:
            continue
        if isinstance(node, ast.ImportFrom) and node.level:
            package = path.parent
            for _ in range(node.level - 1): package = package.parent
            wanted = [(".".join(filter(None, [node.module])), [a.name for a in node.names], [package])]
        elif isinstance(node, ast.ImportFrom):
            wanted = [(node.module, [a.name for a in node.names], here + roots)]
        else:
            wanted = [(a.name, [], here + roots) for a in node.names]
        for module, names, where in wanted:
            found = find_module(module, where) if module else (where[0] / "__init__.py" if (where[0] / "__init__.py").is_file() else where[0])
            if found is None:
                if importlib.util.find_spec(module.split(".")[0]) is None:
                    out.append(f"{path or 'inline Python'}:{node.lineno}: no module {module}")
                continue
            if found.is_dir():
                for n in names:
                    if find_module(n, [found]) is None:
                        out.append(f"{path or 'inline Python'}:{node.lineno}: {module} has no {n}")
                continue
            tree_of = ast.parse(found.read_text(encoding="utf-8"), filename=str(found))
            have = defined(tree_of)
            for n in names:
                if n != "*" and have is not None and n not in have and find_module(n, [found.parent]) is None:
                    out.append(f"{path or 'inline Python'}:{node.lineno}: {module} ({found.relative_to(ROOT).as_posix()}) has no {n}")
            if found not in seen:
                seen.add(found)
                out += import_problems(found.read_text(encoding="utf-8"), found, seen)
    return out

out, seen = [], set()
for item in req["calls"]:
    where = item["where"]
    if item["script"] is not None:
        p = ROOT / item["script"]
        if not p.is_file():
            out.append(f"{where}: runs {item['script']}, which is not there")
        elif p not in seen:
            seen.add(p)
            out += [f"{where}: {msg}" for msg in import_problems(p.read_text(encoding="utf-8"), p, seen)]
    else:
        out += [f"{where}: {msg}" for msg in import_problems(item["inline"], None, seen)]
print(json.dumps(list(dict.fromkeys(out))))
`;

type PyCall = { where: string; script: string | null; inline: string | null };

/** Checks every Bun/TS and Python script or inline snippet any job of the workflow runs. */
export function entryPointProblems(wf: Workflow): string[] {
  const out = new Set<string>();
  const tsSeen = new Set<string>();
  const pyCalls: PyCall[] = [];

  for (const [name, job] of Object.entries(wf.jobs ?? {})) {
    for (const [where, script] of runScripts(job.steps, `job ${name}`)) {
      for (const m of script.matchAll(BUN_FILE)) {
        const rel = m[1].replace(/^\.\//, "");
        for (const p of tsFileProblems(where, rel, tsSeen)) out.add(p);
      }
      for (const m of script.matchAll(PY_FILE)) {
        pyCalls.push({ where, script: m[1].replace(/^\.\//, ""), inline: null });
      }
      for (const m of script.matchAll(PY_HEREDOC)) {
        pyCalls.push({ where, script: null, inline: m[2] });
      }
      for (const m of script.matchAll(PY_INLINE)) {
        const quoted = m[1];
        const code = quoted.startsWith('"') ? quoted.slice(1, -1).replaceAll('\\"', '"') : quoted.slice(1, -1);
        pyCalls.push({ where, script: null, inline: code });
      }
    }
  }

  if (pyCalls.length) {
    const done = Bun.spawnSync([PYTHON_EXE, "-c", PY_CHECK_SCRIPT], {
      cwd: ROOT,
      stdin: Buffer.from(JSON.stringify({ root: ROOT, calls: pyCalls }), "utf8"),
      stdout: "pipe",
      stderr: "pipe",
    });
    if (done.exitCode !== 0) {
      throw new Error(`Python import check failed: ${done.stderr.toString().trim() || done.stdout.toString().trim()}`);
    }
    for (const p of JSON.parse(done.stdout.toString()) as string[]) {
      out.add(p);
    }
  }

  return [...out];
}

// ---------------------------------------------------------------------------------------------- plan step

export function thisWorkflow(): string {
  const ref = process.env.GITHUB_WORKFLOW_REF ?? "";
  const m = /(\.github\/workflows\/[^@]+)@/.exec(ref);
  if (!m) {
    throw new Error("not in a GitHub Actions job (no GITHUB_WORKFLOW_REF): pass the workflow file");
  }
  return join(ROOT, m[1]);
}

export type PlanOptions = {
  workflow?: string;
  out?: string;
  allowEmpty?: boolean;
  onlyJobs?: string[];
  extraOutputs?: Record<string, string>;
};

/**
 * Final step of a workflow's plan job: checks every entry's cache keys and every script/import of the workflow,
 * splits into [first] (smallest entry) and rest (all other entries), logs the choice, and writes GITHUB_OUTPUT.
 */
export function plan<T>(
  entries: T[],
  size: (entry: T) => SizeKey,
  why: string,
  opts: PlanOptions = {},
): { first: T[]; rest: T[] } {
  const wfPath = opts.workflow ?? thisWorkflow();
  const wf = loadWorkflow(wfPath);
  const problems = [...keyProblems(wf, entries, opts.onlyJobs), ...entryPointProblems(wf)];
  if (problems.length) {
    if (!opts.out && process.env.GITHUB_ACTIONS) {
      for (const p of problems) console.log(`::error::${p}`);
    }
    throw new Error(
      `${problems.length} problems in ${relative(ROOT, wfPath).replaceAll("\\", "/")}'s setup, found before any job started:\n` +
        problems.join("\n"),
    );
  }

  let first: T[] = [];
  let rest: T[] = [];
  let line: string;
  if (!entries.length) {
    if (!opts.allowEmpty) throw new Error("the plan has no entry to run");
    line = `Smallest first: 0 entries (${why}); nothing to run.`;
  } else {
    const [picked, remaining] = split(entries, size);
    first = [picked];
    rest = remaining;
    const label = typeof picked === "string" ? picked : JSON.stringify(picked);
    line = rest.length
      ? `Smallest first: ${label} (${why}); then the other ${rest.length} once it passes.`
      : `Smallest first: ${label} (${why}); single entry, matrix skipped.`;
  }

  console.error(line);
  const summary = process.env.GITHUB_STEP_SUMMARY;
  if (summary && !opts.out) {
    appendFileSync(summary, line + "\n", "utf8");
  }

  const lines = [`first=${JSON.stringify(first)}`, `rest=${JSON.stringify(rest)}`];
  for (const [k, v] of Object.entries(opts.extraOutputs ?? {})) {
    lines.push(`${k}=${v}`);
  }
  const text = lines.join("\n") + "\n";
  const target = opts.out ?? process.env.GITHUB_OUTPUT;
  if (target) {
    appendFileSync(target, text, "utf8");
  } else {
    process.stdout.write(text);
  }
  return { first, rest };
}

// ---------------------------------------------------------------------------------------------- exposure helper

export type ExposureEntry = { update: string; key: string; prefix: string };

/** Wraps each LOADER:FROM:TO[,TO2...] update with its comma-free cache key and release prefix. */
export function exposureEntries(updates: string[]): ExposureEntry[] {
  return updates.map((u) => {
    const lastColon = u.lastIndexOf(":");
    return {
      update: u,
      key: u.replaceAll(",", "+"),
      prefix: lastColon >= 0 ? u.slice(0, lastColon + 1) : u,
    };
  });
}

function csvWanted(csv: string, available: string[], sourceName: string): string[] {
  const wanted = csv.split(",").map((s) => s.trim()).filter(Boolean);
  if (wanted.length === 1 && wanted[0] === "all") return available;
  const set = new Set(available);
  const unknown = wanted.filter((x) => !set.has(x));
  if (unknown.length) {
    throw new Error(`No entry ${JSON.stringify(unknown)} in ${sourceName}; it has ${JSON.stringify(available)}`);
  }
  return wanted;
}

// ---------------------------------------------------------------------------------------------- CLI

export function main(argv: string[]): number {
  const [cmd, ...rest] = argv;
  if (cmd === "exposure" && rest.length === 1) {
    const raw = JSON.parse(rest[0]) as string[];
    plan(
      exposureEntries(raw),
      updateEntrySize,
      "Fabric before NeoForge, single-target before batch, forward same-family update, oldest game",
    );
    return 0;
  }
  if (cmd === "updates" && rest.length === 1) {
    plan(
      JSON.parse(rest[0]) as string[],
      updateEntrySize,
      "Fabric before NeoForge, single-target before batch, forward same-family update, oldest game",
    );
    return 0;
  }
  if (cmd === "convert" && rest.length === 1) {
    const corpus = JSON.parse(readFileSync(join(ROOT, "bench/convert-sweep/corpus.json"), "utf8")) as {
      mods: { id: string }[];
    };
    const allMods = corpus.mods.map((m) => m.id);
    const mods = csvWanted(rest[0], allMods, "bench/convert-sweep/corpus.json");
    const recorded = JSON.parse(readFileSync(join(ROOT, "coverage/sweeps/convert.json"), "utf8")) as {
      runs: { id: string; game?: { loaded?: boolean; loadSeconds?: number }; back?: { seconds?: number } }[];
    };
    const byId = new Map(recorded.runs.map((r) => [r.id, r]));
    plan(
      mods,
      (mod) => {
        const r = byId.get(mod);
        if (!r?.game?.loaded) return [1, Number.MAX_SAFE_INTEGER];
        return [0, (r.game.loadSeconds ?? 0) + (r.back?.seconds ?? 0)];
      },
      "the mod whose last run reached the game and back soonest",
    );
    return 0;
  }
  if (cmd === "packs" && rest.length === 2) {
    const [packsCsv, corpusRel] = rest;
    const corpus = JSON.parse(readFileSync(join(ROOT, corpusRel), "utf8")) as {
      packs: { id: string; bytes?: number }[];
    };
    // Biggest pack first in rest so All the Mods 10 does not wait behind small packs when max-parallel is 12.
    const ordered = [...corpus.packs].sort((a, b) => (b.bytes ?? 0) - (a.bytes ?? 0));
    const packs = csvWanted(packsCsv, ordered.map((p) => p.id), corpusRel);
    const bytesById = new Map(corpus.packs.map((p) => [p.id, p.bytes ?? 0]));
    plan(
      packs,
      (id) => [bytesById.get(id) ?? 0],
      "the pack of the fewest bytes, every pack starting a server",
    );
    return 0;
  }
  if (cmd === "ports" && (rest.length === 2 || rest.length === 3)) {
    const [corpus, casesCsv, sweepFile] = rest;
    if (corpus === "sweep") {
      if (!sweepFile) throw new Error("ports sweep requires the expanded sweep cases JSON file");
      const mods = (JSON.parse(readFileSync(join(ROOT, "bench/sweep/corpus.json"), "utf8")) as {
        mods: { id: string; loader: string; from: string }[];
      }).mods;
      const byId = new Map(mods.map((m) => [m.id, m]));
      const cases = JSON.parse(readFileSync(sweepFile, "utf8")) as string[];
      plan(
        cases,
        (c) => {
          const [id, to] = c.split("@");
          const m = byId.get(id)!;
          return updateSize(m.loader, m.from, to);
        },
        "Fabric before NeoForge's decompiling, then a port within one release family, then the oldest game",
        { onlyJobs: ["sweep"] },
      );
      return 0;
    }
    const board = (JSON.parse(readFileSync(join(ROOT, "bench/port-cases.json"), "utf8")) as {
      cases: { id: string; loader: string; from: string; to: string }[];
    }).cases;
    const byId = new Map(board.map((c) => [c.id, c]));
    const cases = csvWanted(casesCsv, board.map((c) => c.id), "bench/port-cases.json");
    plan(
      cases,
      (id) => {
        const c = byId.get(id)!;
        return updateSize(c.loader, c.from, c.to);
      },
      "Fabric before NeoForge's decompiling, then a port within one release family, then the oldest game",
      { onlyJobs: ["port"] },
    );
    return 0;
  }
  if (cmd === "source-baseline" && rest.length === 1) {
    const jobs = JSON.parse(rest[0]) as string[];
    plan(
      jobs,
      (j) => {
        const [loader, mods] = j.split(":");
        return [loader !== "fabric" ? 1 : 0, (mods ?? "").split(",").filter(Boolean).length];
      },
      "Fabric before NeoForge, fewest mods in the batch",
      { allowEmpty: true, onlyJobs: ["source-baseline"] },
    );
    return 0;
  }
  if (cmd === "source-ports" && rest.length === 1) {
    const jobs = JSON.parse(rest[0]) as string[];
    plan(
      jobs,
      (j) => {
        const [loader, to, mods] = j.split(":");
        const v = version(to ?? "");
        return [loader !== "fabric" ? 1 : 0, (mods ?? "").split(",").filter(Boolean).length, v[0] ?? 0, v[1] ?? 0, v[2] ?? 0];
      },
      "Fabric before NeoForge, fewest mods in the batch, oldest target",
      { allowEmpty: true, onlyJobs: ["source-ends", "source-rest"] },
    );
    return 0;
  }
  if (cmd === "stonecutter" && rest.length === 1) {
    const nodes = JSON.parse(readFileSync(rest[0], "utf8")) as { mod: string; node: string }[];
    plan(
      nodes,
      (t) => {
        const parts = t.node.split("-");
        const isForge = parts.slice(1).includes("forge");
        const v = version(parts[0]);
        return [isForge ? 1 : 0, v[0] ?? 0, v[1] ?? 0, v[2] ?? 0];
      },
      "a node that does not decompile, on the oldest game",
    );
    return 0;
  }
  if (cmd === "port-check" && rest.length === 1) {
    const parsed = JSON.parse(readFileSync(rest[0], "utf8")) as {
      jobs: { loader: string; from: string; to: string; mods?: string }[];
    };
    const jobs = parsed.jobs ?? [];
    plan(
      jobs,
      (j) => [
        ...updateSize(j.loader, j.from, j.to),
        j.mods ? j.mods.split(",").filter(Boolean).length : Number.MAX_SAFE_INTEGER,
      ],
      "Fabric before NeoForge, forward same-family update, oldest game",
      { allowEmpty: true, extraOutputs: { jobs: JSON.stringify(jobs) } },
    );
    return 0;
  }
  if (cmd === "check") {
    const files = rest.length
      ? rest.map((p) => resolve(p))
      : readdirSync(WORKFLOWS)
          .filter((f) => f.endsWith(".yml"))
          .sort()
          .map((f) => join(WORKFLOWS, f));
    const problems: string[] = [];
    for (const file of files) {
      const wf = loadWorkflow(file);
      const name = relative(ROOT, file).replaceAll("\\", "/");
      for (const p of [...orderProblems(wf), ...entryPointProblems(wf)]) {
        problems.push(`${name}: ${p}`);
      }
    }
    if (problems.length) {
      console.error(problems.join("\n"));
      return 1;
    }
    console.log(`${files.length} workflows: every matrix waits on its first entry, every import is there`);
    return 0;
  }
  console.error("Usage: bun bench/smallest-first.ts <exposure|updates|convert|packs|ports|source-baseline|source-ports|stonecutter|port-check|check> ...");
  return 2;
}

if (import.meta.main) {
  try {
    process.exit(main(process.argv.slice(2)));
  } catch (e) {
    console.error(e instanceof Error ? e.message : String(e));
    process.exit(1);
  }
}
