"""Waits on what the operating system says happened (a file written in a folder, a process ended), never on a sleep: the bench scripts' one way to wait.

    python bench/events.py --file PATH [--pid PID] [--within SECONDS]    (for shell scripts: exit 0 once PATH is there,
                                                                          1 when PID ended first, 124 when SECONDS passed)

Watch(paths, pids) blocks in wait() until a folder holding one of paths changes or one of pids ends, then the caller
looks again at what it waits for. until() and exited() are the two waits built on it: until a condition holds (failing
at once when a process it needs ends first), and until processes end. A deadline is only ever a ceiling: each wait
returns the moment its event comes.

Windows: change notifications on the folders and the processes' own handles, in one WaitForMultipleObjects. Linux:
inotify on the folders and a pidfd per process, in one poll. Other systems stop with what is missing.
"""
import argparse
import ctypes
import os
import select
import sys
import time
from pathlib import Path

WINDOWS = os.name == "nt"


class Gone(Exception):
    """A process the wait needed ended before the condition held."""

    def __init__(self, pid):
        super().__init__(f"process {pid} ended first")
        self.pid = pid


def alive(pid):
    """Whether a process with this id is running now."""
    if WINDOWS:
        k = _kernel32()
        handle = k.OpenProcess(0x1000, False, int(pid))  # PROCESS_QUERY_LIMITED_INFORMATION
        if not handle:
            return False
        try:
            code = ctypes.c_ulong()
            return bool(k.GetExitCodeProcess(handle, ctypes.byref(code))) and code.value == 259  # STILL_ACTIVE
        finally:
            k.CloseHandle(handle)
    try:
        os.kill(int(pid), 0)
    except ProcessLookupError:
        return False
    except PermissionError:
        return True
    try:
        stat = Path(f"/proc/{int(pid)}/stat").read_text(encoding="ascii", errors="replace")
        after = stat.rsplit(")", 1)
        if len(after) == 2 and after[1].split()[0] in ("Z", "X"):
            return False
    except OSError:
        pass
    return True


def _folder(path):
    """The folder whose changes show path appearing or changing: its own, or the nearest one there now."""
    p = Path(path).resolve().parent
    while not p.is_dir() and p.parent != p:
        p = p.parent
    return p


_K32 = None


def _kernel32():
    global _K32
    if _K32 is None:
        from ctypes import wintypes
        k = ctypes.WinDLL("kernel32", use_last_error=True)
        k.OpenProcess.restype = wintypes.HANDLE
        k.OpenProcess.argtypes = [wintypes.DWORD, wintypes.BOOL, wintypes.DWORD]
        k.FindFirstChangeNotificationW.restype = wintypes.HANDLE
        k.FindFirstChangeNotificationW.argtypes = [wintypes.LPCWSTR, wintypes.BOOL, wintypes.DWORD]
        k.FindNextChangeNotification.argtypes = [wintypes.HANDLE]
        k.FindCloseChangeNotification.argtypes = [wintypes.HANDLE]
        k.WaitForMultipleObjects.restype = wintypes.DWORD
        k.WaitForMultipleObjects.argtypes = [wintypes.DWORD, ctypes.POINTER(wintypes.HANDLE), wintypes.BOOL, wintypes.DWORD]
        k.GetExitCodeProcess.argtypes = [wintypes.HANDLE, ctypes.POINTER(ctypes.c_ulong)]
        k.CloseHandle.argtypes = [wintypes.HANDLE]
        _K32 = k
    return _K32


