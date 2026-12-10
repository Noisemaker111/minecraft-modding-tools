// tools/cloud-run.ts with a fake GitHub and clock: which run it started, retries, live job lines, and the first error of a failed run.
import { expect, test } from "bun:test";
import { existsSync, mkdtempSync, readFileSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import path from "node:path";
import {
  type Done,
  type Job,
  type RunView,
  type World,
  ROOT,
  WORKFLOWS,
  diagnose,
  dispatchedRun,
  duration,
  follow,
  gh,
  mainReceipt,
  pick,
  seconds,
} from "../tools/cloud-run.ts";

/** A world whose gh answers from a script, whose clock moves only when it pauses, and whose output is kept. */
function fake(answer: (command: string[]) => Done | Promise<Done>): World & { said: string[]; calls: string[][]; paused: number[] } {
  let clock = 0;
  const world = {
    said: [] as string[],
    calls: [] as string[][],
    paused: [] as number[],
    run: async (command: string[]) => {
      world.calls.push(command);
      return answer(command);
    },
    pause: async (ms: number) => {
      world.paused.push(ms);
      clock += ms;
    },
    now: () => clock,
    say: (line: string) => world.said.push(line),
  };
  return world;
}

const ok = (stdout: string): Done => ({ code: 0, stdout, stderr: "" });

test("the run named with the request id is the one started", () => {
  const runs = [
    { databaseId: 1, displayTitle: "Cloud pack sweep: all req-aaaaaaaaaaaa" },
    { databaseId: 2, displayTitle: "Cloud pack sweep: all --fix req-bbbbbbbbbbbb " },
    { databaseId: 3, displayTitle: "Cloud pack sweep: all " },
  ];
  expect(pick(runs, "req-bbbbbbbbbbbb")?.databaseId).toBe(2);
  expect(pick(runs, "req-cccccccccccc")).toBeNull();
});

test("the run gh workflow run names is waited for; a gh that names none falls back to the request id", () => {
  const url = "https://github.com/o/r/actions/runs/19876543210";
  expect(dispatchedRun(`Created workflow_dispatch event for cloud-packs.yml at main\n\n${url}\n`)).toEqual({ id: 19876543210, url });
  expect(dispatchedRun("\n")).toBeNull();
  expect(dispatchedRun("see https://github.com/o/r/actions/workflows/x.yml")).toBeNull();
  expect(dispatchedRun("/actions/runs/19876543210")).toBeNull();
});

test("run times come from GitHub's timestamps and print as minutes and seconds", () => {
  expect(seconds("2026-11-15T18:00:00Z", "2026-11-15T18:17:05Z")).toBe(1025);
  expect(seconds("0001-01-01T00:00:00Z", "2026-11-15T18:17:05Z")).toBeNull();
  expect(duration(1025)).toBe("17m05s");
  expect(duration(null)).toBe("—");
});

test("every short name is a workflow in .github/workflows", () => {
  expect(WORKFLOWS.packs).toBe("cloud-packs.yml");
  for (const file of Object.values(WORKFLOWS)) expect(existsSync(path.join(ROOT, ".github", "workflows", file))).toBe(true);
});

test("a GitHub 502 while waiting is retried; a real refusal stops at once", async () => {
  const answers: Done[] = [
    { code: 1, stdout: "", stderr: "failed to get run: HTTP 502: Server Error" },
    { code: 1, stdout: "", stderr: "HTTP 503" },
    ok("fine"),
  ];
  const flaky = fake(() => answers.shift()!);
  expect(await gh(flaky, ["run", "view", "1"])).toBe("fine");
  expect(flaky.calls.length).toBe(3);
  expect(flaky.paused).toEqual([5000, 10000]);
  const refused = fake(() => ({ code: 1, stdout: "", stderr: "HTTP 404: Not Found" }));
  await expect(gh(refused, ["run", "view", "1"])).rejects.toThrow("HTTP 404");
  expect(refused.calls.length).toBe(1);
});

test("a game proof is compared with the receipt main changed last for its update, whatever commit or older name it has", async () => {
  const tree = [
    "bench/exposure/load-neoforge-1.21.1-1.21.2.json",
    "bench/exposure/load-linked-neoforge-1.21.1-1.21.2.json",
    "bench/exposure/load-neoforge-1.21.1-1.21.21.json",
    "bench/exposure/load-neoforge-1.21.1-1.21.2-e15ee907f4.json",
    "bench/exposure/jars-neoforge-1.21.1-1.21.2.json",
    "bench/exposure/load-fabric-1.21.1-1.21.2.json",
  ];
  const when: Record<string, number> = { [tree[0]]: 100, [tree[1]]: 300, [tree[3]]: 200 };
  const treeGit = async (...args: string[]) => (args[0] === "ls-tree" ? tree.join("\n") : String(when[args[args.length - 1]] ?? 0));
  expect(await mainReceipt("neoforge-1.21.1-1.21.2", treeGit)).toBe(tree[1]);
  when[tree[3]] = 400;
  expect(await mainReceipt("neoforge-1.21.1-1.21.2", treeGit)).toBe(tree[3]);
  expect(await mainReceipt("neoforge-1.21.2-1.21.3", treeGit)).toBeNull();
});

const job = (id: number, name: string, status: string, conclusion = "", start = "", end = ""): Job => ({
  databaseId: id,
  name,
  status,
  conclusion,
  startedAt: start,
  completedAt: end,
});

test("each job is said once when it starts and once when it ends, and the count only when it changes", async () => {
  const T = "2026-12-08T10:00:00Z";
  const views: RunView[] = [
    { status: "in_progress", jobs: [job(1, "pack atm10", "queued"), job(2, "pack cobblemon", "queued")] },
    { status: "in_progress", jobs: [job(1, "pack atm10", "in_progress"), job(2, "pack cobblemon", "queued")] },
    { status: "in_progress", jobs: [job(1, "pack atm10", "in_progress"), job(2, "pack cobblemon", "queued")] },
    { status: "in_progress", jobs: [job(1, "pack atm10", "completed", "failure", T, "2026-12-08T10:03:07Z"), job(2, "pack cobblemon", "in_progress")] },
    { status: "completed", conclusion: "failure", jobs: [job(1, "pack atm10", "completed", "failure", T, "2026-12-08T10:03:07Z"), job(2, "pack cobblemon", "completed", "success", T, "2026-12-08T10:01:00Z")] },
  ];
  const world = fake(() => ok(JSON.stringify(views.shift())));
  const firsts: string[] = [];
  const view = await follow(world, 7, 120, async (j) => void firsts.push(j.name), 20_000);
  expect(view.conclusion).toBe("failure");
  expect(world.said).toEqual([
    "[0m00s] 0/2 jobs done, 0 failed, 0 running, 2 queued",
    "  started             pack atm10",
    "[0m20s] 0/2 jobs done, 0 failed, 1 running, 1 queued",
    "  failure      3m07s  pack atm10",
    "  started             pack cobblemon",
    "[1m00s] 1/2 jobs done, 1 failed, 1 running, 0 queued",
    "  success      1m00s  pack cobblemon",
    "[1m20s] 2/2 jobs done, 1 failed, 0 running, 0 queued",
  ]);
  expect(firsts).toEqual(["pack atm10"]);
});

test("the wait ends at the timeout, says how to pick the run up, and never cancels it", async () => {
  const world = fake((command) => {
    expect(command).not.toContain("cancel");
    return ok(JSON.stringify({ status: "in_progress", jobs: [job(1, "port jade", "in_progress")] }));
  });
  const view = await follow(world, 99, 1, async () => {}, 20_000);
  expect(view.conclusion).toBe("timed out");
  expect(world.said.at(-1)).toBe("stopped waiting after 1 min; the run goes on: tools/cloud-run --run 99 picks it up");
});

// A real failed job's log, as gh run view --job ID --log gives it: the wrappers around the error are what must not be named.
const LOG = [
  "linux\tRun tests\t2026-12-08T10:00:00.0000000Z ##[group]Run python3 bench/run_tests.py",
  "linux\tRun tests\t2026-12-08T10:00:00.0000000Z python3 bench/run_tests.py",
  "linux\tRun tests\t2026-12-08T10:00:00.0000000Z ##[endgroup]",
  "linux\tRun tests\t2026-12-08T10:00:01.0000000Z ok generated (1.2 s): python3 bench/test_generated.py",
  "linux\tRun tests\t2026-12-08T10:00:02.0000000Z FAIL leftovers (3.4 s): python3 bench/real-mods/test_leftovers.py",
  "linux\tRun tests\t2026-12-08T10:00:02.0000000Z FAIL: a JVM that ends within the grace is not left over: {'pid': 4242}",
  "linux\tRun tests\t2026-12-08T10:00:02.0000000Z 1 of 2 checks passed",
  "linux\tRun tests\t2026-12-08T10:00:03.0000000Z ##[error]Process completed with exit code 1.",
].join("\n");

test("a failed job's saved log goes to mmt why and its verdict is printed", async () => {
  const folder = mkdtempSync(path.join(tmpdir(), "cloud-run-"));
  const saved = path.join(folder, "linux-61.log");
  const verdict = "bench/real-mods/test_leftovers.py: FAIL: a JVM that ends within the grace is not left over";
  // Why's parser is exercised by WhyTest and run-tests.test.ts. Check the command and the saved input here.
  const world = fake((command) => {
    if (command[0] !== "fixture-java") return ok(LOG);
    expect(command.slice(1)).toEqual(["-XX:TieredStopAtLevel=1", path.join(ROOT, "tools", "cli", "Why.java"), saved]);
    expect(readFileSync(saved, "utf8")).toBe(LOG);
    return ok(verdict + "\n");
  });
  try {
    await diagnose(world, [job(61, "linux", "completed", "failure")], folder, "fixture-java");
    expect(world.calls[0].slice(1)).toEqual(["run", "view", "--job", "61", "--log"]);
    expect(world.said).toEqual(["  " + verdict, "  logs: " + folder]);
  } finally {
    rmSync(folder, { recursive: true, force: true });
  }
});

test("with no Java the failed logs are still saved and their folder named", async () => {
  const folder = mkdtempSync(path.join(tmpdir(), "cloud-run-"));
  const world = fake(() => ok(LOG));
  try {
    await diagnose(world, [job(61, "linux", "completed", "failure")], folder, null);
    expect(readFileSync(path.join(folder, "linux-61.log"), "utf8")).toBe(LOG);
    expect(world.said).toEqual([`  no Java to name the errors; the failed jobs' logs are in ${folder}`]);
  } finally {
    rmSync(folder, { recursive: true, force: true });
  }
});
