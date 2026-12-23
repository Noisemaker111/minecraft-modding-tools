# Benchmarks and porting reference

Plans, dated status and findings belong in PRs/issues. Documentation describes current use.

Run `./mmt dev help` (`mmt.cmd dev help` on Windows) for the source checkout commands. `dev test -o bun-tests,copies`
runs selected checks and `dev board -n 5` ranks main's scoreboard by blocked mods. Add `-p LOADER:FROM:TO` to look up one
hop or `-j` for JSON using the same selection.

- `coverage/roadmap.json` and `coverage/roadmap/goal-N/NNN-ID.json` (one file per step): the existing goals, step and measure schema consumed by the bench tools and generated dashboard. Keep new plans and status in PRs/issues.
- `coverage/measures.json`: every number we show. A measure is one thing measured the same way (warm and cold are separate measures), with dated points that each name a source, and a target with a date and the step that reaches it.
- `coverage/ledger.json`: every port that was run, with its timing. A run not in the ledger did not happen. Measures such as mods working and updates working per loader are computed from it.

Recording, so no one edits those files by hand:

- `python bench/record.py port RECEIPT --mod NAME [--status S --detail TEXT] [--measure ID]` turns a port run into a ledger row, read from the receipt `mmt port` printed.
- `python bench/record.py perf RECORD [RECORD ...]` keeps optimization-session runs (the record.json that `mmt perf`, `perf-optimize` and comparison scripts write) in `coverage/perf-runs.json`, checked first. `knowledge/perf-patterns.json` cites accepted runs there as proof.
- `python bench/perf_sessions.py [--session NAME] [--local] [PATH ...]` sums those runs: wall time per phase, accepted and rejected candidates with the reasons, and the slowest steps. `python bench/test_perf_sessions.py` checks it.
- `python bench/measures.py add ID VALUE --source WHERE [--n N] [--note TEXT]` records a point.
- `python bench/measures.py table [IDS] [--area AREA] [--step N]` prints the standard Markdown table for a PR body or report.
- `python bench/measures.py check` validates the roadmap and the measures.

## Porting loop

1. Pick a blocker and the affected slugs from `./mmt dev inspect receipt JARS.json -k send`. Paste its
   full member ref into `./mmt dev inspect member 'call: net.minecraft.server.network.ServerGamePacketListenerImpl.send(Lnet/minecraft/network/protocol/Packet;)V' -p fabric:1.20.1:1.20.2`.
   Add `-c` for the body, or use `class OWNER` for all declarations. `--route MAP.json` pins loader builds from the
   route printed by `jars`. For a missing named game jar, use `java tools/GamePrep.java named VERSION` to populate MMT's cache.
   Access flags are the jar's declarations before the loader applies access transformers or wideners.
2. Change the general engine rule or add a [stand-in](../knowledge/standins/README.md) using the two releases' own APIs.
3. Run `./mmt dev ab -b BASE_SHA -p fabric:1.20.1:1.20.2 -m SLUGS --out .runs/ab.json`.
   Pin the base and affected slugs. Use `--before BEFORE.json --after AFTER.json` to compare saved `jars` results.
4. Run `./mmt dev start -p fabric:1.20.1:1.20.2 -m SLUGS -o .runs/start.json` for pinned mods and their dependencies.
   It prints verdicts and failure logs. Without `-o`, find the summary under `.runs/dev-start/`. To check your own jars,
   use `./mmt start-check --pack PORTED_PACK --minecraft 1.20.2 --loader fabric --side both --jars PORTED_MOD.jar --json`.
   Include the dependencies in the pack. Read that receipt with `./mmt dev inspect receipt .runs/ab.json START_RECEIPT.json`.

All inspector subcommands accept `--json`. A/B saves blocker counts. Add `--before-jars BEFORE.json --after-jars AFTER.json`
to the receipt command for the exact impacted slugs. A/B exits 1 on regressions.

Other port checks:

