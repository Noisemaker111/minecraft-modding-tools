// cloud-run: start a sweep (every pack, the whole port corpus, every convert) or a port's game proof on GitHub's runners, say each job as it starts and ends, and on a failure print its first real error (mmt why).
const DOC = `Run a sweep or a port's game proof on GitHub's runners, follow it job by job, and download it.

    tools/cloud-run packs [--ref BRANCH] [-f packs=atm10-neoforge-1.21.1] [-f focus=MODID] [-f fix=true]
    tools/cloud-run ports [-f cases=jade-neoforge-1.21.1-1.21.6]
    tools/cloud-run convert [-f mods=theoneprobe-fabric] [-f label=round-4]
    tools/cloud-run exposure [-f only=fabric:1.21.1,neoforge:1.21.1]
    tools/cloud-run load -f updates=neoforge:1.21.1:1.21.2,fabric:1.21.1 [-f mods=chunky,clumps]
    tools/cloud-run source [-f cases=jei,create] [-f cases=prove:neoforge:jei:1.21.4]
    tools/cloud-run --run RUN_ID        follow and download a run already started (or finished)
    tools\\cloud-run.cmd ... on Windows is the same; both run bun tools/cloud-run.ts

packs is .github/workflows/cloud-packs.yml (pack-check, one job per pack), ports is cloud-ports.yml (the port board,
one job per case), convert is cloud-convert.yml (the convert sweep, one job per mod, in the game and back), exposure is
cloud-exposure.yml (the jar scoreboard, one job per update and loader, joined into one table; main's is kept on the
generated branch), source is cloud-ports.yml with corpus=source (the same mods ported from their source to every
release, bench/source_ports.py; cases=prove:LOADER:SLUG:TO runs one source port's game proof instead; a whole run on
main, --ref main, is kept on the generated branch); any other name is taken as a workflow file. The workflow runs the
commit the branch (--ref, default the current one) has on GitHub, so push first: a branch whose local commit is not on
origin is refused (--allow-unpushed runs origin's).

It dispatches with a request id the workflow puts in its run name, finds that run, and follows it for up to --timeout
minutes (default 120; the run is never cancelled, and --run RUN_ID picks it up again): each job is printed when it
starts and when it ends, with its result and time, and a line counts the jobs done, failed, running and queued. The
first job that fails has its log fetched at once and its first real error printed (mmt why, tools/cli/Why.java), while
the rest go on. At the end every artifact is downloaded to .runs/cloud/WORKFLOW-RUNID/ (--out) and a summary
artifact's summary.md is printed. A run that failed or was not done in time has its failed jobs' logs saved to
failed-logs/ there and their first errors printed. Exit 0 when the run succeeded, 1 when it failed, 124 when the wait
ended first. Needs the GitHub CLI (gh), logged in, and Java 17+ for the errors.

exposure is the whole jar scoreboard, for a person or the coordinator to start: a pull request gets port-check.yml, the
ports its change can move, on its own events. Run on main it is main's table (generated.yml records it, as it does for
each release's); run on a branch it is compared with main's recorded table (python bench/exposure.py compare). One
failed job is re-run alone (gh run rerun RUN --failed), not with a new sweep.

load is cloud-load.yml, the game proof of a port (python bench/exposure.py load), one job per update: the update's mods
that link (or only mods=), ported and started on a real server and in a real client of the new release. Each update's
summary is copied to .runs/cloud/load-RUNID/ in the shape load writes, and compared with the receipt main keeps for that
update (bench/exposure/load-*.json, the one main changed last) into compare.md.`;

import { copyFileSync, existsSync, mkdirSync, readFileSync, writeFileSync } from "node:fs";
import path from "node:path";

export const ROOT = path.resolve(import.meta.dir, "..");
export const WORKFLOWS: Record<string, string> = {
  packs: "cloud-packs.yml",
  ports: "cloud-ports.yml",
  convert: "cloud-convert.yml",
  exposure: "cloud-exposure.yml",
  load: "cloud-load.yml",
  source: "cloud-ports.yml",
};
/** Names that are a workflow run with fixed inputs: the source scoreboard is cloud-ports.yml's third corpus. */
export const PRESET: Record<string, string[]> = { source: ["corpus=source"] };
/** A GitHub hiccup worth retrying (a 5xx, a dropped connection), not an answer: a sweep hours long must not end on one. */
export const TRANSIENT = ["HTTP 500", "HTTP 502", "HTTP 503", "HTTP 504", "timeout", "connection reset", "TLS handshake", "EOF"];
/** How many failed jobs' logs are fetched at the end: a sweep where every job failed has one cause, read in the first few. */
export const DIAGNOSED = 12;

