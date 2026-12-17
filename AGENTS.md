# Minecraft Modding Tools

Every agent reads this whole file before every reply, so each line costs every task and outlives the change that added it. Before adding to it:
- Keep a line here only if an agent would get most tasks wrong without it and cannot learn it from code, `--help`, or a linked doc. Goals and rationale live in `CONTRIBUTING.md`.
- When agents repeat a mistake, fix the tool that lets them make it. Add a line only when that is not possible, and rewrite or delete the line it replaces in the same change.

`mmt` tests Minecraft mods and plugins, ports mod source between versions, converts between loaders, and diagnoses modpacks. What it does and why: `README.md`, `SCOPE.md`, `CONTRIBUTING.md`. Traps: `KNOWN_ISSUES.md`. Repo skills live in `.agents/skills/`.

## Commands

JDK 17+ for the CLI, JDK 25+ to compile the porter and benches, Bun, and Python 3.12+. On Windows use `mmt.cmd` and `python` for `./mmt` and `python3`.

```sh
./mmt help                            # every command
./mmt dev help                        # source checkout commands and short flags
./mmt dev test                        # checks affected by changed files (-a: every check)
./mmt dev cloud packs|ports|convert|load|exposure   # GitHub sweeps and port game proofs
wait-audit --since YYYY-MM-DD          # audit agent waits
```

Use `mmt` for builds and game launches, never raw Gradle or `--no-daemon`: launches outside it outlive their command.

## Rules

- Land proven commits directly on `main`. Sub-threads work in isolated worktrees and push to a branch; once proven locally or on the VPS (`bun bench/run-tests.ts` + real-scope proof), the Lead fast-forwards or cherry-picks verified commits onto `main` and pushes. `portable.yml` (`linux` + `windows`) and path-filtered `integration.yml`/`app.yml` verify every push to `main`. Use a PR only for outside contributors or large cross-cutting changes Jon wants to review first. Every commit's claims (tests pass, numbers) must match an actual run or receipt.
- Prove the smallest real scope, in-game when changing game behavior. Use `mmt dev ab` for pinned A/B, `mmt dev inspect` for signatures, blockers, and receipts, and `mmt dev start` on a pinned mod or `mmt start-check` on changed jars ([exact loop](bench/README.md#porting-loop)). For game proof, `compute run --need cpu -- ./mmt <check> --focus <mod>` runs one mod plus dependencies. Run the branch Port check by hand with `gh workflow run port-check.yml --ref BRANCH`. Time A/B runs interleaved on one machine.
- Sweeps go to the cloud (all packs, whole port corpus, every convert, jar scoreboard): `mmt dev cloud`; results land in `.runs/cloud/`. The scoreboard also runs with each release.
- A test proves something users depend on and fails on a wrong answer (vary inputs; change cached inputs mid-run). Delete tests that cannot fail. Add new checks to `bench/run-tests.ts`, nowhere else; repo runners and tools are Bun + TypeScript (no new `.py` glue).
- No runtime AI calls doing the agent's job; never learn from other mod creators' ports.
- General handlers for a type of problem, never a rule naming one mod, file, or customer.
- Never search the whole disk. Gradle's jars are under `~/.gradle/caches` (`modules-2/files-2.1/GROUP/NAME`, Loom's game jars in `fabric-loom/`); ours are in `~/.mmt`.
- Scratch, logs, and clones go in ignored `.runs/`. Third-party files (game jars, mappings, mods) are downloaded at run time, never committed.

## Where things are

- Architecture and extension rules: `ARCHITECTURE.md`. CLI: `tools/cli/Mmt.java` (entry and help), one class per command.
- Game probes: `tools/{agent,datacheck,mixincheck,nogame,packcheck,plugincheck,servercheck}/`. Modpacks: `tools/cli/Pack*.java` (`tools/packcheck/CONTRIBUTING.md`).
- Port rules: `knowledge/fixes.json`, each with a `test {error,before,after}` (`mmt dev rules --help`); game change map `coverage/changes/`.
- Perf: `perf`, `perf-optimize` (`PERFORMANCE.md`); kept runs `coverage/perf-runs.json`, patterns `knowledge/perf-patterns.json`.
- Receipts: `coverage/{ledger,measures}.json` (`bench/README.md`). Desktop app: `app/` (Rust on Rune). Website, `ROADMAP.md`, and jar scoreboard live on the `generated` branch (`bench/generated.py`).
- Queued work (preserved from retired `docs/STATE.md`; evidence stays in git, `PERFORMANCE.md`, and the ledgers above): Wave 3 cloud scoreboard refresh (`cloud-exposure.yml` on `main`) then reconcile numbers and rank blocked hops. Wave 4 Engine Rail 4: mixed-mixin splitting + `@WrapOperation` receiver retyping, `StructureProcessorType`/`Screen.renderBackground`/`RecipeSerializer.codec()`/`ScreenMouseEvents` bridges, `1.21.1→1.21.2` NeoForge callback adapters, NeoForge `1.20.4→1.20.5` native tick-event adapters; optional Speed Round 3 (incremental `mod.widened` reset, route-drop re-port, skip `COMPUTE_MAXS` on untouched methods). Open decision: standalone polling bridge helpers (`bench/bridge/run-bridge.ps1`, `bench/forgebridge/run-host.ps1`) — remove or move onto `ui-check`.
- CI on a ready PR: `portable.yml` (required: linux, windows), `integration.yml`, `app.yml`. By hand or at release: `port-check.yml`, `cloud-*.yml`.

## Gotchas

- Builds, MockBukkit, and loading prove no behavior: assert mod state in a real client, or a plugin on real Paper.
- Keep JBR's `-XX:TieredStopAtLevel=1` (C2 with hot redefinition crashes). Registry and mixin edits need a restart.
- The pack probe is written in Mojang names; each ART pass needs `--lib` in its input's names.
- Java: one statement per line.
