# Minecraft Modding Tools

Help authors port and test mods, and help pack maintainers diagnose and repair installations. Give MC Hyper's Rust server and Horizon client a shared account of what changes across game versions and loaders, backed by observations from Java.

## Start with the user action

- Read [scope](SCOPE.md) for support claims and [architecture](ARCHITECTURE.md) for extension points. Discover commands with `./mmt help` and `./mmt dev help`. On Windows use `mmt.cmd` and `python` in place of `./mmt` and `python3`.
- The CLI needs JDK 17 or newer. Use JDK 25 or newer for the porter and benches, plus Bun and Python 3.12 or newer. Launch builds and games through MMT so cleanup follows the command.
- Run `./mmt dev test` for affected checks and add new checks through `bench/run-tests.ts`. Use Bun and TypeScript for new runner code. Keep Java to one statement per line.
- Put scratch files, logs and clones in ignored `.runs/`. Fetch third-party inputs at runtime. Search the relevant Gradle cache or `~/.mmt` for jars. Keep game files, private profiles and credentials out of Git.

## Choose the owner

- Capture actual Java values, types, identities, ordering and failures with pinned game, mappings, loader build and side. Paths and symbols locate candidates. Never infer behavior, side, registry IDs or provider selection from file or field names. Reject absent, changed or ambiguous references explicitly.
- Prefer one repeatable capture per shared capability. Compare independent callers across packs, include an incorrect-input control and preserve the original bytes. See [the reference workflow](bench/oracle/README.md#generating-versioned-bindings) and the server's `docs/compatibility-workflow.md`. Keep discovery, verified execution and live play separate.

- Record version changes under `coverage/changes/` and tested fixes in `knowledge/fixes.json`. Inspect them with `./mmt dev rules --help`. Derive general rules from the game's code. Avoid mod-specific rules, learning from other authors' ports and runtime AI calls.
- Add shared Java scenarios, replay controls and ordered packet comparisons to [the oracle](bench/oracle/README.md). Register commands in `bench/oracle/run.ts`. Keep protected fixtures, engine hooks, transport, process control and desktop automation with their products.
- The server owns world simulation, saves and shared Java execution. Horizon owns client bindings, models, input and rendering. Keep the three repositories separate. A successful port, a successful constructor and a working game session answer different questions.

## Check the result

- For shared data run `cargo test --manifest-path crates/mmt-layer/Cargo.toml`, then `./mmt dev oracle check` with both products. Check their fingerprints, change an input to force invalidation and restore it.
- Use `./mmt dev oracle registry-proof --local-layer` for unpublished library changes and `./mmt dev oracle registry-proof` for locked builds. `MMT_ROOT` selects data files without changing either product's Cargo lock.
- Compare the same trusted inputs. Preserve repeated and same-tick packets in order. Re-record stale captures. Include a control that fails for the intended reason.
- Use `./mmt dev inspect`, `./mmt dev ab` and the [pinned porting loop](bench/README.md#porting-loop). Assert state in game or on real Paper. Keep JBR's `-XX:TieredStopAtLevel=1` during hot redefinition. Restart after registry or mixin edits. Give each ART pass libraries in its input namespace.
- Run broad sweeps with `./mmt dev cloud`. For performance comparisons interleave equivalent runs on one machine. Use [the measurement guide](PERFORMANCE.md).

## Land the change

- Land verified commits on `main`. Keep delegated edits isolated for integration by the lead. Reserve pull requests for outside contributions or requested review. Check the portable Linux and Windows jobs and affected integration or app jobs.
- Keep the website, roadmap and jar scoreboard on the `generated` branch. Use `bench/generated.py` for generation. Ground claims in reproducible checks or receipts.