export type Done = { code: number; stdout: string; stderr: string };
export type Job = {
  databaseId?: number;
  name: string;
  status?: string;
  conclusion?: string;
  startedAt?: string;
  completedAt?: string;
};
export type RunView = {
  status?: string;
  conclusion?: string;
  jobs?: Job[];
  url?: string;
  createdAt?: string;
  updatedAt?: string;
  name?: string;
  workflowName?: string;
  displayTitle?: string;
  headSha?: string;
  headBranch?: string;
};

/** Everything cloud-run does to the world, so tests hand it a fake GitHub and clock. */
export type World = {
  run: (command: string[], cwd?: string) => Promise<Done>;
  pause: (ms: number) => Promise<void>;
  now: () => number;
  say: (line: string) => void;
};

export class Refused extends Error {}

async function spawn(command: string[], cwd: string = ROOT): Promise<Done> {
  const child = Bun.spawn(command, { cwd, stdout: "pipe", stderr: "pipe", stdin: "ignore" });
  const [stdout, stderr, code] = await Promise.all([new Response(child.stdout).text(), new Response(child.stderr).text(), child.exited]);
  return { code, stdout, stderr };
}

export const REAL: World = {
  run: spawn,
  // watch-run: ok: GitHub's runs and jobs send no event to a terminal; this paces polls of its API (gh run watch polls the same API every 3 s).
  pause: (ms) => Bun.sleep(ms),
  now: () => performance.now(),
  say: (line) => console.log(line),
};

export function ghPath(): string {
  const found = process.env.GH || Bun.which("gh");
  if (found) return found;
  for (const candidate of ["C:\\Program Files\\GitHub CLI\\gh.exe", "/usr/local/bin/gh", "/opt/homebrew/bin/gh"]) {
    if (existsSync(candidate)) return candidate;
  }
  throw new Refused("cloud-run needs the GitHub CLI (gh): https://cli.github.com, then gh auth login");
}

export function transient(output: string): boolean {
  const text = (output || "").toLowerCase();
  return TRANSIENT.some((sign) => text.includes(sign.toLowerCase()));
}

/** gh's output (both: with what it wrote to stderr too), retrying GitHub's hiccups with a growing pause. */
export async function gh(world: World, args: string[], options: { check?: boolean; tries?: number; both?: boolean } = {}): Promise<string> {
  const { check = true, tries = 6, both = false } = options;
  let done: Done = { code: 1, stdout: "", stderr: "" };
  for (let attempt = 0; attempt < tries; attempt++) {
    done = await world.run([ghPath(), ...args]);
    if (done.code === 0 || !transient(done.stderr || done.stdout) || attempt === tries - 1) break;
    // watch-run: ok: a retry's backoff after GitHub answered 5xx; there is no event that says GitHub is back.
    await world.pause(Math.min(60, 5 * 2 ** attempt) * 1000);
  }
  if (check && done.code !== 0) {
    throw new Refused(`gh ${args.slice(0, 3).join(" ")} failed: ${(done.stderr || done.stdout).trim().slice(-800)}`);
  }
  return both ? `${done.stdout}\n${done.stderr}` : done.stdout;
}

export async function git(world: World, ...args: string[]): Promise<string> {
  return (await world.run(["git", ...args])).stdout.trim();
}

