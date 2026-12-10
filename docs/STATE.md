# Project state

The Project Lead's ground truth across compactions: where the project stands and what is next. Rewrite a line when it
stops being true; what a change did belongs in its PR, how something works next to its code. Numbers here are dated
and point at the record that holds them, so a reader re-reads the record instead of trusting the copy.

Last checked: 2026-12-09 10:15 PM EST, main at `2e886da0` (0 open PRs; trunk-based direct commits active; all 5 Nov 28 rescue/porting branches cleared).

## Active board (2026-12-09)

- **Landed today on `main` (+42 newly-linked mod ports across 4 major updates, -3,200+ broken refs, 0 regressions):**
  - Tooling & workflow: #259 (4th Wall MMT rules in `AGENTS.md`), #260 (`mmt why` in `bench/run-tests.ts` + VPS JDK PATH fallback + `!tools/cli/Why.java` in `integration.yml`), #226 (`t3/maven-artifact-cache`), #261 (retired `install-mmt.ps1`, `mmt.ps1`, `Lab*.java`, -7,629 lines), #263 (bounded `run-tests.ts` concurrency, `Why.java` Windows `--jq` fix, `PackageAcceptanceTest` temp-dir isolation), `b70daf83` (trunk-based direct commits + ruleset `27330521` admin bypass + post-push CI), #227 (`t3/smallest-first` Bun+TS canary workflows, live cloud proof `48439598337`), `33cb002d` (`bench/portboard/porter.py` VPS `jdk-25*` detection), `335020cf` (`StartCheck.java` creates missing VPS client assets folder). Closed #218; pruned 15 superseded branches + 4 stale worktrees + all 5 salvaged Nov 28 rescue branches/worktrees.
  - Porting: #262 (Mixin retargets + cascade templates: -132 refs, 0 regressions), #264 (forward `copyOlder`: -275 refs across 105 mods, 0 regressions), `99edd7bc` (Fabric 1.20.4 -> 1.20.5 stand-ins pruned against `copyOlder`: +10 Fabric mods linking [8/10 `start-check`], +1 NeoForge mod, -592 refs), `40ccaf11` (`CarriedLibraries`/`Constructors`/`JarEntries` + Fabric 1.20.1 -> 1.19.2 backport: +9 Fabric mods [7/9 `start-check`], -1,340 refs), `335020cf` (NeoForge 1.20.6 -> 1.20.4 backport + narrowed overload rename + DFU 7 `Codec.dispatch`: +11 NeoForge mods [13/13 jars passed client `start-check`, 40/40 mixins], -287 refs), `2e886da0` (`1.21.1 -> 1.21.2` 64 shared/loader semantic stand-ins: +8 Fabric [6/8 `start-check`, -400 refs] + +3 NeoForge [-541 refs], 0 regressions).
- **In progress now:**
  1. `lead/abstract-methods-standin` (Opus 5.5 high): fix `tools/port/jar/AbstractMethods.java` to walk rewritten stand-in superclasses (`mod.supers.get(c.name)`) so newly-abstracted 1.21.2 methods (`EntityRenderer.createRenderState`, `RecipeProvider.buildRecipes`, `Entity.hurtServer`, `RenderLayer.render`) unlock `comforts`, `handcrafted`, and other 1–2 break subclasses.
  2. `lead/exposure-ab-cli` (Neon high): build `bun bench/exposure-ab.ts` one-shot A/B porting comparator (4th Wall fleet audit handoff) and fix `bench/exposure.py compare` on `jars` summaries.
- **Next unblocked:**
  - `B1`–`B3` bridge mirrors/layers + retiring remaining Python runners (`bench/exposure.py`) to Bun + TS + next semantic redesigns (`VertexConsumer`/`BufferBuilder`, `EntityRenderState`, `RenderSystem`/`RenderPipeline`).
