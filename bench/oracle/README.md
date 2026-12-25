# Shared Minecraft Oracle & Blood Tooling Hub

MMT (`minecraft-modding-tools`) is the **single shared home** for Minecraft version/loader knowledge (`knowledge/*.json`), mod-loader tooling, pack/plugin checks, Java reference generation, ordered comparisons, and cross-pack Blood compatibility oracles serving **both** `mc-hyper` (pure-Blood server) and `mc-client-hyper` (pure-Blood client). Both Blood products share one Blood JVM / Mixin / AOT core and own only runtime execution hooks, native window/socket/filesystem boundaries, and protected reference files.

Keep product commands (`mc-hyper/tools/mmt-oracle.ts`, `mc-client-hyper/tools/hyper/oracle.ts`) as tiny entrypoints delegating straight here. Never duplicate pack scanners, mixin censuses, or reference oracles inside sibling repos — see [DEDUPLICATION_MAP.md](DEDUPLICATION_MAP.md) for the exact cross-repo inventory.

## Blood-Era Oracle Workflows (Active Primary Stack)

Use a source checkout with Bun (`./mmt dev oracle ...` on Linux/macOS or `mmt.cmd dev oracle ...` on Windows). Set sibling checkouts via `MC_HYPER_ROOT` (default `../mc-hyper`) and `MC_CLIENT_HYPER_ROOT` (legacy alias `HORIZON_ROOT`, default `../mc-client-hyper`), and optional Blood binary paths via `MC_HYPER_BLOOD_JVM` and `MC_CLIENT_BLOOD_RUNTIME` (or `--server-bin` / `--client-bin`).

```sh
./mmt dev oracle check --offline                        # MMT oracle unit tests only (no sibling checkouts or JDK)
./mmt dev oracle check --blood                          # Unit tests + contract pins + Blood boundary + cross-pack compat
./mmt dev oracle blood-compat --all-known               # Real Java vs blood-jvm + blood-client-runtime across local packs
./mmt dev oracle blood-compat --all-known --hotspot-trace --trace-seconds 8 --out .runs/blood-compat.json
./mmt dev oracle blood-replay /abs/path/to/compiled-run # Replay an MMT Java compiled-proof transcript on blood-jvm
```

- **`blood-compat`** reuses MMT's `knowledge/pack-loaders.json` metadata rules and `evidence.ts` contract hashes, extracts exact implemented JVM/JDK/LWJGL/Loader symbols straight from `mc-hyper/blood-jvm/` and `mc-client-hyper/blood-client-runtime/` (`blood-symbols.ts`), scans packs (Vanilla, NeoForge/ATM10, Forge, Fabric, Quilt, Paper/Spigot) including nested Jar-in-Jar, mixin configs, access wideners/transformers, and exact JVMS §4 `Methodref` call surfaces. With `--hotspot-trace`, it also runs a brief read-only real-OpenJDK boot trace (`parity/BootTraceAgent.java` in a disposable `/tmp` scratch copy) to capture the exact ordered runtime-reachable JDK/reflection/NIO/LWJGL/loader methods hit during boot and diffs them directly against both Blood runtimes. Outputs:
  1. **Pack Compatibility & Blood Coverage Matrix** (`Pack | Loader | MC | JARs | Mixins | StaticCov | HotSpotTrace | BloodServer | BloodClient | FirstBlocker`)
  2. **Ranked Gap Matrix** (live Blood blockers -> missing HotSpot-traced boot methods -> top static missing methods ranked by packs & JARs impacted)
  3. **6–8 Parallelizable Subsystem Batches** (disjoint subsystem lanes mapped to owning Blood modules so workers can fix whole subsystems in parallel without colliding).
- **`blood-replay`** takes any MMT `compiled-proof` transcript directory (`calls.tsv`, `replay.json`, `classes/*.class`), verifies contract hashes and classfile digests, packs the exact verified `.class` files, replays static rows through `blood-jvm run-jar` (optionally with `--aot-cache`), and verifies negative controls (`wrong-return`, `wrong-exception`) fail closed.