/** The commit the workflow will run; refuses a branch whose local commit GitHub does not have. */
export async function refOnOrigin(world: World, ref: string, allowUnpushed: boolean): Promise<string> {
  const remote = (await git(world, "ls-remote", "origin", `refs/heads/${ref}`)).split(/\s+/).filter(Boolean);
  if (!remote.length) throw new Refused(`origin has no branch ${ref}: push it first (git push -u origin ${ref})`);
  const here = await git(world, "rev-parse", "--abbrev-ref", "HEAD");
  const local = here === ref ? await git(world, "rev-parse", "HEAD") : remote[0];
  if (local !== remote[0] && !allowUnpushed) {
    throw new Refused(`${ref} is ${local.slice(0, 10)} here but ${remote[0].slice(0, 10)} on origin: push first, or pass --allow-unpushed to run origin's`);
  }
  return remote[0];
}

/** The run id and URL gh workflow run prints (GitHub CLI 2.80+ names the run it starts), or null. */
export function dispatchedRun(said: string): { id: number; url: string } | null {
  const found = /(https?:\/\/\S+\/actions\/runs\/(\d+))/.exec(said || "");
  return found ? { id: Number(found[2]), url: found[1] } : null;
}

/** The listed run whose title ends with the request id, or null. */
export function pick<T extends { displayTitle?: string }>(runs: T[], request: string): T | null {
  return runs.find((r) => (r.displayTitle || "").trim().endsWith(request)) ?? null;
}

/** The run whose name carries this request id, for a gh that does not print the run it started. */
async function findRun(world: World, workflow: string, request: string): Promise<{ databaseId: number; url: string }> {
  const deadline = world.now() + 180_000;
  while (world.now() < deadline) {
    const listed = await gh(world, ["run", "list", "--workflow", workflow, "--event", "workflow_dispatch", "--limit", "30", "--json", "databaseId,displayTitle,createdAt,url"]);
    const match = pick(JSON.parse(listed) as { databaseId: number; url: string; displayTitle: string }[], request);
    if (match) return match;
    // watch-run: ok: GitHub's run list has no event to wait on; only a gh older than 2.80 gets here.
    await world.pause(5000);
  }
  throw new Refused(`dispatched ${workflow}, but no run named with request ${request} appeared in 180 s`);
}

export function seconds(start?: string, end?: string): number | null {
  if (!start || !end || start.startsWith("0001")) return null;
  return Math.round((Date.parse(end) - Date.parse(start)) / 1000);
}

export function duration(s: number | null): string {
  return s === null ? "—" : `${Math.floor(s / 60)}m${String(s % 60).padStart(2, "0")}s`;
}

const FAILED = new Set(["failure", "timed_out", "startup_failure"]);

/** What changed in a run since the last look: the lines to print for jobs that started or ended, and the count line. */
export class Progress {
  started = new Set<string>();
  ended = new Set<string>();
  failed: Job[] = [];
  lastCount = "";

  update(view: RunView, elapsed: number): string[] {
    const out: string[] = [];
    const jobs = view.jobs ?? [];
    for (const job of jobs) {
      const key = job.databaseId ? String(job.databaseId) : job.name;
      if ((job.status === "in_progress" || job.status === "completed") && !this.started.has(key)) {
        this.started.add(key);
        if (job.status === "in_progress") out.push(`  started   ${"".padStart(8)}  ${job.name}`);
      }
      if (job.status === "completed" && !this.ended.has(key)) {
        this.ended.add(key);
        if (FAILED.has(job.conclusion ?? "")) this.failed.push(job);
        out.push(`  ${(job.conclusion || "?").padEnd(9)} ${duration(seconds(job.startedAt, job.completedAt)).padStart(8)}  ${job.name}`);
      }
    }
    const count = Progress.count(jobs);
    if (count !== this.lastCount) {
      this.lastCount = count;
      out.push(`[${duration(Math.round(elapsed / 1000))}] ${count}`);
    }
    return out;
  }

  static count(jobs: Job[]): string {
    const done = jobs.filter((j) => j.status === "completed").length;
    const failed = jobs.filter((j) => j.status === "completed" && FAILED.has(j.conclusion ?? "")).length;
    const running = jobs.filter((j) => j.status === "in_progress").length;
    const waiting = jobs.length - done - running;
    return `${done}/${jobs.length} jobs done, ${failed} failed, ${running} running, ${waiting} queued`;
  }
}