- **Parked for Jon's scope check:**
  - `atm9-performance` (PR #105: Goal 5 `pack-run --players N`, `MmtCrowd`, Forge 1.20.1 SRG agent, per-mod lag attribution, 3 ATM9 perf runs) — kept untouched aside until Jon reviews whether it fits scope.

## Decisions (2026-12-08–09)

- **Trunk-based direct commits to `main` (2026-12-09):** Jon's call — MMT had way too many PRs (264 PRs, 7 in one hour) because GitHub ruleset `27330521` blocked direct admin pushes and `portable.yml` only ran on PRs. Learned from `ghostty-org/ghostty` (78% direct commits on `main`, post-push CI) and Jon's own repos (`4thwall`, `ark-render`, `robrun-offline`, `voltage`): ruleset `27330521` now allows Repo Admin bypass (keeping `deletion`, `non_fast_forward`, and PR required checks), and `portable.yml`/`integration.yml`/`app.yml` verify every push to `main` (`--base github.event.before` / path-filtered). Sub-threads prove work in worktrees; Lead lands verified commits straight onto `main`. PRs only for outside contributors or large reviewable changes.

- **Bun + TypeScript for repo runners:** Jon's call — no new `.py` glue for test/bench/cloud runners; replace existing `.py` runners (`bench/run-tests.ts` replaced `run_tests.py` in #257, `tools/cloud-run.ts` replaces `cloud-run.py`, next: `exposure.py`, etc.) and retire each `.py` runner once its Bun replacement is proven.
- **Stand-ins & bridges generator coverage (measured 2026-12-08 across all 2,545 Java files, 98.1% spot-check accuracy):** 1,328 of 1,978 bridge files (67.1%) are already generated (`bench/bridge_generate.py`, `bench/bridge_tags.py`). Of the 1,217 actually hand-written files (567 stand-ins + 650 hand bridges), **39.3% (478/1,217)** can be deterministically generated (40.2% of MC/loader hop stand-ins via forward `copyOlder` + learner extensions; 42.3% of hand bridges via loader API mirrors, marker mixins, and canonical version layers), while **54.4% (662 hand files, 63.5% of hand LOC)** — driving **~65% of blocked mods** on every major update — require semantic redesign answers (`VertexConsumer`/`BufferBuilder`, `EntityRenderState`, `RenderSystem`/`RenderPipeline`, cross-loader glue). Do not spend a month on a generic stand-in generator expecting it to break the 45-mod plateau; take ~1 week for the high-ROI deterministic eliminations and put the main porting push into top mod-unblocking semantic redesigns.

## Where to look first

- Goals and steps: `coverage/roadmap.json` (the goal, 5 goals, decisions) and `coverage/roadmap/goal-N/*.json` (one
  file per step, `status` done/doing/next/later). List what is open:
  `python -c "import json,pathlib;[print(f.parent.name,f.name,json.loads(f.read_text('utf-8'))['status']) for f in sorted(pathlib.Path('coverage/roadmap').glob('goal-*/*.json'))]"`.
- Port scoreboard: main's table is on the `generated` branch (`python bench/generated.py show scoreboard/all.json`);
  on 2026-12-08 it was from `6b2ac399` (#243): 6,794 of 9,577 mod ports link. A PR proves its ports with
  `bench/exposure.py jars --mods/--type` and its Port check, never a whole sweep.
- Receipts: `coverage/ledger.json`, `coverage/measures.json` (`bench/README.md`).

## Recent work (main)

- 2026-12-08 recovery (#255–#258): OS event waits (`bench/events.py`), live timed `exposure.py jars` (#255), honest roadmap state (19 stale `doing` steps -> 0) and live `measures.json` receipts + 22 hot-file `repo-map` comments (#256), fast per-file Bun test runner `bench/run-tests.ts` (rule edit `104 s -> 4.5 s`), 52 `jar-port` tests in 1 single JVM (`TestMains.java`), `port-check.yml` moved off PR pushes, stale PR/coordinator/PC-ban rituals lifted from `AGENTS.md` (#257), and `mmt why` + self-diagnosing Bun `tools/cloud-run.ts` (#258).
- Earlier (2026-11-23–12-07): goal 2 porting PRs (#242–#254) and Diorama rules / start-check speed target (#254).

## Active tracks (status `next` on 2026-12-08; 0 stale `doing`)

- Goal 2, porting: 12 steps ready in `next` (porter learning for mixins/stand-ins/constructors/older Java, backports, any-version count); prioritize high-ROI deterministic eliminations (~1 week) then top mod-unblocking semantic redesigns per the generator audit above.
- Goal 3, modpacks: `next` on detect/repair in game and any pack as input (Sismeel's pack step 30 marked done).
- Next up by status: goal 1 (bot on a modded server, older Paper), goal 4 (bridge needs of top mods, Forge to NeoForge on DragonMine Z), goal 5 (say what causes lag in under a minute).
- Retired 2026-12-09 on Jon's go: `install-mmt.ps1` and the old PowerShell lane (`mmt.ps1`, `install.ps1`, `tools/*.ps1` except `bootstrap-jre.ps1`, `tools/{LabAgent,LabDaemon,ApiDiff,SymbolDiff}.java`, the version nodes' `warm.ps1`). Its verbs now print the portable command that replaced them (`Mmt.RETIRED`). The internal `legacy-agent` command and its check in `bench/run-tests.ts` still stand; nothing outside that check calls it now.

## Open work nobody has landed

- Draft PRs from 2026-11-23, untouched since (closing is Jon's call):
  - #218 "Scoreboard answers each update sooner" (`t3/sooner-answers`, base closed #210): parts 1–3 already landed via
    #219/#234/#239/#247; `tools/cloud-run.ts` now streams live job progress and prints failed-run errors via `mmt why`,
    so #218 is largely superseded. Close (Jon's call).
  - #226 "Cloud jobs keep the files they download" (`t3/maven-artifact-cache`, 9 files, `+346/-22`): unmerged, not
    superseded (`VersionMap` still blames "no published intermediary" on network resets); needs rebase and cache-hit run.
  - #227 "Wide cloud runs stop in minutes on setup bugs" (`t3/smallest-first`, 9 files, `+709/-60`): unmerged, not
    superseded, never measured (proof runs cancelled in backlog); needs rebase against recent workflow edits.
- Real unmerged branches (keep/salvage vs discard is Jon's call):
  - `atm9-performance` (`9c63c766`, also on `origin`, 11 commits, 46 files, `+6,832/-58`): PR #105 merged into
    `diorama-round5` two days after #98 had already squash-merged into `main`, so `pack-run --players N`,
    `MmtCrowd.java`, SRG agent/eval, and ATM9 Lionfish/ModernFix/spark runs and patterns never reached `main`.
  - `rescue/5c31395a` (local-only, 8 files, `+701/-36`, matches wt `t3-b67ee017`): multi-version Mixin selector
    filtering, lambda target reading, synthesized `CallbackInfoReturnable` adapters, owner-less `@At`.
  - `rescue/c4373fe3` (local-only, 32 files, `+2,028/-8`, matches wt `t3-2a77bd36` / `t3/backport-fabric-1193-1182`):
    Fabric 1.20.1 backport to 1.19.2 with 25 stand-ins and JOML carried library nesting.
  - `rescue/b550e532` (local-only, 8 files, `+121/-18`, matches wt `t3-c8066755`): `FixExpr.Then` cascade call template
    and backward-jump `JarPort.covers` fix.
  - `t3/fabric-1204-1205-standins` (`bd61bfa1`, local-only, 26 files, `+1,021/-3`) and `t3/neoforge-backport-1204`
    (`c021ebee`, local-only, 24 files, `+969/-13`): unmerged stand-ins and porter fixes.
- Local workspace hygiene (2026-12-08): 47 provably merged/clean worktrees (`62 -> 15`) and 151 provably merged local
  branches (`179 -> 29`) pruned. Superseded local leftovers waiting on Jon's go to delete: `rescue/d15b19b6` +
  `t3/any-version-port-measure` (superseded by #189/#219/#222), `m/210` (conflict wt of closed #210), `.runs/rev`
  (pre-#94 scratch), plus 11 superseded local branches (`desktop-app-ci`, `desktop-app-full`, `ci/fast-ci`,
  `feat/cloud-offload`, `diag/mac-perf-flake`, `pr94`, `sweep-on-ready-speed`, `t3/source-builds-run`,
  `t3/smallest-first-broken`, `t3/one-home-per-job-tool`, `mm/218`).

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

- The PowerShell lane is retired (2026-12-09). Its last sleep-poll waits are in the two standalone bridge helpers,
  `bench/bridge/run-bridge.ps1` and `bench/forgebridge/run-host.ps1`. Those bridge mods (`bench/bridge`,
  `bench/forgebridge`) were fed to games by the retired `install.ps1`/`mmt.ps1`; nothing in the portable CLI uses them,
  so whether to delete them or move them onto `ui-check` is Jon's call.
- One-off parsing of exposure output (499 scripts): the summaries are JSON already; a `jars --json` view, or naming
  the fields agents read most in `bench/README.md`, would cut it. Measure which fields first (wait-audit
  `--examples`).
- Agents' one-off file edits through `python - <<EOF` scripts (213): the editor tools do this; no repo change.