## Native boundary census and divergence finder

Two commands for building the Blood runtimes a subsystem at a time. Both run from a source checkout with Bun, a JDK 24 or newer for the tools, and Blood; game files come from `~/.mmt` (downloaded from Mojang and hash-checked when missing). They are proven on Linux x86-64 only.

### `mmt gen-bindings`: what the client needs, and the LWJGL bindings

```sh
./mmt gen-bindings --version 1.21.1 --version 26.3     # census, generate, compile and compare with HotSpot
./mmt gen-bindings --pack /abs/pack --no-boot --no-verify   # add a modpack's platform calls, static only
```

It walks the bytecode of the client jar, its libraries and the JDK from `Main.main`, then boots that client hidden under Xvfb and records which of those boundary methods really ran and in what order. Each version gets `.runs/gen-bindings/VERSION/`: `report.md` (the boundary by subsystem: hit and not named in `blood-client-runtime` first, then everything reachable the run did not exercise), `census.json`, a Blood package with C thunks for every LWJGL binding read from LWJGL's own classes, and one adapter file for the runtime. Verification builds the package, resolves the symbols in the real libraries, compares a few STB, OpenAL, GLFW and GL calls with HotSpot and type-checks the adapter inside `blood-client-runtime` (`MC_CLIENT_HYPER_ROOT`).

What it does not show:

- The per-version adapter only type-checks. The runtime uses a different output: `--emit-runtime MC_CLIENT_HYPER/blood-client-runtime` writes the table of LWJGL's native methods for all given versions as `c/mmt_lwjgl.c` and `lwjgl_native.blood`, and `--check` fails when those checked-in files are stale.
- Only the listed smoke calls are executed. A version without GLFW (26.3 uses SDL3) gets no GL or window call checked.
- Array overloads and bindings that need a JNI environment are generated but not callable.
- "Not named in Blood" is a search of the runtime's sources, not a behaviour test.
- Call counts for JDK intrinsics stop once HotSpot compiles them. `--pack` is static and applies no loader transforms.

### `mmt diff-trace`: where Blood first differs from HotSpot

```sh
./mmt diff-trace --jar /abs/repro.jar --call a.b.Class.method                # client runtime, static no-argument method
./mmt diff-trace --runtime server --jar /abs/repro.jar --call a.b.Class.method
./mmt diff-trace --main net.minecraft.client.main.Main                        # client runtime only
```

It rewrites the game's and `--jar` classes to report each call's result, entry and caught exception, runs the same bytes on HotSpot and on Blood, and prints the first difference. When that is a call into a class that was not rewritten, it rewrites that class too and runs again (`--depth`, default 12); `--into` names classes or packages to include from the start. The runtime is built from the sibling checkout once per source change (`MC_CLIENT_BLOOD_RUNTIME` or `MC_HYPER_BLOOD_JVM` overrides it; its sources need the `java/lang/MmtTrace` hook). Exit 1 means a difference, 0 none, 2 an error; `.runs/diff-trace` keeps the traces and `divergence.txt`.

The client runtime gets the same JDK home as HotSpot (`probe --jdk`) and reads its `lib/modules`, so JDKs without `.jmod` files work. The first run of a target takes tens of seconds while it rewrites and records HotSpot; a repeat takes a few seconds. It traces the main thread only, does not report field reads directly, and on the server runtime needs `--call` and has no JDK class library behind it.

## Generating versioned bindings (Stock Java Reference)

Start with the exact owner, member and descriptor reached by independent callers. Read the selected class and check the actual producer of the value. The loader may transform the class or select a nested dependency. Record that choice, the side, ordered inputs and hashes. Only compare bytecode in the same namespace. A filename, package, field spelling or registry path alone cannot establish identity, side or behavior.

