"""What real mods reference of the game, ported as jars and linked against the next release: the porter's scoreboard and its to-do list.

    python bench/exposure.py jars --loader neoforge|fabric --from 1.21.1 --to 1.21.2 [--type TYPE | --mods SLUG,... | --affected] [--save] [--out FILE]
    python bench/exposure.py all [--loader neoforge|fabric] [--only fabric:1.20.1] [--jobs 4] [--out FILE] [--verify]
    python bench/exposure.py all --at origin/main --out BASE.json    (any command, on another commit's porter)
    python bench/exposure.py join DIR [--out FILE]
    python bench/exposure.py compare BEFORE.json AFTER.json
    python bench/exposure.py check-plan --changed FILES.txt [--body PR.md]    (a pull request's port check: what it runs)
    python bench/exposure.py gate SUMMARY.json [--freed FILE]                 (and its verdict against main's row)
    python bench/exposure.py fetch --loader neoforge|fabric --version 1.21.1 [--repin]
    python bench/exposure.py pin [--loader neoforge|fabric] [--version 1.21.1] [--repin]
    python bench/exposure.py load --loader neoforge --from 1.21.1 --to 1.21.2 [--mods SLUG,...] [--save] [--out FILE]
    python bench/exposure.py start-check --loader neoforge --from 1.21.1 --to 1.21.2 [--every] [--mods SLUG,...] [--against LOAD.json] [--out FILE]
    python bench/exposure.py load-plan neoforge:1.21.1:1.21.2,fabric:1.21.1
    python bench/exposure.py steps [--from 1.14.4] [--to 26.3]

The mods are the 150 most downloaded of one loader and release on Modrinth, each in its newest file for that release,
listed once in bench/exposure/mods/LOADER-VERSION.json so every run reads the same jars, here or in the cloud (pin
lists them for every release a loader is read for, without downloading; --repin lists them again). They are downloaded into ~/.mmt/exposure/jars/ and only read, never built or shipped: rules still come only from the game and
the loaders.

jars ports one release's mods to the next with tools/port/jar/JarPort.java (what mmt port --jar runs) and links every reference
their classes, mixins and access transformers make to the game against the new release, as the JVM and Mixin will. It
prints the mods that link and the references that hold the most back, each with what the game's own code did about it
(tools/port/Exposure.java: replaced, template, split, linked, redesigned, unused). Fabric mods ship in intermediary names
before 26.1; tools/port/names/ModNames.java reads them in Mojang's names first, through the game's own mappings.

all runs jars for every update a loader's jars can be read across (Fabric from 1.14.4, NeoForge from its first release,
1.20.2; its mods before 1.20.5 are read through NeoForm's SRG names) and joins them: per update the share of mods that link, in total, and the references that
hold the most mods back across every update. join does the joining for summaries made elsewhere (the cloud run,
tools/cloud-run exposure). --out writes the table to a file.

Main's table is kept on the generated branch as scoreboard/all.json, never on main (bench/generated.py): the whole cloud
sweep (.github/workflows/cloud-exposure.yml) runs on main by hand and with each release, and the record job of
generated.yml saves the table there when it ends, with the commit it ran, and adds its totals to the port.jar-links
points in scoreboard/points.json. A commit to main for each would put every open pull request behind. `python
bench/generated.py show scoreboard/all.json` prints the newest; compare prints what a branch's table changes against it.
A pull request runs the port check instead (.github/workflows/port-check.yml): check-plan picks the ports its change
can move, jars runs each, and gate fails when a mod that links in main's row stops linking.

Every stage is kept in ~/.mmt/exposure/ under the content of everything it reads (the porter's classes, the route map,
the rules, the loaders' release lists, the JVM, each mod's jar), shared by every worktree and run on the machine, so a
run computes only what an edit can change: an edit to JarPort ports every mod again (each one runs the code it touched),
but reuses the downloads, the names, the map, the registry reports and most of Exposure's answers; an edit to anything else
reuses the ports. A stand-in edit changes every mod's port key on its step; jars --affected then ports only the mods
the edit can change (those naming an edited stand-in's class, a subclass of it, or a stand-in that uses it: JarPort
--affected) and takes the others' rows from the last whole run, a partial summary for the edit-and-check loop that a whole
run proves before landing. jars prints which mods newly link, stop linking or changed their port against the run before and
against main's row, and the load --mods that proves only those in game. --verify computes everything again and fails where a kept answer differs (main's sweep).

--save keeps a jars or load summary in bench/exposure/, named for the update and the commit it ran on, so two pull
requests proving the same update keep two receipts instead of conflicting on one.

load is the proof that the list predicts the game: the mods jars says link, with the library mods each one's Modrinth
version lists as required (their release for the new version, else their old one ported along), are ported and
started together on a real server of the new release (mmt pack-check), then in a real client of it (pack-check --side
client: the title screen, a world, the inventory and every creative tab), since a server never runs client code; a
failed start drops the mod its log names and starts again. It reports each mod's server and client verdicts side by
side, and any mod that loaded on the server and failed in the client.

start-check --type TEXT starts only the mods the last jars run found TEXT unlinked or uncalled in: one fix's mods.
start-check --shard K/N takes the Kth of N equal parts, in its own folder: a whole sweep as short runs.

start-check is the answer with no game: the same ported jars, in the same pack load would start, go through mmt
start-check (the loader's own launch in one cold JVM a side, ended where the game would open its world or window), and
each mod ends failed (with the loader's, Mixin's or the game's own reason), a clash (its mixins apply without the other
mods and not beside them), passed (with the checks that ran: never "loaded") or left out. load runs it first and starts only what it passed. --against prints how its verdicts agree with
a saved game proof's (a load receipt): the mods the game loaded and it failed, and the ones the game failed and it passed.

jars also runs the JVM's verifier (the JDK's copy of HotSpot's) over every ported class against the new release, as the
game would when it loads the class: a value of a type the instruction using it does not accept, or a method declared
twice, is a VerifyError or ClassFormatError in game though every reference links, and the mod does not link. A class
route (a removed class moved to the class the game put in its place) the verifier refuses for a mod is left out for that
mod, and the old class is then a stand-in's (knowledge/standins) or reported gone.

The port also carries each mod's data files to the new release (tools/port/jar/DataIds.java): ids the game's own data fixers
rename, files the game would skip, tag entries made optional; what is left is each mod's "data" in the report, a
built-in game id (an enchantment effect type, a feature, a data component) the old release registers and the new one
does not, read from each release's own data generator report. The server refuses such a file, which the link check
cannot see; modsThatLinkAndData counts the mods that pass both.

steps measures the porter on every update at once, with no mods: GameDiff links each release to the next from the
game's own code, and for every update it counts the classes, methods and fields with no counterpart in the next release (renames,
moves and new signatures are linked and carried), and how many of them have a replacement learned from how the game's
own code changed (call rewrites, call chains, class replacements). A new kind of change the learner understands shows up in every
update here, not only in the one being worked on. Kept in bench/exposure/steps.json.
"""
import argparse
import functools
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import time
import urllib.parse
import urllib.request
import uuid
from concurrent.futures import ThreadPoolExecutor
from datetime import date
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import port_tools  # noqa: E402
from portboard import board, cachekeys, gameload, gamereleases, gamesteps, mainrecord, modrinth, portcheck, settings, startcheck  # noqa: E402


