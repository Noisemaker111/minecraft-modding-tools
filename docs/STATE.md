# Project state

The Project Lead's ground truth across compactions: where the project stands and what is next. Rewrite a line when it
stops being true; what a change did belongs in its PR, how something works next to its code. Numbers here are dated
and point at the record that holds them, so a reader re-reads the record instead of trusting the copy.

Last checked: 2026-12-08, main at `319b7de7` (#254).

## Where to look first

- Goals and steps: `coverage/roadmap.json` (the goal, 5 goals, decisions) and `coverage/roadmap/goal-N/*.json` (one
  file per step, `status` done/doing/next/later). List what is open:
  `python -c "import json,pathlib;[print(f.parent.name,f.name,json.loads(f.read_text('utf-8'))['status']) for f in sorted(pathlib.Path('coverage/roadmap').glob('goal-*/*.json'))]"`.
- Port scoreboard: main's table is on the `generated` branch (`python bench/generated.py show scoreboard/all.json`);
  on 2026-12-08 it was from `6b2ac399` (#243): 6,794 of 9,577 mod ports link. A PR proves its ports with
  `bench/exposure.py jars --mods/--type` and its Port check, never a whole sweep.
- Receipts: `coverage/ledger.json`, `coverage/measures.json` (`bench/README.md`).

## Recent work (main)

Since 2026-11-23 the PRs are almost all goal 2 (port any mod to any version): one PR per update pair or per type of
break, each with its Port check (#242–#254). #245/#246/#247 made the Port check and the offline checks cheaper.
#254 wrote down Jon's Diorama rules and the start-check speed target.

## Active tracks (status `doing` on 2026-12-08)

- Goal 2, porting: 16 steps doing, mostly porter learning (mixins into changed methods, stand-ins, reshaped
  constructors, older Java, ports back to older releases, one any-version count from source).
- Goal 3, modpacks: 3 steps doing (Sismeel's Forge 1.20.1 pack, detect and repair in game, any pack as input).
- Next up by status: goal 1 (bot on a modded server, older Paper), goal 4 (bridge needs of top mods, Forge to
  NeoForge on DragonMine Z), goal 5 (say what causes lag in under a minute).

## Open work nobody has landed

- Draft PRs from 2026-11-23, untouched since: #218 "Scoreboard answers each update sooner" (`t3/sooner-answers`),
  #226 "Cloud jobs keep the files they download" (`t3/maven-artifact-cache`), #227 "Wide cloud runs stop in minutes
  on setup bugs" (`t3/smallest-first`). Each needs a decision: finish against main or close (Jon's call to close).
- Local-only `rescue/*` branches in the root checkout, each the uncommitted edits of a T3 thread saved on 2026-12-07,
  not on origin: `rescue/5c31395a` "Mixins follow changed signatures" (8 files, +701), `rescue/c4373fe3` "Port back
  Fabric to 1.19.2 and 1.18.2" (32 files, +2,028), `rescue/b550e532` "Port: call template" (8 files, +121),
  `rescue/d15b19b6` "Any-version port count" (8 files, +345). Each is to be read against main and either carried
  into its step's PR or deleted (deleting is Jon's call).

## How the work runs, measured

- PRs, last 30 days (improving-repo-practices audit, 2026-12-08): 204 opened, 197 merged, 4 closed unmerged, median
  854 lines changed. 34 near-duplicate titles are the port series ("More Fabric 1.20.1 mods port back to 1.19.3"
  ×7): each is a proven slice of one update pair, but the same title on 7 PRs hides which mods each one freed;
  a title naming the mods or the type of break each frees reads better.
- CI, last 1,000 runs: ~16,500 runner minutes, half of them the whole jar scoreboard (cloud-exposure, 105 runs,
  26 failed, 30 cancelled), nearly all on 2026-11-22/23, before #219 gave pull requests the Port check. Since then it
  runs by hand only, as `AGENTS.md` says. `port-check.yml` was the one workflow with no `timeout-minutes`; its jobs now stop at 5/45/5 min (longest real run 10 min).
- Agents' loops (wait-audit since 2026-11-24, 63 threads): `bench/exposure.py jars` 72 runs, 1.5 h in 15 threads,
  a run 1–4 min when the port or route maps are rebuilt (map up to 173 s, port 40–90 s, Exposure's answers ~20 s), a
  second or two when cached. jars now prints each stage live with its time on stderr, so it needs no
  `> file; head` and no timing by hand. Also 499 one-off log/JSON parse scripts and 441 one-off number scripts.

## Follow-ups (not done here)

- The legacy PowerShell lane (`mmt.ps1` verbs ui/node/suite/world/look/mp/scenario/status/stop/restart/lint/bench,
  `tools/mp.ps1`, `tools/capture-launch.ps1`, `bench/bridge/run-bridge.ps1`, `bench/forgebridge/run-host.ps1`) holds
  the repo's 12 remaining sleep-poll waits. `AGENTS.md` keeps that lane and forbids extending it, and every one of
  those waits drives a real game, which cannot be proven without starting Minecraft. The root fix is moving those
  verbs onto the Java CLI's own waits and retiring the scripts, as its own roadmap step.
- One-off parsing of exposure output (499 scripts): the summaries are JSON already; a `jars --json` view, or naming
  the fields agents read most in `bench/README.md`, would cut it. Measure which fields first (wait-audit
  `--examples`).
- Agents' one-off file edits through `python - <<EOF` scripts (213): the editor tools do this; no repo change.