- `python bench/exposure.py compare BEFORE.json AFTER.json` diffs two `all` tables, two `jars` summaries, or two `load`/`start-check` summaries.
- `python bench/port_board.py` ports every pinned mod in `bench/port-cases.json` from a clean checkout with `mmt port --fix`, and shows each against what is recorded and against the last run, then the errors still left grouped by the game update that caused them. `--only ID`, `--changed` (only the cases a rule this branch changed crosses: the local check before merge), `--list`, `--record`, and `--mmt PATH` to test another worktree's mmt. Clones and results live in `.runs/port-board/`.
- In the cloud, one runner per case: `./mmt dev cloud ports [-f cases=ID,ID]` (`.github/workflows/cloud-ports.yml`).

The port sweep, for what is missing across many mods rather than one:

- `bench/sweep/corpus.json` pins open-source mods (Fabric yarn and Mojang-named, NeoForge, multi-loader and Stonecutter builds, 1.16.5 to 26.3) to a commit; they are test subjects only, never a source of rules.
- `python bench/sweep.py plan` lists the ports: each mod's adjacent release and the common long jumps (older -> 1.20.1, 1.20.x -> 1.21.1, 1.21.x -> 1.21.6 and -> 26.3, 26.x either way).
- `python bench/sweep.py run --tag NAME [--jobs 2] [--resume] [--mmt PATH]` builds each pinned source on its own version first, then ports it; per run it writes `.runs/sweep/runs/NAME/` with the build result, errors before and after, each error's class and API, wall times, and where it built a hidden load check (ui-check plus the loader's mod list) and a registry check of the blocks and items the mod's own assets name. Each mod's Gradle daemons and game are stopped as soon as its ports finish. `--mmt` sweeps a frozen worktree while this one changes.
- `python bench/sweep.py summary --tag NAME [--compare OLD] [--save]` prints pass rates per jump and the ranked gap tables (error classes, then APIs, by mods blocked); `--save` keeps the compact result in `bench/sweep/results/NAME.json`.

- `./mmt dev rules [--only RULE_ID] [--write]` gives each port rule without a test one from real mod source: the first code in the pinned mods its `find` matches, and what the porter's own rewrite makes of it. `--source DIR:yarn|mojmap:LABEL` searches another checkout too.

Generated after every merge and committed to the `generated` branch, never to main (`.github/workflows/generated.yml`, `bench/generated.py`):

- `python bench/generated.py build` writes the site (`docs/index.html`, the dashboard and porting map) and `ROADMAP.md` into `.runs/generated/` as main would publish them, with main's scoreboard from the `generated` branch.
- `python bench/test_measures.py`, `python bench/test_record.py` and `python bench/test_ledger_rule.py` are the PR checks for all of the above.

What a game session costs:

- `python bench/session_cost.py client --root PROJECT [--record]` measures one hidden client from cold, idle, warm, from the saved launch and with a dedicated server: memory, CPU, time and windows left on screen, read from the operating system.
- `python bench/session_cost.py parallel --root PROJECT --count 8 [--jvm FLAGS] [--record]` starts that many hidden clients at once from the saved launch, each to a 1280x720 capture.
- `--record` keeps the result in `bench/session-cost/` and adds its points to `coverage/measures.json`. `python bench/test_session_cost.py` (PR CI, all three systems) checks the process reader.

`bench/viz.py` holds the chart components (sparkline card, Gantt timeline, burn-up, columns, status chip). Draw any new number with one of them, or add a component there.

`bench/data.json`, `port/results.json` and `mods/results.json` are retained machine-readable measurements; cloned mods and logs are ignored. Compare runs only when commands, assertions, server builds and cache conditions match; historical AgentCraft runs used different setups and do not establish a speedup.

Performance evidence: [performance.md](performance.md) documents capture validation, per-run distributions and paired comparisons with uncertainty. Run `python3 bench/performance.py --help`. This analyzes supplied captures; it does not collect game telemetry.

Shared Java-vs-Blood compatibility oracle (`blood-compat`, `blood-replay`, `check --blood`): [oracle/README.md](oracle/README.md) and [oracle/DEDUPLICATION_MAP.md](oracle/DEDUPLICATION_MAP.md).

Live JVM/game captures and local scenario reports: [PERFORMANCE.md](../PERFORMANCE.md).