For a stable data family, bootstrap the pinned Java reference once and enumerate typed fields. Verify each against an independent lookup or factory. Preserve aliases, identities, exact paths and exceptions. A successful capture establishes Java reference truth only (it says nothing yet about Blood or legacy Rust replay). For executable behavior, prefer the original bytecode and exercise a changed input and a failing control.

For the named 1.21.1 game run `mmt.cmd dev oracle compiled-proof --stacks --capture-tables`. It prints a private output directory. [StockRegistries](parity/StockRegistries.java) scans top-level tag holders in the game tags package, checks static final tag fields against the real interning factory and emits owner, field, registry and location. Scope is vanilla tag keys. Membership depends on loaded data packs. NeoForge has separate providers and patches. [RegistryBootstrapCalls](parity/RegistryBootstrapCalls.java) runs in separate cold and bootstrapped JVMs. It records when the chat providers become available, the cause of cold block-entity access failure, and the command block type's field, holder identity and accepted block states after bootstrap.

Review the capture against the previous table. Investigate missing rows and changed identities before replacing the corresponding server data. For active Blood replay, pass the printed run directory to `mmt dev oracle blood-replay <COMPILED_RUN>`. For the legacy Rust/Horizon reference paths, run `mmt.cmd dev oracle compiled-proof --stacks` (the altered tag trace must fail) and replay the same receipt on the frozen Horizon fork after syncing its pin. Keep generated outputs private except for the reviewed versioned data consumed by the runtime.

The same capture enumerates typed block state properties after bootstrap. Each value must parse back, including enum constants whose Java identifiers differ from their serialized labels. The alias table follows object identity on fields declared by actual registered block classes and their superclasses. It excludes independent properties with similar names. The caller checks a filtered direction domain and the state left by an interrupted predicate.

The server patch comparison currently covers NeoForge 21.1.233 on 1.21.1. The server tool passes the ordered library manifest and declarations to `verifyServerPatch`. It checks the installation against pinned inputs and reproduces every patched class in a private directory. For another version, obtain the original installer and exact side-specific dependencies, check the profile and processor inputs, reproduce the class set and compare independent callers before adding a contract. Keep unsupported versions explicit.

## Run a comparison

Use a source checkout with Bun. Run `./mmt dev oracle --help` on Linux or `mmt.cmd dev oracle --help` on Windows. The offline suite needs only MMT. For live Blood or legacy Rust/Horizon checks, put sibling checkouts beside MMT under `mc-hyper` and `mc-client-hyper`, or set `MC_HYPER_ROOT` and `MC_CLIENT_HYPER_ROOT` (legacy alias `HORIZON_ROOT`). From a product checkout, set `MMT_ROOT` if the sibling is not named `modding-accelerator`. Java comparisons require JDK 25 (or `MCHYPER_JDK` for pinned JDK 21 jmods); legacy Rust comparisons also require Cargo.

```sh
./mmt dev oracle check --offline
./mmt dev oracle check --blood
./mmt dev oracle blood-compat --all-known
./mmt dev oracle blood-replay /absolute/path/to/compiled-run
./mmt dev oracle compare /absolute/path/to/stock.json /absolute/path/to/candidate.json
```

`check --blood` runs MMT's oracle unit suite, pins the versioned MMT contracts, runs `blood-client-runtime verify-boundary` when available, and runs `blood-compat --all-known`. Legacy `check` (no flags) remains available to verify the archived Rust/Horizon `mmt-layer` Cargo lock pins, `compiled-proof`, `dispatch-proof`, and `layer-check`. Use trusted inputs and disposable copies only.

From MC Hyper use `bun tools/mmt-oracle.ts COMMAND`. From MC Client Hyper use `bun tools/hyper/oracle.ts COMMAND`. Existing script names also work. Commands from MMT should use absolute input paths. Keep game files and run outputs outside Git.

