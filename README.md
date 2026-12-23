<p align="center"><img src="docs/logo.svg" width="64" height="64" alt=""></p>

<h1 align="center">Minecraft Modding Tools</h1>

Minecraft Modding Tools (MMT) helps authors port mods, switch loaders and test what actually happens in game. Pack maintainers can diagnose a broken installation, check a proposed repair and find what makes a pack slow.

MMT also serves as the shared Minecraft knowledge base, mod-loader tooling hub, and Java-vs-Blood reference oracle for [MC Hyper & MC Client Hyper](#mmt-in-mc-hyper). A change in how Minecraft or a mod loader registers blocks, parses metadata, or transforms mixins affects porting, the Blood server (`mc-hyper`), and the Blood client (`mc-client-hyper`). Recording and verifying it once in MMT keeps all three aligned.

<p align="center">
  <a href="https://github.com/Noisemaker111/minecraft-modding-tools/releases/latest/download/mmt-desktop.exe"><img alt="Download for Windows" src="https://img.shields.io/badge/Download_for_Windows-.exe-5d9c3f?style=for-the-badge"></a>
  <a href="https://github.com/Noisemaker111/minecraft-modding-tools/releases/latest/download/mmt-desktop-linux"><img alt="Download for Linux" src="https://img.shields.io/badge/Download_for_Linux-binary-3a6ea5?style=for-the-badge"></a>
  <a href="https://github.com/Noisemaker111/minecraft-modding-tools/releases/latest"><img alt="All Releases" src="https://img.shields.io/github/v/release/Noisemaker111/minecraft-modding-tools?include_prereleases&style=for-the-badge&label=all+files"></a>
</p>

<p align="center">
  <a href="https://noisemaker111.github.io/minecraft-modding-tools/">Website &amp; Roadmap</a> ·
  <a href="https://noisemaker111.github.io/minecraft-modding-tools/#porting">Porting Map</a> ·
  <a href="SCOPE.md">What Works Where</a> ·
  <a href="https://github.com/Noisemaker111/minecraft-modding-tools/issues">Issues</a>
</p>

## Download

- **Windows:** Download **[`mmt-desktop.exe`](https://github.com/Noisemaker111/minecraft-modding-tools/releases/latest/download/mmt-desktop.exe)** and double-click it. No ZIP to extract and no Java install needed (it downloads a verified Java runtime once if your PC doesn't have one).
- **Linux:** Download **[`mmt-desktop-linux`](https://github.com/Noisemaker111/minecraft-modding-tools/releases/latest/download/mmt-desktop-linux)**, mark it executable (`chmod +x mmt-desktop-linux`), and run it (requires Java 17+).
- **Command line / macOS:** Grab `mmt-portable.zip` or `mmt.jar` from the [latest release](https://github.com/Noisemaker111/minecraft-modding-tools/releases/latest).

Everything runs locally on your machine with no AI or cloud calls, using official Mojang, Fabric, and NeoForge data plus checked rules.

## What works where

| Feature | Fabric | NeoForge | Forge | Quilt | Paper |
|---|---|---|---|---|---|
| **Port `.jar`** (no source) | 1.14.4 – 26.3 | 1.20.5 – 26.3 | — | — | — |
| **Port source folder** | 1.14.4 – 26.3 | 1.14.4 – 26.3 | — | — | Lists edits |
| **Switch loader** (source) | ↔ NeoForge | ↔ Fabric | — | — | — |
| **Fix modpacks** | All versions | All versions | All versions | All versions | — |
| **Test in real game** | Client & server | Client & server | Loads only | — | 1.8+ bot server |
| **Build & logic tests** | Yes | Yes | Yes | Via Fabric | Yes |
| **Find what causes lag** | Yes | Yes | Planned | — | — |
| **Name a known fix for it** | 14 patterns | 14 patterns | — | — | — |
| **Fix lag automatically** | Planned | Planned | — | — | — |

## What you can do today

Open the desktop app and drop a mod's `.jar`, a mod's source folder, or a modpack onto the window:

- **Port a mod to another Minecraft version** — Drop a compiled `.jar` (Fabric 1.14.4+ or NeoForge 1.20.5+) or open a source folder, pick the version you want, and get a ported mod back. Source ports can be previewed and undone.
- **Switch a mod's loader (Fabric ↔ NeoForge)** — Open a Fabric or NeoForge source folder to convert it to the other loader on the same Minecraft version, with one-click undo.
- **Fix a broken modpack** — Drop a CurseForge `.zip`, Modrinth `.mrpack`, or launcher instance folder (CurseForge, Prism, MultiMC, vanilla). Runs the pack on its real Forge, NeoForge, Fabric, or Quilt server, flags which mod caused the crash or conflict, and applies proven fixes (with undo).
- **Test a mod or Paper plugin in the real game** — Open a mod or Paper plugin source folder to run unit tests, mixin/data checks, and real-game checks (hidden and muted) without opening Minecraft yourself.
- **Find what makes a mod lag** — Start Minecraft normally, attach to it from the **Measure** tab, and see which mod and which feature is slow: FPS, frame-time spikes, per-mod CPU/memory cost, and hot classes. When the slowness matches one that was fixed in another mod, the report names that fix and the gain it measured.

### Where the lag work is going

Point mmt at a mod and, almost at once, get three things:

1. **What is causing the lag** — which mod, which feature, which method, and what it costs each tick or frame. *Works today, as a 35-second capture and a report.*
2. **How to make it faster** — the fix that already worked on the same kind of slowness elsewhere. *Started: 14 known fixes, from speedups proven on 4 mods.*
3. **The fix made for you** — mmt changes the mod itself and keeps the change only when the real game shows the same behaviour and a real speedup. *Not built yet; today `mmt perf-optimize` proves a change you wrote.*

Roadmap goal 5 in [`ROADMAP.md`](https://github.com/Noisemaker111/minecraft-modding-tools/blob/generated/ROADMAP.md) has the steps and finish lines.

## Using the command line

Every feature in the app is backed by the `mmt` command line (in `mmt-portable.zip` or `java -jar mmt.jar`; use `mmt.cmd` on Windows):

```sh
mmt port --jar my-mod-1.21.1.jar --to 1.21.2          # port a compiled .jar (Fabric or NeoForge)
mmt port --root my-mod --from 1.21.5 --to 1.21.6 --fix # port a source folder (undo with --undo)
mmt convert --root my-mod --to neoforge                # switch Fabric <-> NeoForge (source)
mmt start-check --pack mods-folder --minecraft 1.21.2 --loader fabric  # will these jars start? no world or window opened
mmt pack-check --pack my-pack.mrpack --fix             # check and repair a modpack
mmt ui-check --root my-mod                             # test a mod in a hidden, muted client
mmt perf                                               # which mod and feature is slow in a running game
```

Run `mmt help` for every command and `mmt help <command>` for options.

## Current limits

- **Compiled `.jar` porting** supports Fabric (1.14.4+) and NeoForge (1.20.5+). Switching loaders (`convert`) takes source folders only. Forge, Quilt, and Paper plugins are not ported or converted yet.
- **Anything that can't be updated automatically is listed clearly** instead of guessed.
- **Operating systems:** Game checks are proven on Windows and partly on Linux; macOS game checks are not verified yet.

## MMT in MC Hyper

MC Hyper (`mc-hyper`, pure-Blood server) and MC Client Hyper (`mc-client-hyper`, pure-Blood client) share ONE pure-Blood JVM / Mixin / AOT runtime core to run unmodified Java Edition packs across Vanilla, NeoForge, Forge, Fabric, Quilt, and Paper/Spigot with zero JVM. **MMT (`modding-accelerator`) is the single shared hub for Minecraft version/loader knowledge, mod-loader tooling, pack/plugin checks, and Java-vs-Blood reference oracles serving both projects** — sibling repos keep only tiny entrypoints pointing here instead of duplicating scanners or oracles.

**What changed & what a pack needs?** MMT owns the versioned game data, loader rules (`knowledge/*.json`, `coverage/changes/`), pack discovery/repair (`pack-check`, `start-check`, `mixin-check`), and contract fingerprints (`crates/mmt-layer` for legacy reference consumers and `bench/oracle/evidence.ts` for Blood oracle receipts). Recording each game or loader rule once prevents drift between server and client.

**How does Blood compare to stock Java?** The [shared oracle suite](bench/oracle/README.md) runs real Java references and compares them directly against both Blood runtimes (`mc-hyper/blood-jvm` and `mc-client-hyper/blood-client-runtime`):

- **`mmt dev oracle blood-compat --all-known`** — Cross-pack compatibility oracle across Vanilla, NeoForge (ATM10), Forge, Fabric, Quilt, and Paper/Spigot. Reuses `knowledge/pack-loaders.json`, scans JARs/mixins/external boundaries, drives stock Java checks alongside `blood-jvm` and `blood-client-runtime`, and prints one ranked gap matrix plus disjoint parallelizable subsystem batches.
- **`mmt dev oracle blood-replay <COMPILED_RUN>`** — Replays the exact same Java reference compiled-proof transcript (`calls.tsv` + `replay.json` + verified `.class` digests) against `blood-jvm` with negative controls so Blood server and client share one oracle without writing per-repo harnesses.
- **`mmt dev oracle check --blood`** (and `--offline`) — Verifies MMT oracle unit tests, version contract hashes, Blood client native boundary checks, and cross-pack compatibility.

Legacy Rust server (`mc-hyper/crates/`) and Horizon fork (`mc-client-hyper/crates/`) replay paths (`compiled-proof`, `dispatch-proof`, `oracle-diff`, `registry-proof`) remain preserved in `bench/oracle/` for reference comparisons. The porting support table above describes MMT's porting/pack tools; live Blood gameplay compatibility is tracked by `blood-compat` and each runtime's scoreboard.

From a source checkout, run `./mmt dev oracle --help` (or `mmt.cmd dev oracle --help` on Windows). See [bench/oracle/README.md](bench/oracle/README.md) for Blood + Java oracle workflows and [bench/oracle/DEDUPLICATION_MAP.md](bench/oracle/DEDUPLICATION_MAP.md) for the cross-repo tooling consolidation map.

## More

- [Scope](SCOPE.md) covers verified versions and limits.
- [Roadmap](https://github.com/Noisemaker111/minecraft-modding-tools/blob/generated/ROADMAP.md) describes upcoming work.
- [Contributing](CONTRIBUTING.md) and [architecture](ARCHITECTURE.md) explain the build and where to add a rule.
- [Porting proof](bench/README.md#porting-loop) walks through a blocker, pinned comparisons and startup receipts.
- [Known issues](KNOWN_ISSUES.md) covers common setup traps.
