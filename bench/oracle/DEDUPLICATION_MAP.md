# Cross-Repo Oracle & Scanner Deduplication Map

MMT (`minecraft-modding-tools`) is the **single source of truth** for Minecraft version/loader knowledge (`knowledge/*.json`), mod-loader tooling (`port`, `convert`, `pack-check`, `start-check`, `mixin-check`, `perf`), and Java-vs-Blood reference oracles (`bench/oracle/`).

Over time, duplicate pack scanners, mixin censuses, JAR constant-pool scanners, and parity checkers accumulated across `mc-hyper` and `mc-client-hyper`. This inventory classifies every script across all three repositories so sibling repos can thin down to tiny entrypoints pointing straight at MMT (following the pattern already proven by `mc-hyper/tools/mmt-oracle.ts` and `mc-client-hyper/tools/hyper/oracle.ts`).

## 1. Canonical Owner: `minecraft-modding-tools` (MMT)

| Tool / Path | Responsibility | Consumers |
| --- | --- | --- |
| `knowledge/*.json`, `coverage/changes/` | Authoritative versioned registries, crafting remainders, NeoForge network contracts, loader metadata rules (`pack-loaders.json`), loader API rules (`loaders.json`), and cross-version change graph | MMT CLI, `mc-hyper`, `mc-client-hyper` |
| `bench/oracle/run.ts` + `workspace.ts` | Unified oracle CLI router (`mmt dev oracle <cmd>`) + Blood/Java/legacy workspace & binary discovery | MMT, `mc-hyper/tools/mmt-oracle.ts`, `mc-client-hyper/tools/hyper/oracle.ts` |
| `bench/oracle/blood-compat.ts` | **Primary Blood cross-pack compatibility oracle** (`--all-known`, `--packs`, `--with-java`, `--hotspot-trace`): static JAR/mixin/AW/AT/CP boundary scan + live `blood-jvm` & `blood-client-runtime` probes vs Java + ranked gap matrix & disjoint parallel batches | `mc-hyper` (Blood server), `mc-client-hyper` (Blood client) |
| `bench/oracle/blood-replay.ts` | **Primary Blood transcript replay**: replays verified MMT `compiled-proof` transcripts (`calls.tsv`, `replay.json`, `classes/`) directly on `blood-jvm` with negative controls | `mc-hyper` (Blood server), `mc-client-hyper` (Blood client) |
| `bench/oracle/check.ts` | Unified oracle gate (`--offline`, `--blood`, legacy Rust/Horizon default) | CI / `door` / all 3 repos |
| `bench/oracle/compiled-proof.ts`, `api-demand.ts`, `api-parity.ts`, `api-path.ts`, `api-bench.ts`, `enum-proof.ts`, `registry-proof.ts`, `registry-calls.ts`, `configuration-proof.ts`, `menu-proof.ts`, `stock-reopen.ts`, `neoforge-*.ts`, `channel-proof.ts`, `frozen-proof.ts`, `play-codecs.ts`, `oracle-diff.ts`, `compare.ts`, `verify-inputs.ts`, `layer-check.ts` | Stock Java reference capture, contract verification, ordered packet/event comparison, and legacy Rust/Horizon replays | Shared across all 3 repos |
| `tools/packcheck/`, `tools/mixincheck/`, `tools/datacheck/`, `tools/servercheck/`, `tools/plugincheck/`, `tools/perf/` | Real-game pack repair, mixin audit, data validation, Paper/Spigot bot checks, and lag profiling | MMT CLI + desktop app |

## 2. `mc-hyper` Inventory (`../mc-hyper`)

### A. Already Thin Entrypoints to MMT (Keep as-is)

- `tools/mmt-oracle.ts` (17 lines) — delegates straight to `MMT_ROOT/bench/oracle/run.ts`.
- `tools/api-demand.ts`, `tools/api-parity.ts`, `tools/api-path.ts`, `tools/api-bench.ts`, `tools/compiled-proof.ts`, `tools/channel-proof.ts`, `tools/configuration-proof.ts`, `tools/frozen-proof.ts`, `tools/menu-proof.ts`, `tools/neoforge-reference.ts`, `tools/neoforge-replay.ts`, `tools/neoforge-wire.ts`, `tools/play-codecs.ts`, `tools/registry-calls.ts`, `tools/registry-proof.ts`, `tools/stock-reopen.ts` (2–6 lines each) — all thin shims calling `mmt-oracle.ts`.