def tree_at(ref):
    """What a commit's sweep reads (the porter's sources, the rules, the pinned mods, the change index), unpacked once in
    .runs/exposure/at/SHA/ with this file beside it, so the commit's ports run here with the same cache and the same
    loader releases as this branch's: the base a branch is compared with."""
    sha = subprocess.run(["git", "rev-parse", "--verify", ref + "^{commit}"], cwd=settings.ROOT, capture_output=True, text=True).stdout.strip()
    if not sha:
        raise SystemExit(f"no commit {ref}")
    tree = settings.ROOT / ".runs" / "exposure" / "at" / sha
    if not (tree / "tools").is_dir():
        import io
        import tarfile
        packed = subprocess.run(["git", "archive", sha, "tools", "knowledge", "bench/exposure/mods", "coverage/changes/index.json"],
                                cwd=settings.ROOT, capture_output=True, check=True).stdout
        part = cachekeys.part_of(tree)
        with tarfile.open(fileobj=io.BytesIO(packed)) as t:
            t.extractall(part, filter="data")
        try:
            os.rename(part, tree)
        except OSError:
            shutil.rmtree(part, ignore_errors=True)
    (tree / "bench").mkdir(exist_ok=True)
    for name in ("exposure.py", "port_tools.py"):
        shutil.copyfile(Path(__file__).parent / name, tree / "bench" / name)
    shutil.copytree(Path(__file__).parent / "portboard", tree / "bench" / "portboard", dirs_exist_ok=True, ignore=shutil.ignore_patterns("__pycache__"))
    return sha, tree