| Goal | Commands | Details |
| --- | --- | --- |
| Find every native and LWJGL call a client needs | `mmt gen-bindings` | [Census and generated bindings](#native-boundary-census-and-divergence-finder) |
| Find where Blood first differs from Java | `mmt diff-trace` | [Divergence finder](#native-boundary-census-and-divergence-finder) |
| Cross-pack Blood vs Java compatibility & parallel batches | `blood-compat --all-known`, `blood-compat --packs ...` | Scans Vanilla/NeoForge/Forge/Fabric/Quilt/Paper packs, drives `blood-jvm` + `blood-client-runtime` vs Java, prints ranked gap matrix & disjoint batches |
| Replay Java compiled transcripts on Blood JVM | `blood-replay COMPILED_RUN [--aot-cache DIR]` | Replays `calls.tsv` + verified `.class` hashes on `blood-jvm` with negative controls |
| Run Blood-era or offline oracle check | `check --blood`, `check --offline` | Unit suite, contract pins, Blood boundary & cross-pack check |
| Rank compiled calls and find a path | `api-demand`, `api-path`, `api-bench` | [Shared API workflow](api-parity.md) |
| Compare original Java and legacy Rust/Horizon behavior | `api-parity`, `compiled-proof`, `dispatch-proof`, `registry-calls` | [Registration and inventory](api-parity.md) |
| Exercise stock configuration, crafting and restart | `registry-proof`, `configuration-proof`, `menu-proof`, `stock-reopen` | [Live login and recovery](vanilla-join.md) |
| Check NeoForge channel negotiation and messages | `neoforge-reference`, `neoforge-wire`, `neoforge-replay`, `channel-proof`, `frozen-proof`, `play-codecs` | [Protocol and controls](neoforge-live.md) |
| Compare frozen client golden capabilities | `oracle-diff --all --json` | Registry, model, channel and shim membership. A channel list does not establish packet order or effects. |
| Validate recorded inputs | `verify-inputs RECEIPT.json` | Validate the three 1.21.1 knowledge files against this checkout. |
| Check mod state on Java | `mmt fingerprint`, `mmt fingerprint-diff`, `mmt pack-check --fingerprint` | [World checkpoints and restart](../../FINGERPRINT.md) |
| Reproduce an optimization experiment | `mmt perf`, `mmt perf-optimize` | [Measurement rules](../../PERFORMANCE.md) |
| Cross-repo script deduplication plan | [DEDUPLICATION_MAP.md](DEDUPLICATION_MAP.md) | Maps every oracle/scanner across `modding-accelerator`, `mc-hyper`, and `mc-client-hyper` |

## Evidence and failures

`registry-proof` runs the locked products against a generated stock report and rejects an incorrect item ID. `registry-proof --local-layer` asks Cargo to use this checkout's library for the two probes. The receipt names the mode. This option checks local changes before publication and leaves the product manifests and locks unchanged. Ordinary builds use their pinned revisions. Do not compare a local probe to a locked probe as if both ran the same code.

Compiled transcripts also pin the replay class files. New transcript and registry receipts carry hashes for the registry, crafting remainders and NeoForge channel definitions. Fabric recordings preserve the existing byte-digest array and add `registry-contracts.json`. Re-record stale inputs instead of editing the reference. Legacy runs retain the checks available when they were captured and report missing pins. JVM launch recipes describe process startup. They cannot reproduce gameplay actions.

`menu-proof API_RUN` sends the same clicks to stock and a disposable Rust server. In the printed run folder each item has a stock session, Rust session and raw Rust packet pairs. The stock capture retains the original packet pairs and reported inventory. Run `compare ITEM.stock.json ITEM.rust.json` without starting Minecraft. Sessions use [the event format](evidence.ts). Inputs and protocol must match. Each event has a step, phase, direction, packet kind, nonempty hexadecimal bytes and optional decoded fields. The comparison stops on the first difference, preserves duplicates and requires final observations. Inventory responses separate the window and relative revision from the exact bytes of the slots and cursor. The final slots are a packet observation. Use the independent stock reopening workflow to check persistence.

In `fingerprint-diff`, arrays under `packets` or `events` keep their sequence and multiplicity. Other string lists such as tag membership retain set semantics. Never sort a session to make two runs agree. Use `play-codecs` to distinguish bytes from values. Java must read the entire reply and agree on all fields. The report lists accepted byte differences explicitly.

## Extending the suite

Put a shared reference or scenario in this directory. Register its command in [run.ts](run.ts), cover it with a Bun test here and add a negative control that fails for the intended reason. The normal MMT test runner discovers these files. Keep private game data, generated jars, player identifiers, credentials and saves out of fixtures. Prefer one captured reference for both engines. Keep engine-specific fuzzers and native probes with their source dependencies. For a gameplay claim, verify the live connection made progress without manually draining replies and reopen a disposable save through stock. Measure speed only for equivalent work.

### Platform callers

The server's `bun tools/platform-proof.ts CONSTRUCTOR_RUN` reads the Java sources here from `MMT_ROOT` and runs both sides against the same pinned inputs. `HeapShortCalls` compares annotation parsing and signed reads with and without the annotation classes. `ChannelCalls` exercises an isolated temporary filesystem and map iteration. `PinnedCalls` uses two installed configuration writers. `IdCalls` checks the mapped game's codec callbacks and numeric index lookups. Run `bun test ./bench/oracle/runtime.test.ts` for the JDK-only controls. Use `MCHYPER_JDK` to select the JDK. All game archives and generated class files stay outside the source tree.

### Compare a loader-extended enum

Run `mmt dev oracle enum-proof CONSTRUCTOR_RUN PATCHED_GAME_JAR INTERNAL_NAME ARCHIVE_ID...` with absolute input paths. For the 1.21.1 constructor index used on December 19 the selected class was `net/minecraft/world/item/Rarity` and the two provider rows were 106 and 133. Row numbers apply only to that input manifest. Use the NeoForge 21.1.268 patched client jar from the matching installation. The command checks the pinned jar, game, libraries and provider contents, then uses the installed loader's enum transformer and the providers' original descriptor and JSON files. The metadata adapter supplies the mod ID. It fails on unexpected metadata requests.

The command runs separate Java processes before and after the transformation, checks the negative lookup and verifies order, lookup identity, ordinals and serialized names. The enum must have a public `getSerializedName()` method. The receipt and class are private test inputs in the printed run directory. Pass that directory to the server replay with `--execute-enums --enum-proof DIRECTORY --compare CONSTRUCTOR_RUN`. The server first verifies the transformed values in a fresh loader, then starts every constructor independently. This comparison covers only the selected providers and one enum. It does not exercise all loader transformations or pack installation.

`IdCalls` also exercises a mutable map entry, Guava's immutable map and list, and JDK integer ranges. The range controls check signed iteration order after splitting, exhaustion, stream reuse, an empty range and the size of the full integer domain without materializing it. The same fixture verifies that boxing reuses Java's boolean constants and that a component preserves style identity, inherited color and explicit false flags after applying a second style. A rejected null style must leave the prior style in place.

### Separate service discovery from method-handle lookup

Set `MCHYPER_CONSTRUCTOR_RUN` to an absolute constructor receipt directory and `MCHYPER_JDK` to the matching JDK. Run `bun test ./bench/oracle/runtime.test.ts` here from the MMT root. The optional service test verifies the Log4j API jar against the receipt. Six fresh JVMs compare direct JDK loading with the original library's service factory for a working provider, a throwing constructor and a removed provider. The expected outputs are 73, 91 and 0 on both paths. A successful load must be lazy and reuse the constructed instance. A missing provider must yield a real empty service loader. An arbitrary empty iterable fails the test.

This test establishes the Java behavior. In the Rust constructor probe, tracing `MethodHandleNatives.resolve` led through `Lookup.findStatic` for `ServiceLoader.load(Class, ClassLoader)`. The library then needs the lambda factory, both captured arguments and the privileged action. A successful direct service lookup alone cannot establish that behavior.