class Watch:
    """Folders and processes to wake on. wait(deadline) returns the pids that ended since the last call (an empty list
    for a folder change), or None once the monotonic deadline passed. A process already gone counts as ended at once."""

    def __init__(self, paths=(), pids=()):
        self.paths = [Path(p) for p in paths]
        self.pids = [int(p) for p in pids]
        self.ended = []
        if WINDOWS:
            self._open_windows()
        elif sys.platform.startswith("linux"):
            self._open_linux()
        else:
            raise SystemExit(f"bench/events.py waits on Windows and Linux; {sys.platform} needs its own (kqueue) watch")

    # ---- Windows ----
    def _open_windows(self):
        k = _kernel32()
        self.handles, self.kinds = [], []
        recursive = {}
        for p in self.paths:
            folder = _folder(p)
            # A folder not made yet is seen from the nearest one that is, through its whole tree.
            recursive[str(folder)] = recursive.get(str(folder), False) or folder != Path(p).resolve().parent
        for folder, tree in recursive.items():
            h = k.FindFirstChangeNotificationW(folder, tree, 0x1 | 0x2 | 0x8 | 0x10)  # file name, folder name, size, last write
            if h in (None, ctypes.c_void_p(-1).value):
                raise OSError(ctypes.get_last_error(), f"cannot watch {folder}")
            self.handles.append(h)
            self.kinds.append(("folder", folder))
        for pid in self.pids:
            h = k.OpenProcess(0x00100000, False, pid)  # SYNCHRONIZE
            if not h:
                self.ended.append(pid)
                continue
            self.handles.append(h)
            self.kinds.append(("pid", pid))
        if len(self.handles) > 64:
            raise SystemExit(f"one wait watches at most 64 folders and processes, not {len(self.handles)}")

    def _wait_windows(self, ms):
        from ctypes import wintypes
        k = _kernel32()
        if not self.handles:
            if ms == 0xFFFFFFFF:
                raise SystemExit("a wait with no folder or process to wake on would never end")
            return None
        array = (wintypes.HANDLE * len(self.handles))(*self.handles)
        got = k.WaitForMultipleObjects(len(self.handles), array, False, ms)
        if got == 0x102:  # WAIT_TIMEOUT
            return None
        if got >= len(self.handles):
            raise OSError(ctypes.get_last_error(), f"WaitForMultipleObjects returned {got:#x}")
        kind, what = self.kinds[got]
        if kind == "folder":
            k.FindNextChangeNotification(self.handles[got])  # armed again before the caller looks
            return []
        k.CloseHandle(self.handles.pop(got))
        self.kinds.pop(got)
        return [what]

    # ---- Linux ----
    def _open_linux(self):
        libc = ctypes.CDLL(None, use_errno=True)
        self.libc = libc
        self.inotify = libc.inotify_init1(os.O_NONBLOCK | os.O_CLOEXEC)
        if self.inotify < 0:
            raise OSError(ctypes.get_errno(), "inotify_init1")
        self.poll = select.poll()
        self.poll.register(self.inotify, select.POLLIN)
        self.watched = set()
        self._watch_folders()
        self.pidfds = {}
        for pid in self.pids:
            try:
                fd = os.pidfd_open(pid)
            except ProcessLookupError:
                self.ended.append(pid)
                continue
            self.pidfds[fd] = pid
            self.poll.register(fd, select.POLLIN)

    def _watch_folders(self):
        # Re-run after each change: a folder made since is watched itself, so a file written in it wakes the wait.
        for p in self.paths:
            folder = str(_folder(p))
            if folder not in self.watched:
                mask = 0x100 | 0x80 | 0x8 | 0x2 | 0x200 | 0x40  # create, moved to, close write, modify, delete, moved from
                if self.libc.inotify_add_watch(self.inotify, folder.encode(), mask) < 0:
                    raise OSError(ctypes.get_errno(), f"cannot watch {folder}")
                self.watched.add(folder)

    def _wait_linux(self, ms):
        ready = self.poll.poll(None if ms == 0xFFFFFFFF else ms)
        if not ready:
            return None
        ended = []
        for fd, _ in ready:
            if fd == self.inotify:
                try:
                    while os.read(self.inotify, 65536):
                        pass
                except BlockingIOError:
                    pass
                self._watch_folders()
            elif fd in self.pidfds:
                ended.append(self.pidfds.pop(fd))
                self.poll.unregister(fd)
                os.close(fd)
        return ended

    # ---- both ----
    def wait(self, deadline=None):
        if self.ended:
            ended, self.ended = self.ended, []
            return ended
        left = 0xFFFFFFFF if deadline is None else max(0, int((deadline - time.monotonic()) * 1000))
        if deadline is not None and left == 0:
            return None
        return self._wait_windows(left) if WINDOWS else self._wait_linux(left)

    def close(self):
        if WINDOWS:
            k = _kernel32()
            for (kind, _), h in zip(self.kinds, self.handles):
                (k.FindCloseChangeNotification if kind == "folder" else k.CloseHandle)(h)
            self.handles, self.kinds = [], []
        else:
            for fd in list(self.pidfds):
                os.close(fd)
            self.pidfds = {}
            os.close(self.inotify)

    def __enter__(self):
        return self

    def __exit__(self, *exc):
        self.close()


def until(ready, paths=(), needs=(), within=None):
    """Blocks until ready() is true, waking when a folder of paths changes; raises Gone when a process of needs ends
    first. Returns False when within seconds pass first, else True."""
    deadline = None if within is None else time.monotonic() + within
    with Watch(paths, needs) as watch:
        while not ready():
            ended = watch.wait(deadline)
            if ended is None:
                return ready()
            if ended and not ready():
                raise Gone(ended[0])
    return True


def exited(pids, within):
    """Blocks until every process of pids has ended, or within seconds pass; the ones still running then."""
    left = {int(p) for p in pids}
    deadline = time.monotonic() + within
    with Watch(pids=left) as watch:
        while left:
            ended = watch.wait(deadline)
            if ended is None:
                break
            left -= set(ended)
    return sorted(p for p in left if alive(p))


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--file", required=True, help="wait until this file is there")
    ap.add_argument("--pid", type=int, action="append", default=[], help="fail at once when this process ends first")
    ap.add_argument("--within", type=float, help="give up after this many seconds (exit 124)")
    a = ap.parse_args(argv)
    started = time.monotonic()
    target = Path(a.file)
    try:
        there = until(target.is_file, [target], a.pid, a.within)
    except Gone as gone:
        print(f"process {gone.pid} ended before {target} was there ({time.monotonic() - started:.1f} s)", flush=True)
        return 1
    print(f"{target} {'is there' if there else 'not there'} after {time.monotonic() - started:.1f} s", flush=True)
    return 0 if there else 124


if __name__ == "__main__":
    sys.exit(main())