### B. Duplicates to Thin / Consolidate into MMT

| Script in `mc-hyper` | What it duplicates | Replacement in MMT | Action |
| --- | --- | --- | --- |
| `tools/pack-matrix.ts` (410 L) | Multi-pack discovery, loader/MC detection, mixin counts, matrix table (wraps stopped Rust `mchyper-mmt` `pack_doctor`) | `mmt dev oracle blood-compat --all-known` / `--scan-root` | Replace with thin 3-line wrapper calling `oracle("blood-compat")` once Rust `pack_doctor` is retired |
| `tools/pack-gaps.ts` (47 L) | Whole-pack Pareto API/boundary gap census (wraps stopped Rust `mchyper-server --gap-census`) | `mmt dev oracle blood-compat --packs <dir>` | Replace with thin wrapper to `blood-compat` |
| `tools/mixins.ts` (107 L) | ZIP + Jar-in-Jar + `*.mixins.json` + `@Mixin` target + AT/coremod census | `mmt dev oracle blood-compat` (static scan) & `mmt mixin-check` | Thin to `blood-compat` or fold `--grep` target detail into MMT's mixin audit |
| `tools/runtime-inventory.ts` (94 L) | Whole-classpath JAR/jmod/pack inventory + `ACC_NATIVE` leaf scan (wraps stopped Rust `mchyper-server --runtime-inventory`) | `mmt dev oracle blood-compat` + `blood-client-runtime census` | Retire Rust wrapper; route Blood inventory through `blood-compat` |
| `tools/reference-coverage.ts` (194 L) | Wraps Rust `--gap-census` + `--runtime-inventory` + Rust shim link audit (`crates/mchyper-jvmrt/src`) | `mmt dev oracle blood-compat --json` + Blood `derived-audit` | Archive alongside stopped `crates/` when Rust server is removed |
| `tools/neoforge-discovery.ts` (70 L) | Compares Rust NeoForge pack selection vs stock server launch | `mmt dev oracle blood-compat --with-java` | Retire alongside stopped Rust crates |
| `tools/pack-blockers.ts` (403 L), `tools/pack-stops.ts` (57 L), `tools/pack-reuse.ts` (47 L), `tools/pack-wave.ts` (76 L), `tools/pack-scope.py` (156 L), `tools/constructor-*.ts` | Legacy Rust `mchyper-jvmrt` constructor probe orchestration | `mmt dev oracle blood-compat` + `blood-jvm run-pack` | Keep archived only for Rust reference; do not extend for Blood |
| `tools/parity-diff.ts` (459 L) & `tools/oracle.ts` (300 L) | First-divergence trace diff (`mchyper-trace-v1`) & sealed physics parity course | `mmt dev oracle compare` (packet/event) + shared trace schema in `bench/oracle/evidence.ts` | Candidate for Phase 2 consolidation into `bench/oracle/` if Blood client + server share `mchyper-trace-v1` |

### C. Genuine Server-Runtime Scripts (Stay in `mc-hyper`)

- `blood-server/test_phase*_live.ts`, `blood-server/test_multiplayer_live.ts`, `blood-server/test_world_persistence_live.ts`, `blood-server/bench_*.ts`, `blood-worldgen/bench_vs_mojang.ts`, `tools/client-probe.ts` — live Blood server TCP/RCON/worldgen tests & benchmarks owned by `mc-hyper`.
- `blood-jvm/pack.blood` — runtime lazy classpath loader & composite-hash mixin weaver compiled inside `blood-jvm` (invoked *by* MMT `blood-compat`).

## 3. `mc-client-hyper` Inventory (`../mc-client-hyper`)

### A. Already Thin Entrypoints to MMT (Keep as-is)

