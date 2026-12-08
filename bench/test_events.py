"""bench/events.py waits on the operating system's own events: it returns when a file is written (in a folder made
during the wait too), fails at once when the process it needs ends first, gives up only at its ceiling, and knows which
processes are still running. Each case runs a real child process.
Run: python bench/test_events.py"""
import subprocess
import sys
import tempfile
import time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import events  # noqa: E402

checks = 0


def check(ok, what):
    global checks
    if not ok:
        print("FAIL:", what)
        sys.exit(1)
    checks += 1


def child(code):
    """A child Python already past startup, waiting on stdin so the test decides when it acts."""
    p = subprocess.Popen([sys.executable, "-c", "import sys, time, os\nprint('ready', flush=True)\nsys.stdin.readline()\n" + code],
                         stdin=subprocess.PIPE, stdout=subprocess.PIPE, text=True)
    p.stdout.readline()
    return p


def go(p):
    p.stdin.write("go\n")
    p.stdin.flush()


with tempfile.TemporaryDirectory() as tmp:
    target = Path(tmp) / "made" / "later" / "ready.json"
    writer = child(f"time.sleep(0.6)\nos.makedirs({str(target.parent)!r}, exist_ok=True)\nopen({str(target)!r}, 'w').write('{{}}')")
    go(writer)
    started = time.monotonic()
    there = events.until(target.is_file, [target], [writer.pid], within=60)
    took = time.monotonic() - started
    check(there and target.is_file(), "until returns once the file is written, in folders made during the wait")
    check(0.4 < took < 20, f"it waited for the write and woke on it, not on its ceiling: {took:.2f} s")
    writer.wait()

    quitter = child("sys.exit(3)")
    go(quitter)
    started = time.monotonic()
    try:
        events.until(lambda: False, [Path(tmp) / "never.json"], [quitter.pid], within=60)
        check(False, "a needed process that ends first stops the wait")
    except events.Gone as gone:
        check(gone.pid == quitter.pid and time.monotonic() - started < 20, f"it says which process ended, at once: {time.monotonic() - started:.2f} s")
    quitter.wait()

    started = time.monotonic()
    check(events.until(lambda: False, [Path(tmp) / "never.json"], within=0.3) is False, "with nothing happening the wait ends at its ceiling")
    check(0.25 < time.monotonic() - started < 10, f"and not before it: {time.monotonic() - started:.2f} s")

    stays = child("sys.stdin.readline()")
    ends = child("pass")
    check(events.alive(stays.pid) and events.alive(ends.pid), "running children are alive")
    go(ends)
    started = time.monotonic()
    left = events.exited([stays.pid, ends.pid], 1.5)
    check(left == [stays.pid], f"exited names the process still running and not the one that ended: {left}")
    check(not events.alive(ends.pid), "an ended child not yet reaped is not alive")
    stays.stdin.close()  # its readline ends, then the one it runs, and it ends
    stays.wait()
    ends.wait()
    check(events.exited([stays.pid, ends.pid], 30) == [] and time.monotonic() - started < 20, "processes already ended return at once")
    check(not events.alive(stays.pid), "an ended process is not alive")

    cli = Path(tmp) / "cli.json"
    check(events.main(["--file", str(cli), "--within", "0.2"]) == 124, "the command exits 124 at its ceiling")
    cli.write_text("{}", encoding="utf-8")
    check(events.main(["--file", str(cli)]) == 0, "and 0 when the file is there")
    gone = child("pass")
    go(gone)
    gone.wait()
    check(events.main(["--file", str(Path(tmp) / "no.json"), "--pid", str(gone.pid)]) == 1, "and 1 when the process it needs ended first")
print(f"{checks} events checks passed")