/** Follows the run until it completes or the wait ends, printing each job as it starts and ends; the first failed job's error is printed at once. */
export async function follow(world: World, runId: number, timeoutMinutes: number, onFirstFailure: (job: Job) => Promise<void>, pollMs = 20_000): Promise<RunView> {
  const began = world.now();
  const deadline = began + timeoutMinutes * 60_000;
  const progress = new Progress();
  let diagnosed = false;
  for (;;) {
    const fields = "status,conclusion,jobs,url,createdAt,updatedAt,name,workflowName,displayTitle,headSha,headBranch";
    const view = JSON.parse(await gh(world, ["run", "view", String(runId), "--json", fields])) as RunView;
    for (const line of progress.update(view, world.now() - began)) world.say(line);
    if (view.status === "completed") return view;
    if (!diagnosed && progress.failed.length) {
      diagnosed = true;
      await onFirstFailure(progress.failed[0]);
    }
    if (world.now() > deadline) {
      world.say(`stopped waiting after ${timeoutMinutes} min; the run goes on: tools/cloud-run --run ${runId} picks it up`);
      return { ...view, conclusion: "timed out" };
    }
    // watch-run: ok: a run on GitHub's runners sends no event to a terminal; gh run watch polls the same API every 3 s.
    await world.pause(pollMs);
  }
}

/** A file name for a job: its words, safe on every file system. */
export function fileName(job: Job): string {
  return `${job.name.replace(/[^\w.-]+/g, "-").replace(/^-+|-+$/g, "").slice(0, 80) || "job"}-${job.databaseId ?? 0}.log`;
}

/** The java that runs tools/cli/Why.java: JAVA_HOME's, else the one on PATH. */
export function javaPath(): string | null {
  const home = process.env.JAVA_HOME;
  const exe = process.platform === "win32" ? "java.exe" : "java";
  if (home && existsSync(path.join(home, "bin", exe))) return path.join(home, "bin", exe);
  return Bun.which("java");
}

/** Saves the jobs' logs under folder and prints the first real error of each with mmt why; says where they are when it cannot. */
export async function diagnose(world: World, jobs: Job[], folder: string, java: string | null = javaPath()): Promise<void> {
  mkdirSync(folder, { recursive: true });
  const fetched: string[] = [];
  for (const job of jobs.slice(0, DIAGNOSED)) {
    if (!job.databaseId) continue;
    const log = await gh(world, ["run", "view", "--job", String(job.databaseId), "--log"], { check: false });
    if (!log.trim()) {
      world.say(`  ${job.name}: GitHub gave no log for job ${job.databaseId}`);
      continue;
    }
    const file = path.join(folder, fileName(job));
    writeFileSync(file, log, "utf8");
    fetched.push(file);
  }
  if (jobs.length > DIAGNOSED) world.say(`  (${jobs.length - DIAGNOSED} more failed jobs not fetched: mmt why RUN_ID reads them all)`);
  if (!fetched.length) return;
  if (!java) {
    world.say(`  no Java to name the errors; the failed jobs' logs are in ${folder}`);
    return;
  }
  // One light JVM runs Why.java from source: it needs only the JDK, not a build of mmt.
  const why = await world.run([java, "-XX:TieredStopAtLevel=1", path.join(ROOT, "tools", "cli", "Why.java"), fetched.length === 1 ? fetched[0] : folder]);
  const said = (why.stdout + why.stderr).trimEnd();
  world.say(said.replace(/^/gm, "  "));
  world.say(`  logs: ${folder}`);
}

// ---- main's table ---------------------------------------------------------------------------------------------------
const PYTHON = process.platform === "win32" ? "python" : "python3";

/** What a branch's whole sweep changes against main's table, the one its last whole sweep (by hand or a release) recorded on the generated branch. */
async function compareWithMain(world: World, branchTable: string): Promise<void> {
  const main = path.join(ROOT, ".runs", "cloud", "main-all.json");
  let done = await world.run([PYTHON, path.join(ROOT, "bench", "generated.py"), "show", "scoreboard/all.json"]);
  if (done.code !== 0) {
    world.say(`\nno main table to compare with: ${done.stderr.trim()}`);
    return;
  }
  writeFileSync(main, done.stdout, "utf8");
  const at = String((JSON.parse(done.stdout) as { commit?: string }).commit || "?").slice(0, 10);
  done = await world.run([PYTHON, path.join(ROOT, "bench", "exposure.py"), "compare", main, branchTable]);
  world.say(`\nAgainst main's table at ${at}:\n${done.stdout}${done.stderr}`);
}