- `tools/hyper/oracle.ts` (16 lines) — delegates straight to `MMT_ROOT/bench/oracle/run.ts`.
- `tools/hyper/oracle-diff.ts` (3 lines) — delegates to `oracle("oracle-diff")`.
- `tools/hyper/dispatch-proof.ts` (3 lines) — delegates to `oracle("dispatch-proof")`.

### B. Duplicates to Thin / Consolidate into MMT

| Script in `mc-client-hyper` | What it duplicates | Replacement in MMT | Action |
| --- | --- | --- | --- |
| `tools/hyper/jar-census.ts` (452 L) | Fast ZIP + JVMS §4 constant-pool scan ranking missing client API families across a modpack's `mods/` | `mmt dev oracle blood-compat --target client` | Replace with thin 3-line wrapper calling `oracle("blood-compat", "--target", "client")` |
| `tools/hyper/emit-tier-one.ts` (42 L), `tools/hyper/pack-bake-bucket.ts` (142 L), `tools/hyper/check_baked_pack.py` (72 L) | Legacy Horizon Rust `horizon-mod-package` tier-0/1/2 golden bake checks | `mmt dev oracle blood-compat` / `oracle-diff` | Retire with stopped Horizon Rust crates |
| `tools/hyper/fabric_reference.py` (58 L), `tools/hyper/boot_inputs.py` (65 L), `tools/hyper/resource_overlap.py` (32 L), `tools/hyper/stock_inventory.py` (33 L) | Legacy Horizon Fabric/inventory reference helpers duplicating MMT's `packcheck` / `registry-calls` / `api-parity` | `mmt dev oracle registry-calls` / `api-parity` / `blood-compat` | Retire or delegate to MMT |
| `tools/hyper/sync-dispatch.ts` (103 L), `tools/hyper/host-contract.ts` (43 L), `tools/hyper/mmt-scoop.ts` (18 L) | Legacy Rust `third_party/mchyper` + Cargo `mmt-layer` sync/inspection | Blood shared package dependency (`blood-jvm` / `blood-mixin` / `blood-mod-aot`) + `mmt dev oracle check --blood` | Keep only while legacy `check` remains; remove once Horizon Rust crates are archived |
| `blood-client-runtime/census.blood` vs `mc-hyper/blood-jvm/pack.blood` & `classfile.blood` | Duplicate pure-Blood ZIP, JVMS §4 classfile parser, and pack discovery inside both Blood repos | **Shared Blood core package** (`blood-jvm` / `blood-classfile` shared by both `mc-hyper` and `mc-client-hyper`), orchestrated from MMT `blood-compat` | Next Blood architecture slice: unify `classfile.blood` + `jar_zip.blood` + `discovery.blood` into one shared Blood package consumed by both repos |

### C. Genuine Client-Runtime Scripts (Stay in `mc-client-hyper`)

- Frozen legacy 1.21.1 prototype `blood-client/` visual/render harnesses, `tools/shader_scenes/`, `tools/hyper/windows_play.py`, `tools/hyper/prove-client.ts`, `tools/test_*_parity.py` (client-specific checks; active client runtime work lives in `blood-client-runtime/`).

## 4. Recommended Thinning Sequence (Non-Breaking)

1. **Now (landed in MMT):** Both `mc-hyper` and `mc-client-hyper` can immediately run `bun tools/mmt-oracle.ts blood-compat --all-known` (or `bun tools/hyper/oracle.ts blood-compat --all-known`) and `blood-replay <RUN>` with zero sibling changes.
2. **Next PR in `mc-hyper`:** Add `tools/blood-compat.ts` and `tools/blood-replay.ts` as 2-line wrappers to `mmt-oracle.ts`, and replace `tools/pack-matrix.ts` / `tools/pack-gaps.ts` callers with `blood-compat`.
3. **Next PR in `mc-client-hyper`:** Add `tools/hyper/blood-compat.ts` as a 2-line wrapper to `oracle.ts`, retire `tools/hyper/jar-census.ts` in favor of `blood-compat --target client`, and point `blood-client-runtime` at the shared Blood JVM/classfile core.
