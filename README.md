<p align="center"><img src="docs/logo.svg" width="64" height="64" alt=""></p>

<h1 align="center">Minecraft Modding Tools</h1>

Minecraft Modding Tools (MMT) helps authors port mods, switch loaders and test what actually happens in game. Pack maintainers can diagnose a broken installation, check a proposed repair and find what makes a pack slow.

MMT is also the home of the mod-loader tooling for [MC Hyper](#mmt-in-mc-hyper), both of its doors.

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

## This repository and its siblings

This is **Minecraft Modding Tools**, [Noisemaker111/minecraft-modding-tools](https://github.com/Noisemaker111/minecraft-modding-tools). Some local checkouts still use the folder name `modding-accelerator`. A repository of that old name on GitHub leads to an archived private backup: do not use it.

| Repository | What it is | Can you use it? |
| --- | --- | --- |
| **minecraft-modding-tools** (this one, `main`) | Desktop app and `mmt` command line for mod authors and pack owners | Yes: the downloads below |
| [mc-client-hyper](https://github.com/Noisemaker111/mc-client-hyper) | MC Hyper's pure-Blood client; it belongs in the MC Hyper repo | No verified score yet |
| [mc-hyper](https://github.com/Noisemaker111/mc-hyper) | MC Hyper: the drop-in and the Blood server | No verified score yet |

What this tool's own checks show is in **[SCOPE.md](SCOPE.md)**: what works for a user (passed in a real game), what only loads, and what is not built. No locked scorer covers it.

## Download

- **Windows:** Download **[`mmt-desktop.exe`](https://github.com/Noisemaker111/minecraft-modding-tools/releases/latest/download/mmt-desktop.exe)** and double-click it. No ZIP to extract and no Java install needed (it downloads a verified Java runtime once if your PC doesn't have one).
- **Linux:** Download **[`mmt-desktop-linux`](https://github.com/Noisemaker111/minecraft-modding-tools/releases/latest/download/mmt-desktop-linux)**, mark it executable (`chmod +x mmt-desktop-linux`), and run it (requires Java 17+).
- **Command line / macOS:** Grab `mmt-portable.zip` or `mmt.jar` from the [latest release](https://github.com/Noisemaker111/minecraft-modding-tools/releases/latest).

Everything runs locally on your machine with no AI or cloud calls, using official Mojang, Fabric, and NeoForge data plus checked rules.

## What works where

| Feature | Fabric | NeoForge | Forge | Quilt | Paper |
|---|---|---|---|---|---|
| **Port `.jar`** (no source) | 1.14.4 – 26.4.1 | 1.20.5 – 26.4.1 | — | — | — |
| **Port source folder** | 1.14.4 – 26.3 | 1.14.4 – 26.3 | — | — | Lists edits |
| **Switch loader** (source) | ↔ NeoForge | ↔ Fabric | — | — | — |
| **Fix modpacks** | All versions | All versions | All versions | All versions | — |
| **Test in real game** | Client & server | Client & server | Loads only | — | 1.8+ bot server |
| **Build & logic tests** | Yes | Yes | Yes | Via Fabric | Yes |
| **Find what causes lag** | Yes | Yes | Planned | — | — |
| **Name a known fix for it** | 14 patterns | 14 patterns | — | — | — |
| **Fix lag automatically** | Planned | Planned | — | — | — |

**Minecraft 26.4.1 (compiled jars):** 22 popular 26.3 mods were moved with `port --jar` and started in the real game. On a client, 16 of 22 start on Fabric and 14 of 19 on NeoForge; on a server, 14 of 16 and 17 of 19. 15 of the 41 jars have nothing left unlinked; the port lists what is left in the others. It also carries what 26.4 changed for most GUI and content mods: screens and widgets that still draw with the mouse position as arguments, `@WrapOperation` and `@Redirect` hooks on those calls, renamed parameters mixins ask for, mixins and `@WrapMethod`s into code that moved into a lambda, `@Invoker`s of the inventory methods 26.4 replaced, renderer, menu-screen and debug-entry registration, GUI elements a mod draws itself (their pipeline is handed over as the type 26.4 asks for), config-screen buttons (26.4 split `CycleButton` in two) reads of the hovered inventory slot, mod container slots (26.4 asks each new slot which section it is in; it gets what the game gives its own), custom textures (26.4 replaced texture objects with providers), sound and other constants it removed but still registers, key events, and command arguments (26.4 refuses brigadier's own; each becomes the game's own with the same limits, and a mod's own command suggestions, which the server now makes when asked). A command guarded by the mod's own `requires` test is carried too, and the test still gets the real command source; on a NeoForge server's console, which 26.4 gives no source, a test that needs one is skipped and the console is let through. What still stops the other mods is mostly code 26.4 rewrote (the renderer, textures, command parsing, fluids), which has no faithful automatic answer yet. A missing line in that list is a bug: run `mmt start-check` before trusting a port. Starting is not playing: no world or window was opened. Per-mod results are in [`coverage/sweeps/jar.json`](coverage/sweeps/jar.json). Source porting and loader switching have not been run on 26.4 yet.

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

- **Compiled `.jar` porting** supports Fabric (1.14.4+) and NeoForge (1.20.5+). It reads the release a mod was built for from the jar; a jar that only declares an open range needs `--from`. Switching loaders (`convert`) takes source folders only. Forge, Quilt, and Paper plugins are not ported or converted yet.
- **Anything that can't be updated automatically is listed clearly** instead of guessed.
- **Operating systems:** Game checks are proven on Windows and partly on Linux; macOS game checks are not verified yet.

## MMT in MC Hyper

MC Hyper's goals:

- **Drop-in speed.** Put one thing into any existing modpack, client or server, any loader, any version, and it runs much faster because of Blood. Nothing else changes for the player. This is one of Jon's core ideas.
- **A Blood server.** Any mod, plugin, loader and version, and any client version can join it.
- **A Blood client.** Looks exactly like real Minecraft and beats Java on real FPS.
- Minecraft Modding Tools is the home of the mod-loader tooling. Client and server live in one MC Hyper repo.

Mods are Java. There is one Blood engine, and mods reach it two ways, both built now:

- **Door one, the drop-in.** The pack keeps real Java, so every mod keeps working. The drop-in swaps Minecraft's heavy systems for the Blood engine.
- **Door two, no Java at all.** The pack's Java is converted to native code once at install, mixins are woven beforehand, and the result is linked onto the same engine.

**Score:** drop-in, server and client each have no verified score yet. None of them can run a modpack you could play.

MMT is the one place both sides get their Minecraft knowledge from, so a game or loader rule is recorded once:

- **What changed between versions, and what a pack needs:** the versioned game data and loader rules (`knowledge/*.json`, `coverage/changes/`) and the pack checks (`pack-check`, `start-check`, `mixin-check`).
- **Does Blood behave like Java?** The [oracle suite](bench/oracle/README.md) runs the same inputs through real Java and through the Blood runtimes and compares the results.
- **What is left to build, and where did it go wrong?** From a source checkout on Linux, `./mmt gen-bindings` lists every native and graphics or sound call a real client makes and generates the Blood bindings for them, and `./mmt diff-trace` names the first point where Blood behaves differently from Java ([how](bench/oracle/README.md#native-boundary-census-and-divergence-finder)).

From a source checkout, `./mmt dev oracle --help` (`mmt.cmd` on Windows) lists the checks. They need the MC Hyper checkouts beside this one. The porting table above is about MMT's own porting and pack tools, not about what Blood can run.

## More

- [Scope](SCOPE.md) covers verified versions and limits.
- [Roadmap](https://github.com/Noisemaker111/minecraft-modding-tools/blob/generated/ROADMAP.md) describes upcoming work.
- [Contributing](CONTRIBUTING.md) and [architecture](ARCHITECTURE.md) explain the build and where to add a rule.
- [Porting proof](bench/README.md#porting-loop) walks through a blocker, pinned comparisons and startup receipts.
- [Known issues](KNOWN_ISSUES.md) covers common setup traps.
