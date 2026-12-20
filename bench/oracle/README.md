# Shared Minecraft comparisons

MMT owns reference generation, input checks, scenarios, ordered comparisons and replay controls. MC Hyper and Horizon own the runtime hooks, socket transport, process lifecycle, desktop interaction and protected reference files. Keep the existing product commands as small entry points. Add shared checks and their documentation here.

## Generating versioned bindings

Start with the exact owner, member and descriptor reached by independent callers. Read the selected class and check the actual producer of the value. The loader may transform the class or select a nested dependency. Record that choice, the side, ordered inputs and hashes. Only compare bytecode in the same namespace. A filename, package, field spelling or registry path alone cannot establish identity, side or behavior.

For a stable data family, bootstrap the pinned Java reference once and enumerate typed fields. Verify each against an independent lookup or factory. Preserve aliases, identities, exact paths and exceptions. A successful capture says nothing yet about either Rust replay. For executable behavior, prefer the original bytecode and exercise a changed input and a failing control.

For the named 1.21.1 game run `mmt.cmd dev oracle compiled-proof --stacks --capture-tables`. It prints a private output directory. [StockRegistries](parity/StockRegistries.java) scans top-level tag holders in the game tags package, checks static final tag fields against the real interning factory and emits owner, field, registry and location. Scope is vanilla tag keys. Membership depends on loaded data packs. NeoForge has separate providers and patches. [RegistryBootstrapCalls](parity/RegistryBootstrapCalls.java) runs in separate cold and bootstrapped JVMs. It records when the chat providers become available, the cause of cold block-entity access failure, and the command block type's field, holder identity and accepted block states after bootstrap.

Review the capture against the previous table. Investigate missing rows and changed identities before replacing the corresponding server data. Run `mmt.cmd dev oracle compiled-proof --stacks` to compare the complete tables and the Java callers on both server execution paths. The altered tag trace must fail. Replay the same receipt on Horizon after syncing its pin. Keep generated outputs private except for the reviewed versioned data consumed by the runtime.

The same capture enumerates typed block state properties after bootstrap. Each value must parse back, including enum constants whose Java identifiers differ from their serialized labels. The alias table follows object identity on fields declared by actual registered block classes and their superclasses. It excludes independent properties with similar names. The caller checks a filtered direction domain and the state left by an interrupted predicate.

The server patch comparison currently covers NeoForge 21.1.233 on 1.21.1. The server tool passes the ordered library manifest and declarations to `verifyServerPatch`. It checks the installation against pinned inputs and reproduces every patched class in a private directory. For another version, obtain the original installer and exact side-specific dependencies, check the profile and processor inputs, reproduce the class set and compare independent callers before adding a contract. Keep unsupported versions explicit.

## Run a comparison

Use a source checkout with Bun. Run `./mmt dev oracle --help` on Linux or `mmt.cmd dev oracle --help` on Windows. The offline suite needs only MMT. For engine tests, put the server and Horizon fork beside this checkout under `mc-hyper` and `mc-client-hyper`, or set `MC_HYPER_ROOT` and `HORIZON_ROOT`. From a product checkout, set `MMT_ROOT` if the sibling is not named `modding-accelerator`. Choose the fork with the Horizon integration crates. Java comparisons require JDK 25, Cargo and the target's build prerequisites.

```sh
./mmt dev oracle check --offline
./mmt dev oracle check
./mmt dev oracle dispatch-proof /absolute/path/to/compiled-run
./mmt dev oracle compare /absolute/path/to/stock.json /absolute/path/to/rust.json
```

`check` checks the products' locked MMT dependency and the Horizon dispatch mirror, then runs the MMT layer tests. It generates one Java transcript, runs both server executors and passes that exact directory to Horizon. It checks wrong values, exceptions, state and missing providers. The registry probes use the local MMT library and verify that changing each contract on a disposable copy changes both runtime fingerprints. Restoring the files must restore the original result. Stock gameplay and pack compatibility require separate runs. Use trusted inputs only.

From MC Hyper use `bun tools/mmt-oracle.ts COMMAND`. From Horizon use `bun tools/hyper/oracle.ts COMMAND`. Existing script names also work. The detailed guides use paths relative to the server checkout. Commands from MMT should use absolute input paths. Keep game files and run outputs outside Git. Use disposable copies only.

| Goal | Commands | Details |
| --- | --- | --- |
| Rank compiled calls and find a path | `api-demand`, `api-path`, `api-bench` | [Shared API workflow](api-parity.md) |
| Compare original Java and Rust behavior | `api-parity`, `compiled-proof`, `dispatch-proof`, `registry-calls` | [Registration and inventory](api-parity.md) |
| Exercise stock configuration, crafting and restart | `registry-proof`, `configuration-proof`, `menu-proof`, `stock-reopen` | [Live login and recovery](vanilla-join.md) |
| Check NeoForge channel negotiation and messages | `neoforge-reference`, `neoforge-wire`, `neoforge-replay`, `channel-proof`, `frozen-proof`, `play-codecs` | [Protocol and controls](neoforge-live.md) |
| Compare Horizon capabilities | `oracle-diff --all --json` | Registry, model, channel and shim membership. A channel list does not establish packet order or effects. |
| Validate recorded inputs | `verify-inputs RECEIPT.json` | Validate the three 1.21.1 knowledge files against this checkout. |
| Check mod state on Java | `mmt fingerprint`, `mmt fingerprint-diff`, `mmt pack-check --fingerprint` | [World checkpoints and restart](../../FINGERPRINT.md) |
| Reproduce an optimization experiment | `mmt perf`, `mmt perf-optimize` | [Measurement rules](../../PERFORMANCE.md) |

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