// ---- a game proof against main's receipt ------------------------------------------------------------------------------
/** Whether a file in bench/exposure/ is a load receipt of the update (LOADER-FROM-TO): load-, or the older load-linked-, then the update, then the commit it ran or nothing. */
export function receiptOf(name: string, update: string): boolean {
  const escaped = update.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
  return new RegExp(`^load-(linked-)?${escaped}(-[0-9a-f]{7,40})?\\.json$`).test(name);
}

/** The receipt main keeps for an update: the one of its bench/exposure/load-*.json files main changed last, or null. */
export async function mainReceipt(update: string, gitOf: (...args: string[]) => Promise<string>): Promise<string | null> {
  const listed = await gitOf("ls-tree", "--name-only", "origin/main", "bench/exposure/");
  const files = listed.split("\n").filter((f) => f && receiptOf(f.split("/").pop() ?? "", update));
  let best: string | null = null;
  let bestTime = -1;
  for (const f of files) {
    const time = Number((await gitOf("log", "-1", "--format=%ct", "origin/main", "--", f)) || 0);
    if (time > bestTime) {
      best = f;
      bestTime = time;
    }
  }
  return best;
}

function glob(folder: string, pattern: string): string[] {
  if (!existsSync(folder)) return [];
  return [...new Bun.Glob(pattern).scanSync({ cwd: folder })].sort().map((f) => path.join(folder, f));
}

/** Each load summary the run brought back, compared with main's receipt for its update; written to out/compare.md. */
async function compareLoadsWithMain(world: World, out: string): Promise<void> {
  const summaries = glob(out, "load-*/summary/load-*.json");
  if (!summaries.length) return;
  await git(world, "fetch", "--quiet", "origin", "main");
  const lines: string[] = [];
  for (const summary of summaries) {
    const copy = path.join(out, path.basename(summary));
    copyFileSync(summary, copy);
    const after = JSON.parse(readFileSync(summary, "utf8")) as { loader: string; from: string; to: string };
    const update = `${after.loader}-${after.from}-${after.to}`;
    const saved = await mainReceipt(update, (...args) => git(world, ...args));
    if (!saved) {
      lines.push(`${update}: main keeps no receipt for it yet`);
      continue;
    }
    const before = path.join(out, `main-${saved.split("/").pop()}`);
    writeFileSync(before, `${await git(world, "show", `origin/main:${saved}`)}\n`, "utf8");
    const done = await world.run([PYTHON, path.join(ROOT, "bench", "exposure.py"), "compare", before, copy]);
    lines.push(`Against main's ${saved}:\n${done.stdout}${done.stderr}`);
  }
  writeFileSync(path.join(out, "compare.md"), lines.join("\n"), "utf8");
  world.say(`\n${lines.join("\n")}`);
}

export type Args = {
  workflow?: string;
  fields: string[];
  ref?: string;
  run?: number;
  timeout: number;
  noWait: boolean;
  allowUnpushed: boolean;
  out?: string;
  help: boolean;
};

export function parse(argv: string[]): Args {
  const args: Args = { fields: [], timeout: 120, noWait: false, allowUnpushed: false, help: false };
  for (let i = 0; i < argv.length; i++) {
    const arg = argv[i];
    const value = (): string => {
      const next = argv[++i];
      if (next === undefined) throw new Refused(`${arg} needs a value`);
      return next;
    };
    if (arg === "-h" || arg === "--help") args.help = true;
    else if (arg === "-f" || arg === "--field") args.fields.push(value());
    else if (arg === "--ref") args.ref = value();
    else if (arg === "--run") args.run = Number(value());
    else if (arg === "--timeout") args.timeout = Number(value());
    else if (arg === "--no-wait") args.noWait = true;
    else if (arg === "--allow-unpushed") args.allowUnpushed = true;
    else if (arg === "--out") args.out = value();
    else if (!arg.startsWith("-") && args.workflow === undefined) args.workflow = arg;
    else throw new Refused(`unexpected ${arg}: tools/cloud-run --help`);
  }
  if (args.run !== undefined && !Number.isInteger(args.run)) throw new Refused("--run takes a run id");
  if (!Number.isFinite(args.timeout)) throw new Refused("--timeout takes minutes");
  return args;
}

