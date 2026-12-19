<p align="center"><img src="docs/logo.svg" width="64" height="64" alt=""></p>

<h1 align="center">Minecraft Modding Tools</h1>

Minecraft Modding Tools (MMT) helps authors port mods, switch loaders and test what actually happens in game. Pack maintainers can diagnose a broken installation, check a proposed repair and find what makes a pack slow.

MMT also supplies the Minecraft knowledge and Java reference tests used by [MC Hyper](#mmt-in-mc-hyper). A change in how Minecraft registers a block can break a port, the Rust server and the Horizon client. Recording the change once gives all three a way to check their behavior.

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

MC Hyper is working toward running existing Java Edition packs on a Rust server and a Rust client built on Horizon. MMT answers two questions for both projects.

**What changed?** The [shared Rust library](crates/mmt-layer/src/lib.rs) reads version changes, loader rules and versioned game data. Each product fingerprints its inputs. A mismatched fingerprint can explain why a client and server disagree before either one runs a mod.

**What should happen?** The [reference suite](bench/oracle/README.md) runs original Java code and records the results. The server's Rust interpreter, its native execution path and Horizon replay the same cases. For network scenarios, checks preserve packet order and repetitions. A wrong registry ID must make the comparison fail.

For example, a mod can register a switch with an inventory item. MMT can capture its registration and the messages stock Java sends. The server decides whether placement succeeds and saves the block. Horizon maps the server's IDs and draws the switch. Checking the saved world in stock is a separate test. The porting support table above describes MMT's tools. It does not predict which packs the two Rust runtimes can play.

From a source checkout, run `./mmt dev oracle --help` to see the available comparisons. With sibling `mc-hyper` and `mc-client-hyper` checkouts, use `./mmt dev oracle check` to test both products. On Windows use `mmt.cmd` in place of `./mmt`. The [setup guide](bench/oracle/README.md) lists the prerequisites, alternate paths and offline checks.

## More

- [Scope](SCOPE.md) covers verified versions and limits.
- [Roadmap](https://github.com/Noisemaker111/minecraft-modding-tools/blob/generated/ROADMAP.md) describes upcoming work.
- [Contributing](CONTRIBUTING.md) and [architecture](ARCHITECTURE.md) explain the build and where to add a rule.
- [Porting proof](bench/README.md#porting-loop) walks through a blocker, pinned comparisons and startup receipts.
- [Known issues](KNOWN_ISSUES.md) covers common setup traps.