def summary_kind(data):
    """Which summary shape a JSON file holds: a single-update jars summary, a load/start-check summary, or an all/join table."""
    if not isinstance(data, dict):
        return "unknown"
    if "modsThatLink" in data and "modsRead" in data:
        return "jars"
    if "verdicts" in data and ("client" in data or all(isinstance(v, str) for v in data["verdicts"].values())):
        return "load"
    if "total" in data:
        return "table"
    return "unknown"


def main():
    if "--at" in sys.argv:
        # Runs this command on another commit's porter: e.g. all --at origin/main for the base a branch is compared with.
        i = sys.argv.index("--at")
        sha, tree = tree_at(sys.argv[i + 1])
        rest = sys.argv[1:i] + sys.argv[i + 2:]
        rest = [str(Path(x).resolve()) if j > 0 and rest[j - 1] == "--out" else x for j, x in enumerate(rest)]
        print(f"running on {sha[:10]}'s porter, rules and pinned mods ({tree})", flush=True)
        sys.exit(subprocess.run([sys.executable, str(tree / "bench" / "exposure.py"), *rest], cwd=tree).returncode)
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = p.add_subparsers(dest="command", required=True)
    f = sub.add_parser("fetch")
    f.add_argument("--loader", required=True, choices=sorted(settings.FIRST))
    f.add_argument("--version", required=True)
    f.add_argument("--repin", action="store_true", help="list the most-downloaded mods again instead of the pinned ones")
    for name in ("jars", "load", "start-check"):
        j = sub.add_parser(name)
        j.add_argument("--loader", required=True, choices=sorted(settings.FIRST))
        j.add_argument("--from", dest="frm", required=True)
        j.add_argument("--to", required=True, help="the release to port to" + (" (jars: several, comma-separated, ported in one go)" if name == "jars" else ""))
        if name != "start-check":
            j.add_argument("--save", action="store_true", help="keep the summary in bench/exposure/, named for the update and this commit")
        j.add_argument("--out", type=Path, help="write the summary to this file (a folder that is there, or jars with several --to: LOADER-FROM-TO.json each in it)")
        if name == "jars":
            j.add_argument("--verify", action="store_true", help="port and ask everything again, and fail where a cached answer differs")
            j.add_argument("--type", dest="kind", help="port only the mods the last whole run held back with this type of break (or part of its text)")
            j.add_argument("--mods", help="port only these mods (Modrinth slugs, comma-separated)")
            j.add_argument("--affected", action="store_true", help="after editing the first step's stand-ins only: port just the mods the edit can "
                           "change, every other mod's row from the last whole run (a partial summary; a whole run proves it)")
        if name in ("load", "start-check"):
            j.add_argument("--mods", help="only these mods (Modrinth slugs, comma-separated), with the libraries they need")
        if name == "start-check":
            j.add_argument("--against", type=Path, help="a game proof of the same update (a load receipt): print how the verdicts agree")
            j.add_argument("--every", action="store_true", help="start the mods with references left unlinked too, not only those that link")
            j.add_argument("--shard", help="K/N: only the Kth of N equal parts of the mods, in a folder of its own (a whole sweep in short runs)")
            j.add_argument("--type", dest="kind", help="start only the mods whose last jars run left something unlinked or uncalled that holds this text "
                           "(one fix's mods, in place of all of them); implies --every")
    cp = sub.add_parser("check-plan", help="what a pull request's port check runs, as JSON {jobs, why} (port-check.yml's matrix)")
    cp.add_argument("--changed", type=Path, required=True, help="a file listing the files the pull request changed, one a line")
    cp.add_argument("--body", type=Path, help="a file with the pull request's description")
    cp.add_argument("--base", help="the commit the pull request is compared with (main), whose change index tells which updates are new")
    ga = sub.add_parser("gate", help="a port check's verdict: on a jars summary, fails when a mod that links in main's row stops; "
                                     "on a load receipt, when a mod it started does not load in game")
    ga.add_argument("summary", type=Path)
    ga.add_argument("--freed", type=Path, help="write the slugs of the mods that newly link here, comma-separated")
    ga.add_argument("--base", type=Path, help="the jars summary of the same pair and mods on the commit compared with (jars --at BASE); default main's saved row")
    ga.add_argument("--base-name", default="the base", help="what the base is, for the lines (e.g. main at SHA)")
    lp = sub.add_parser("load-plan", help="the updates a cloud game proof runs, as JSON (tools/cloud-run load's matrix)")
    lp.add_argument("updates", help="LOADER:FROM:TO or LOADER:FROM (the next release), comma-separated")
    lp.add_argument("--mods", default="", help="the slugs the proof asks of every update; one that no update pins stops the plan")
    ls = sub.add_parser("updates", help="the jobs all runs, each LOADER:FROM:TO,TO... (plan), as JSON (the cloud run's matrix)")
    ls.add_argument("--loader", choices=sorted(settings.FIRST))
    ls.add_argument("--only", help="LOADER:FROM or LOADER:FROM:TO, comma-separated")
    pn = sub.add_parser("pin")
    pn.add_argument("--loader", choices=sorted(settings.FIRST), help="one loader (default both)")
    pn.add_argument("--version", help="one release (default every one the loader is read for)")
    pn.add_argument("--repin", action="store_true", help="list again releases already pinned")
    al = sub.add_parser("all")
    al.add_argument("--loader", choices=sorted(settings.FIRST), help="one loader (default both)")
    al.add_argument("--only", help="LOADER:FROM,... the updates to run (default every one)")
    al.add_argument("--verify", action="store_true", help="port and ask everything again, and fail where a cached answer differs")
    al.add_argument("--jobs", type=int, default=4, help="updates run side by side (each JarPort takes up to 10 GB)")
    al.add_argument("--out", type=Path, help="write the table to this file (main's is on the generated branch, scoreboard/all.json)")
    jo = sub.add_parser("join")
    jo.add_argument("folder")
    jo.add_argument("--out", type=Path, help="write the table to this file")
    co = sub.add_parser("compare", help="what one table (all), jars summary, or load/start-check summary changes against another")
    co.add_argument("before", type=Path)
    co.add_argument("after", type=Path)
    st = sub.add_parser("steps")
    st.add_argument("--from", dest="frm", default="1.14.4")
    st.add_argument("--to", default="26.3")
    a = p.parse_args()
    settings.VERIFY = bool(getattr(a, "verify", False))
    if a.command == "steps":
        gamesteps.steps(a.frm, a.to)
    elif a.command == "jars":
        board.jars(a.loader, a.frm, [t.strip() for t in a.to.split(",") if t.strip()], a.save, a.out, kind=a.kind,
             only=[m.strip() for m in a.mods.split(",") if m.strip()] if a.mods else None, affected=a.affected)
    elif a.command == "check-plan":
        before = None
        if a.base:
            shown = subprocess.run(["git", "show", f"{a.base}:{settings.INDEX.relative_to(settings.ROOT).as_posix()}"], cwd=settings.ROOT, capture_output=True, text=True, encoding="utf-8")
            before = json.loads(shown.stdout) if shown.returncode == 0 else {"allVersions": []}
        jobs, why = portcheck.check_plan([f for f in a.changed.read_text(encoding="utf-8").splitlines() if f.strip()],
                               a.body.read_text(encoding="utf-8") if a.body and a.body.is_file() else "", index_before=before)
        print(json.dumps({"jobs": jobs, "why": why}))
    elif a.command == "gate":
        summary = json.loads(a.summary.read_text(encoding="utf-8"))
        if "client" in summary:
            lines, ok = portcheck.load_gate(summary)
        else:
            lines, freed, ok = portcheck.gate(summary, json.loads(a.base.read_text(encoding="utf-8")), a.base_name) if a.base else portcheck.gate(summary)
            if a.freed:
                a.freed.write_text(",".join(freed), encoding="utf-8")
        print("\n".join(lines))
        sys.exit(0 if ok else 1)
    elif a.command == "updates":
        only = {x.strip() for x in a.only.split(",")} if a.only else None
        loaders = [a.loader] if a.loader else sorted(settings.FIRST)
        every = [(lo, x, y) for lo in loaders for x, y in gamereleases.runs(lo)]
        # A name that picks nothing ran an empty sweep that looked like a result (0 of 0); say which instead.
        unknown = sorted(o for o in only or () if not any(o in (f"{lo}:{x}", f"{lo}:{x}:{y}") for lo, x, y in every))
        if unknown:
            raise SystemExit(f"--only names no update: {', '.join(unknown)} (LOADER:FROM for every update from it, or LOADER:FROM:TO)")
        print(json.dumps([f"{lo}:{x}:{','.join(tos)}" for lo in loaders for _, x, tos in board.plan(lo, only)]))
    elif a.command == "load":
        gameload.load(a.loader, a.frm, a.to, a.save, [m.strip() for m in a.mods.split(",") if m.strip()] if a.mods else None, a.out)
    elif a.command == "start-check":
        summary = gameload.load(a.loader, a.frm, a.to, False, [m.strip() for m in a.mods.split(",") if m.strip()] if a.mods else None, a.out, game=False,
                                every=a.every or bool(a.kind), kind=a.kind,
                                shard=tuple(map(int, a.shard.split("/"))) if a.shard else None)
        if a.against:
            print("\n".join(startcheck.agreement_lines(startcheck.agreement_of(json.loads(a.against.read_text(encoding="utf-8")), summary))))
    elif a.command == "load-plan":
        print(json.dumps(gameload.load_plan(a.updates, [m.strip() for m in a.mods.split(",") if m.strip()])))
    elif a.command == "all":
        only = {x.strip() for x in a.only.split(",")} if a.only else None
        board.every_update([a.loader] if a.loader else sorted(settings.FIRST), only, a.jobs, a.out)
    elif a.command == "pin":
        for lo in [a.loader] if a.loader else sorted(settings.FIRST):
            for v in [a.version] if a.version else [frm for frm, _ in gamereleases.updates(lo)]:
                if a.repin or not (settings.PINS / f"{lo}-{v}.json").is_file():
                    modrinth.pin(lo, v)
    elif a.command == "join":
        board.join(a.folder, a.out)
    elif a.command == "compare":
        before, after = (json.loads(f.read_text(encoding="utf-8")) for f in (a.before, a.after))
        b_kind, a_kind = summary_kind(before), summary_kind(after)
        if b_kind != a_kind or b_kind == "unknown":
            raise SystemExit(f"cannot compare {b_kind} summary ({a.before}) with {a_kind} summary ({a.after})")
        comparer = {"jars": board.compare_jars, "load": gameload.compare_loads, "table": mainrecord.compare}[a_kind]
        print("\n".join(comparer(before, after)))
    else:
        print(f"{len(modrinth.fetch(a.loader, a.version, a.repin))} {a.loader} mods for {a.version} in {settings.HOME / 'jars' / f'{a.loader}-{a.version}'}")


if __name__ == "__main__":
    main()
