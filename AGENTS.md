# Minecraft Modding Tools

MMT helps a mod author port and test a mod, and helps a pack maintainer find out what's broken and fix it. It's also the shared account, taken from real Java, of what changes across versions and loaders (`1.7.10` to `26.x`, Forge, NeoForge, Fabric, Quilt, Paper) that MC Hyper's Rust server and the Horizon client both build on. `SCOPE.md` tracks MMT's own CLI and desktop tools; `../mc-hyper/scoreboard.md` tracks the end-to-end compatibility matrix.

## Getting going

- [SCOPE.md](SCOPE.md) says what's claimed as supported, [ARCHITECTURE.md](ARCHITECTURE.md) where to extend. `./mmt help` and `./mmt dev help` list commands (`mmt.cmd` on Windows, and `python` for `python3`).
- The CLI needs JDK 17+, the porter and benches JDK 25+, plus Bun and Python 3.12+. Launch builds and games through MMT so cleanup follows the command.
- `./mmt dev test` runs the affected checks; add new ones through `bench/run-tests.ts`. New runner code is Bun and TypeScript. Java is one statement per line.
- Scratch files, logs and clones go in the ignored `.runs/`. Third-party inputs are fetched at runtime (look in the Gradle cache or `~/.mmt` for jars). Game files, private profiles and credentials stay out of Git.

## Getting the truth from Java

Capture actual values, types, identities, ordering and failures with a pinned game, mappings, loader build and side. File and field names only tell you where to look: behavior, side, registry IDs and which provider wins have to be observed. Reject a missing, changed or ambiguous reference out loud. One repeatable capture per shared capability beats many; compare independent callers across packs, include a deliberately wrong input, and keep the original bytes. See [the reference workflow](bench/oracle/README.md#generating-versioned-bindings).

- Version changes go under `coverage/changes/`, tested fixes in `knowledge/fixes.json` (`./mmt dev rules --help`). Derive general rules from the game's own code: no mod-specific rules, no learning from other authors' ports, no AI calls at runtime.
- Shared Java scenarios, replay controls and ordered packet comparisons go in [the oracle](bench/oracle/README.md), registered in `bench/oracle/run.ts`. Protected fixtures, engine hooks, transport, process control and desktop automation stay with their products.
- The server owns world simulation, saves and shared Java execution; Horizon owns client bindings, models, input and rendering. A successful port, a successful constructor and a working game session answer three different questions.

## Checking

- `./mmt dev oracle check` for changes both products share (MMT layer, pinned inputs, Java replay).
- `./mmt dev oracle registry-proof --local-layer` for unpublished library changes, without `--local-layer` for locked builds. `MMT_ROOT` swaps data files without changing either product's Cargo lock.
- Compare the same trusted inputs, keep repeated and same-tick packets in order, re-record stale captures, and include a control that fails for the intended reason.
- `./mmt dev inspect`, `./mmt dev ab` and the [porting loop](bench/README.md#porting-loop), asserting state in game or on real Paper. Keep JBR's `-XX:TieredStopAtLevel=1` during hot redefinition, restart after registry or mixin edits, and give each ART pass libraries in its input namespace.
- Broad sweeps run with `./mmt dev cloud`; for speed, interleave equal runs on one machine ([PERFORMANCE.md](PERFORMANCE.md)).

## Landing

Commits land on `main` through `door` (`door.json`); pull requests are for outside contributors or a requested review. The website, roadmap and jar scoreboard live on the `generated` branch, built with `bench/generated.py`, with every claim backed by a check or receipt you can rerun.
