"""Workflow triggers stay fast and waste nothing (.github/workflows/).
- A workflow that checks pull requests starts on ready_for_review and every one of its jobs is skipped on a draft: a
  draft's pushes are proven on the agent's own machine (bun bench/run-tests.ts), and each used to start every job.
- The names main requires on PRs (linux, windows) are never reported for a draft: GitHub counts a skipped job as passed,
  and lists one whose name is an expression under the expression's text.
- Neither a push to main nor a pull request starts a sweep: no workflow they start builds its jobs from a plan
  (matrix: fromJSON), whose size grows with the change. Sweeps run by hand or with a release (workflow_dispatch).
- Direct pushes to main check only changed files (portable.yml uses --base on push; integration.yml and app.yml use path
  filters) and save caches when github.ref is refs/heads/main (never gated only on event_name == 'push').
The rules are tried on workflows written here that break each one, so a rule that stopped reading the files fails too.
Run: python bench/test_workflow_triggers.py"""
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
REQUIRED = ("linux", "windows")  # main's ruleset "main: green checks only" (PRs; repo admin pushes directly)
DRAFT = "github.event.pull_request.draft"
checks = 0


def check(ok, label):
    global checks
    if not ok:
        raise AssertionError(label)
    checks += 1


def block(text, key, indent):
    """The lines under `key:` at this indent, to the next line indented no deeper."""
    found = re.search(rf"^{' ' * indent}{re.escape(key)}:[^\n]*\n((?:(?:{' ' * (indent + 1)}[^\n]*|[ \t]*)\n?)*)", text, re.M)
    return None if found is None else found.group(0)


def problems(name, text):
    """What a workflow's triggers get wrong, each said with what to do instead."""
    on = block(text, "on", 0) or ""
    pull = block(on, "pull_request", 2)
    push = block(on, "push", 2)
    if pull is None and push is None:
        return []
    out = []
    if pull is not None:
        types = re.search(r"types:\s*\[([^\]]*)\]", pull)
        named = {t.strip() for t in types.group(1).split(",")} if types else set()
        if not {"ready_for_review", "synchronize", "opened", "reopened"} <= named:
            out.append(f"{name}: its pull_request trigger needs types: [opened, reopened, ready_for_review, synchronize], or marking a pull request ready starts nothing")
    jobs = block(text, "jobs", 0) or ""
    for job in re.findall(r"^  ([\w-]+):\s*$", jobs, re.M):
        body = block(jobs, job, 2)
        if re.search(r"^\s+\w[\w-]*:\s*\$\{\{\s*fromJSON\(", block(body, "strategy", 4) or "", re.M):
            out.append(f"{name}: job {job} builds its matrix from a plan on push/pull_request, so one push can start any number of jobs; run the sweep by hand or with a release (workflow_dispatch)")
        if pull is not None:
            gate = re.search(r"^    if:(.*)$", body, re.M)
            if "needs:" not in body and (gate is None or f"!{DRAFT}" not in gate.group(1)):
                out.append(f"{name}: job {job} runs on a draft's pushes; give it `if: ${{{{ !{DRAFT} }}}}` (a draft is proven with bun bench/run-tests.ts, and marking it ready starts the job)")
            title = re.search(r"^    name:(.*)$", body, re.M)
            if job in REQUIRED and (title is None or DRAFT not in title.group(1)):
                out.append(f"{name}: job {job} is a check main requires, and skipped on a draft it would count as passed; name it another way on a draft (name: ${{{{ {DRAFT} && 'draft, {job} not run' || '{job}' }}}})")
    if push is not None:
        if "run-tests.ts" in text and "github.event.before" not in text:
            out.append(f"{name}: runs bench/run-tests.ts on push to main without --base github.event.before; pass --base so small commits only run affected checks")
        if "event_name == 'push'" in text and "actions/cache/save" in text and "refs/heads/main" not in text:
            out.append(f"{name}: a cache saved only on a push cannot be saved by hand; save it when github.ref is refs/heads/main")
    return out


GOOD = """name: CI
on:
  push:
    branches: [main]
  pull_request:
    types: [opened, reopened, ready_for_review, synchronize]
  workflow_dispatch:
jobs:
  linux:
    name: ${{ github.event.pull_request.draft && 'draft, linux not run' || 'linux' }}
    if: ${{ !github.event.pull_request.draft }}
    runs-on: ubuntu-latest
    steps:
      - uses: actions/cache/restore@v4
        with:
          key: ci-${{ hashFiles('fixtures/build.gradle') }}
      - run: bun bench/run-tests.ts ${{ github.event_name == 'pull_request' && '--base HEAD^1' || (github.event_name == 'push' && format('--base {0}', github.event.before) || '--all') }}
      - if: success() && github.ref == 'refs/heads/main'
        uses: actions/cache/save@v4
        with:
          key: ci
  report:
    needs: [linux]
    runs-on: ubuntu-latest
"""

check(problems("good.yml", GOOD) == [], f"a workflow that follows every rule passes: {problems('good.yml', GOOD)}")
check(problems("dispatch.yml", "on:\n  workflow_dispatch:\njobs:\n  sweep:\n    strategy:\n      matrix:\n        job: ${{ fromJSON(needs.plan.outputs.jobs) }}\n    runs-on: ubuntu-latest\n") == [], "a sweep started by hand, which checks no pull request, is left alone")
for label, broken, said in [
    ("no types", GOOD.replace("    types: [opened, reopened, ready_for_review, synchronize]\n", ""), "marking a pull request ready starts nothing"),
    ("no ready_for_review", GOOD.replace("ready_for_review, ", ""), "marking a pull request ready starts nothing"),
    ("a job with no draft gate", GOOD.replace("    if: ${{ !github.event.pull_request.draft }}\n", ""), "job linux runs on a draft's pushes"),
    ("a gate that lets drafts through", GOOD.replace("if: ${{ !github.event.pull_request.draft }}", "if: ${{ github.event.pull_request.draft || true }}"), "job linux runs on a draft's pushes"),
    ("a required name on a draft", GOOD.replace("    name: ${{ github.event.pull_request.draft && 'draft, linux not run' || 'linux' }}\n", ""), "would count as passed"),
    ("push without --base", GOOD.replace("format('--base {0}', github.event.before)", "'--all'"), "without --base github.event.before"),
    ("a cache saved only on a push", GOOD.replace("github.ref == 'refs/heads/main'", "github.event_name == 'push'"), "cannot be saved by hand"),
    ("a planned matrix on a pull request", GOOD.replace("    runs-on: ubuntu-latest\n    steps:", "    strategy:\n      matrix:\n        job: ${{ fromJSON(needs.plan.outputs.jobs) }}\n    runs-on: ubuntu-latest\n    steps:", 1), "builds its matrix from a plan"),
]:
    got = problems("broken.yml", broken)
    check(len(got) == 1 and said in got[0], f"{label} is refused once, with what to do: {got}")

workflows = sorted((ROOT / ".github" / "workflows").glob("*.yml"))
checking = [w for w in workflows if block(block(w.read_text(encoding="utf-8"), "on", 0) or "", "pull_request", 2) is not None]
check(len(checking) >= 3, f"the workflows that check pull requests are read: {[w.name for w in checking]}")
for wf in workflows:
    for problem in problems(wf.name, wf.read_text(encoding="utf-8")):
        check(False, problem)
    checks += 1

print(f"workflow triggers: {checks} checks passed")
