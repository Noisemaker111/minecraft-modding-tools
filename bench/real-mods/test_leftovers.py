"""The real-mods run's no-leftovers step: a JVM still quitting when the step looks gets until it ends (up to 3 s) and
passes; one still running after that fails the step with its pid; a run that left nothing passes at once instead of
sleeping 3 s first. Each case runs a real child process in place of the JVM.
Run: python bench/real-mods/test_leftovers.py"""
import argparse
import importlib.util
import subprocess
import sys
import time
from pathlib import Path

spec = importlib.util.spec_from_file_location("real_mods_run", Path(__file__).resolve().parent / "run.py")
R = importlib.util.module_from_spec(spec)
spec.loader.exec_module(R)
R.ARGS = argparse.Namespace(keep_leftovers=True)
checks = 0


def check(ok, what):
    global checks
    if not ok:
        print("FAIL:", what)
        sys.exit(1)
    checks += 1


def step_with(pid):
    """The step's verdict and time when the clone's only process is pid (None: nothing of the clone runs)."""
    R.scan_leftovers = lambda root, since: {"attributed": [{"pid": pid, "kind": "game", "why": "test"}] if pid and R.events.alive(pid) else [],
                                            "unattributed": []}
    run = R.ModRun({"id": "t"}, Path("."), Path("."), False)
    started = time.monotonic()
    run.leftovers(time.time())
    return run.steps["no-leftovers"], time.monotonic() - started


step, took = step_with(None)
check(step["status"] == "pass" and took < 1, f"a run that left nothing passes at once: {step['status']} in {took:.2f} s")

quitting = subprocess.Popen([sys.executable, "-c", "import time; time.sleep(0.8)"])
step, took = step_with(quitting.pid)
check(step["status"] == "pass", f"a JVM that ends within the grace is not left over: {step}")
check(0.3 < took < 2.9, f"and the step waits only until it ends: {took:.2f} s")
quitting.wait()

staying = subprocess.Popen([sys.executable, "-c", "import sys; sys.stdin.read()"], stdin=subprocess.PIPE)
try:
    step, took = step_with(staying.pid)
    check(step["status"] == "fail" and str(staying.pid) in step.get("error", ""), f"one still running after it is left over, by pid: {step}")
    check(2.5 < took < 10, f"after the whole grace: {took:.2f} s")
finally:
    staying.stdin.close()
    staying.wait()
print(f"{checks} leftovers checks passed")