export async function main(argv: string[], world: World = REAL): Promise<number> {
  const args = parse(argv);
  if (args.help) {
    world.say(DOC);
    return 0;
  }
  if (!args.run && !args.workflow) throw new Refused("name a workflow (packs, ports, convert, exposure, load, source) or --run RUN_ID");
  const started = world.now();
  let runId: number;
  let workflow: string;
  if (args.run) {
    runId = args.run;
    workflow = (JSON.parse(await gh(world, ["run", "view", String(runId), "--json", "workflowName"])) as RunView).workflowName ?? "run";
  } else {
    workflow = WORKFLOWS[args.workflow!] ?? args.workflow!;
    const ref = args.ref || (await git(world, "rev-parse", "--abbrev-ref", "HEAD"));
    const commit = await refOnOrigin(world, ref, args.allowUnpushed);
    const request = `req-${crypto.randomUUID().replace(/-/g, "").slice(0, 12)}`;
    const fields = [...(PRESET[args.workflow!] ?? []), ...args.fields].flatMap((f) => ["-f", f]);
    const said = await gh(world, ["workflow", "run", workflow, "--ref", ref, ...fields, "-f", `request=${request}`], { both: true });
    const found = dispatchedRun(said) ?? (await findRun(world, workflow, request).then((r) => ({ id: r.databaseId, url: r.url })));
    runId = found.id;
    world.say(`${workflow} on ${ref} (${commit.slice(0, 10)}): ${found.url}`);
    if (args.noWait) return 0;
  }
  const name = (args.workflow || workflow).replace(/\.ya?ml$/, "").replace(/ /g, "-").toLowerCase();
  const out = args.out ? path.resolve(args.out) : path.join(ROOT, ".runs", "cloud", `${name}-${runId}`);
  const failedLogs = path.join(out, "failed-logs");
  const firstFailure = async (job: Job): Promise<void> => {
    world.say(`first failed job, ${job.name}; its first error while the rest go on:`);
    await diagnose(world, [job], failedLogs);
  };
  const view = await follow(world, runId, args.timeout, firstFailure);
  mkdirSync(out, { recursive: true });
  await gh(world, ["run", "download", String(runId), "--dir", out], { check: false });
  writeFileSync(path.join(out, "run.json"), JSON.stringify(view, null, 1), "utf8");
  const summary = glob(out, "*summary/summary.md")[0];
  if (summary) world.say(readFileSync(summary, "utf8"));
  const table = path.join(out, "summary", "all.json");
  if (existsSync(table) && view.headBranch !== "main" && (view.displayTitle ?? "").includes("every update")) await compareWithMain(world, table);
  await compareLoadsWithMain(world, out);
  const failed = (view.jobs ?? []).filter((j) => j.status === "completed" && FAILED.has(j.conclusion ?? ""));
  if (view.conclusion !== "success" && failed.length) {
    world.say(`\n${failed.length} failed job${failed.length === 1 ? "" : "s"}; the first error of each:`);
    await diagnose(world, failed, failedLogs);
  } else if (view.conclusion !== "success") {
    const open = (view.jobs ?? []).filter((j) => j.status !== "completed").map((j) => j.name);
    world.say(`\nno job failed${open.length ? `; still going: ${open.slice(0, 8).join(", ")}${open.length > 8 ? ` and ${open.length - 8} more` : ""}` : ""}`);
  }
  const wall = seconds(view.createdAt, view.updatedAt);
  world.say(`${view.conclusion}: ${view.url} in ${duration(wall)} (waited ${duration(Math.round((world.now() - started) / 1000))}); artifacts in ${out}`);
  return view.conclusion === "success" ? 0 : view.conclusion === "timed out" ? 124 : 1;
}

if (import.meta.main) {
  try {
    process.exit(await main(process.argv.slice(2)));
  } catch (error) {
    if (!(error instanceof Refused)) throw error;
    console.error(error.message);
    process.exit(2);
  }
}
