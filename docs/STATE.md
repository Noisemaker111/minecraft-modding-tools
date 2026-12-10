# Project state

Keep current work and decisions here. Link evidence and remove items when they land or are acknowledged.

## Active (6 parallel disjoint tracks)

- **Speed Redesign Round 2B (Neon)** ([Speed Redesign Round 2B](t3-thread://v2/571f4cf9-2c09-4137-a581-56cf432fe6dd/thread:delegated-task:command%3Amcp%3Ac26dff3a-474e-461b-8ab3-8ec3cce17c5f%3Adelegate-task%3Ammt-speed-r2b-neon), local worktree, Gemini 4 Neon high): finishes Exp 11 from `.runs/exp11-wip.patch` (`DataIds`, `redigest`, `ModNames.Back` parallelization, GC), fixes the NeoForge `cobblemon` CME and `JarPort.portOnce` universal-jar NeoForge AT selection, and drives 150-jar `JarPort` under 15 s / 180 CPU-s. Ledger: [PERF.md](PERF.md).
- **Engine Rail 3B (Neon)** ([Engine Rail 3B](t3-thread://v2/571f4cf9-2c09-4137-a581-56cf432fe6dd/thread:delegated-task:command%3Amcp%3Ac26dff3a-474e-461b-8ab3-8ec3cce17c5f%3Adelegate-task%3Ammt-engine-3b-neon), local worktree, Gemini 4 Neon high): `StandinClasses.openFor` protected superclass constructor rule (32–39 NeoForge `1.20.5` jars), cross-owner Mixin retargeting (`Minecraft.setScreen`/`setOverlay` → `Gui` holding 22 Fabric + 14 NeoForge + `cubes-without-borders`), Fabric Mixin hand-back/refmap fixes (MixinExtras `@Definition.field`, exact overload hand-back `lambdynamiclights`, `ServerStatusPinger$1.<init>`, `GameRenderer.render` local mismatch), and `Fingerprint.template` atomic seed-world publish.
- **Hop `1.21.11→26.1`** ([Wave 3C: Hop 1.21.11 -> 26.1](t3-thread://v2/81dc8b78-cb23-4386-a430-c2f5790dc1bf/mcp:launch:2aa3c19beed0052c2e37a2ef73446bbaba9e34d7c53884923b7b4a40e71f6462), `build-box`, GPT-6.2 Sol high): Fabric `67/149`, NeoForge `78/149` (major 26.x unobfuscated boundary).
- **Hop `1.19.3→1.19.4`** ([Wave 3C: Hop 1.19.3 -> 1.19.4](t3-thread://v2/81dc8b78-cb23-4386-a430-c2f5790dc1bf/mcp:launch:4bff1d5b8314dd7fdc44ed80256a8469660689c342cb83aceb80b631183f6302), `build-box`, GPT-6.2 Sol high): Fabric `90/150` (60 blocked).
- **Hop `26.2→26.3` (2nd pass)** ([Wave 3C: Hop 26.2 -> 26.3](t3-thread://v2/81dc8b78-cb23-4386-a430-c2f5790dc1bf/mcp:launch:7ba0d3e6ae7132684d79a4589bec35f695bf2d296d44bf2983f3ca453d8512f2), `build-box`, GPT-6.2 Sol high): Fabric `79/149`, NeoForge `78/149` (newest release jump).

## Queued next

- After Wave 3C + Engine Rail 3B + Speed Round 2B land: run refreshed cloud scoreboard sweep (`./mmt dev cloud exposure`) and reconcile full Wave 3 compounded multi-hop & `→ 26.3` gains.
- Remaining engine follow-ups: `StructureProcessorType`/`StructureProcessor.codec()` MapCodec registry dispatch (YUNG's 19/21 any-version mods), `Screen.renderBackground` `INVOKESPECIAL` super-call bridge (5 jars), `RecipeSerializer.codec()`/`fromNetwork()` (11 jars), `ScreenMouseEvents` SAM parameter unpacking (3 Fabric mods), `StandinClasses` old-type return descriptor mapping for moved FML `SecureJar`, and `1.21.1→1.21.2` NeoForge multi-arg/interface callback adapters (`IUnbakedGeometry.bake`, `ICustomIngredient.items()`, `GuiGraphics.renderTooltipInternal`).
- Bridge mirrors and canonical version layers remain open. Use [roadmap steps](../coverage/roadmap/) for the other goals.

## Evidence

- **Speed Redesign Exp 7–10** harvested & landed on `main` (`1a293ad2`..`a96df045`; `4/4` `jar-port`/`bun-tests`/`copies`/`port-preflight` passed in **19 s**, `68/68` `jar-port` in **6.2 s**, `copies` down another `-32` lines to 2,011):
  - `1a293ad2` Exp 7: `knowledge/standins/` edits mapped straight to `jar-port` (cutting stand-in `dev test` from 178 s to ~6–10 s) + parallel `bun-tests`.
  - `0325c9ba` Exp 8: compact binary release & mojmap snapshots, lazy library diff, immutable template.
  - `030a9348` Exp 9: intra-jar parallelism, lock-free caches, header-diff verifier.
  - `a96df045` Exp 10: class-only remapper, lazy `Sites`/`Dropped`, fast CP scanners, lock-free `Retype` (bringing 151-jar `JarPort` to ~`25.2 s` wall / `281.5 CPU-s` vs `116.3 s` / `765.6 CPU-s` baseline = **4.6× wall, 2.7× CPU**).

- **Speed Redesign Round 1** landed on `main` (`23278cf4`..`b1ca03a4`; full floor/experiment ledger in [PERF.md](PERF.md); verified on `main`: `4/4` `jar-port`/`bun-tests`/`copies`/`port-preflight` in **10 s**, `68/68` `jar-port` in **5.6 s**, `228/228` `test_exposure.py`, `test_quick_jvm.py`, `614/614` `self-test`, 150/150 exact `fabric:1.21.1:1.21.2` verdict parity, `-62` copied lines):
  - CLI `Bootstrap` cold: `6.14 s` (20–32 s busy VPS) / `28.45 CPU-s` → **`0.14 s` / `0.14 CPU-s`** (**44× wall, 200× CPU**); warm `0.61 s` → **`0.14 s`** (**4.4× wall, 13× CPU**).
  - `JarPort --report-only` (150 jars, 8w): `116.3 s` / `765.6 CPU-s` / `7.1 GB` → **`32.0–38.7 s` / `368.6–440.6 CPU-s` / `4.7–4.9 GB`** (**3.0–3.6× wall, 1.7–2.1× CPU, -2.3 GB RAM**).
  - `start-check` non-game overhead: `5.1 s` → **`0.85 s`** (**6.0×**; `static-checks` **23.4×**, `modrinth-sides` **216×**).
  - `mmt dev test`: `bun-tests` `27.2 s` → **`6.86–9 s`** (**3–4×**); `jar-port` `19.4 s` → **`5.17–10 s`** (**2–3.75×**). Permanent JSONL stage timing via `./mmt dev perf`.

- Wave 3 landed on `main` (**+47** direct-hop links + **4/4 `→ 26.3` regression recovered**, 0 regressions):
  - `1.15.2→1.16` Fabric (`75→91/150`, **+16**, 0 regressions): `autorun`, `cloth-config`, `controlling`, `drop-confirm`, `fantasy_weapons`, `gamma-utils`, `growableores`, `hwyla`, `in-game-account-switcher`, `libipn`, `light-overlay`, `modmenu`, `ok-zoomer`, `ukulib`, `unilib`, `worldedit-cui` via widget/text/FabricItemSettings/Attribute stand-ins (`controlling`, `growableores`, `hwyla` loaded in real 1.16 client + server; `modmenu` in client; `68/68` `jar-port` + `copies` passed in 11 s).
  - `1.20.4→1.20.5` Fabric + NeoForge (`64b07fdc`/`f4202226`, `58→61/150` Fabric, `52→56/150` NeoForge, **+7**, 0 regressions): `coroutil`, `forge-config-api-port`, `inventory-profiles-next` (Fabric); `3dskinlayers`, `dynamic-fps`, `not-enough-animations`, `wavey-capes` (NeoForge) via potion, Fabric login, and NeoForge dual-phase tick subscription stand-ins (`coroutil`, `forge-config-api-port`, `dynamic-fps`, `not-enough-animations` verified in real clients through world, inventory, and creative tabs; `68/68` `jar-port` in 5.1 s + `copies` passed).
  - `1.21.1→1.21.2` Fabric + NeoForge (`97e93504`, `63→64/149` Fabric, `68/149` NeoForge `-14` unresolved refs, **+1**, 0 regressions): `lambdynamiclights` newly linked on Fabric (client start caught intermediary overload-expansion bug; NeoForge control `chunky` verified real client + server worlds; split `Entity$Spawn.java` to keep `JarPortStandinTeleportTest` clean; `68/68` `jar-port` + `copies` passed in 10 s).
  - `1.19.2→1.19.3` Fabric (`d92c566f`, `67→74/150`, **+7**, 0 regressions): `3dskinlayers`, `dynamic-fps`, `handcrafted`, `modmenu`, `not-enough-animations`, `open-parties-and-claims`, `puzzle` via Registry/BuiltinRegistries/CreativeModeTab/FabricItemGroupBuilder/AmbientOcclusionStatus stand-ins (6/7 reached world + inventory + 15 creative tabs in real Xvfb client; 3 verified server save/reopen; `68/68` `jar-port` in 5.3 s + `copies` passed).
  - **Engine Rail** (`2dac92c1`..`06a78bec`, 68/68 `jar-port` on Linux + Windows, `copies` green):
    - Fixed `-4` `→ 26.3` regression by splitting `mmt-standin-types-*.jar` into undirected connected components (`StandinClasses.java`, eliminating `SavedData$Factory` cross-type poisoning across `1.21.11→26.1`): recovered `fabric:1.20.1:26.3` `crash-assistant` (`0→1`) and `neoforge:1.21.1:26.3` `better-stats`, `e4mc`, `veinminer` (`0→3`), restoring `newest` to `27/299` and `any-version` to `11/300` (`e4mc`).
    - Added NightConfig (`core` + `toml`) to NeoForge porter snapshots (`Exposure.java`, `GameDiff.java`, `GameDriver.java`; `IConfigSpec.isEmpty()` resolved on `1.20.6→1.21`).
    - Shared `1.21.1→1.21.2` `Registry.register` pre-construction hook across loaders (`Registry.java`, deleted `.fabric/Registry$Fabric.java`; Fabric `handcrafted` server start green).
    - Flagged redesigned client Mixin target signatures & private `@Shadow`/`@Overwrite` methods (`MixinMembers.java`, `MixinRetargets.java`, `JarPort.java`; `+9/+11/+6/+20/+27` silent breaks surfaced, 0 false positives).
  - `1.20.1→1.20.2` Fabric (`b3835f71`, `77→81/150`, **+4**, 0 regressions): `konkrete`, `no-chat-reports`, `optigui`, `physicsmod` via dynamic `LegacyGuiTexture` sheet reconstruction from 1.20.2 sprites (`konkrete` & `physicsmod` both sides, `optigui` client, `no-chat-reports` dedicated server world; 11/11 checks passed).
  - `1.21.8→1.21.9` Fabric + NeoForge (`611cce56`, `63→65/149` Fabric, `62→63/149` NeoForge, **+3**, 0 regressions): `collective` (both loaders; Fabric full server world + client inventory/tabs, NeoForge passed `dev start` + AT test copy passed full server/client) and `rei` (Fabric) via profile/atlas/skull stand-ins (`65/65` `jar-port` + `copies` passed).
  - `26.1.2→26.2` Fabric + NeoForge (`4fd5efb9`/`7d1142ac`, `56→58/149` Fabric, `59→61/149` NeoForge, **+4**, 0 regressions): `mru` & `waystones` (Fabric), `open-parties-and-claims` & `sophisticated-backpacks` (NeoForge) via tags/interaction/variant-field stand-ins (`mru` & `open-parties-and-claims` verified in real 26.2 clients & servers, `sophisticated-backpacks` passed server; YUNG's Dungeons/Strongholds -9 broken refs; `65/65` `jar-port` + `copies` passed).
  - `1.21.5→1.21.6` Fabric + NeoForge (`66→68/150` Fabric, `68→71/150` NeoForge, **+5**, 0 regressions): `natures-compass` (loaded both sides on both loaders), `sound` (loaded NeoForge client; Fabric caught MixinExtras `@Definition.field` refmap erasure), `waystones` (NeoForge server loaded) via GUI tint & screen blur stand-ins (`68/68` `jar-port` + `copies` passed).

- Wave 2 refreshed scoreboard (`2026-12-10`, `origin/generated` [`e587d4a9`](https://github.com/Noisemaker111/minecraft-modding-tools/commit/e587d4a9), run [`48508795553`](https://github.com/Noisemaker111/minecraft-modding-tools/actions/runs/48508795553), `main` at `820e04dd`):
  - **Total updates:** `7,045/9,581` (`73.5%`, `+114` vs Wave 1 `6,931/9,581`); **Big updates:** `2,853/5,238` (`54.5%`, `+114`); **Small updates:** `4,192/4,343` (`96.5%`, 0 regressions); **Loader-only:** `122` (`+4`).
  - **Multi-hop jumps:** `1,707/3,443` (`49.6%`, `+54` net: `fabric 1.16.5→1.17.1` `+20`, `fabric 1.19.4→1.20.1` `+14`, `fabric 1.18.2→1.19.2` `+8`, `fabric 1.20.6→1.21.1` `+8`, `neoforge 1.20.6→1.21.1` `+8`, offset by `-4` on `→ 26.3`).
  - **Newest (`→ 26.3`):** `23/299` (`7.7%`, `-4` regression: `fabric 1.20.1→26.3` `crash-assistant`; `neoforge 1.21.1→26.3` `better-stats`, `e4mc`, `veinminer`, all `call, game: linked`), dropping **any-version** `11→10/300` (`neoforge:e4mc` lost) and **breaks left** `8,444→8,450`. Assigned to Wave 3 Engine Rail.
- [Porting loop](../bench/README.md#porting-loop) for focused proof. Kept evidence lives in the [port ledger](../coverage/ledger.json), [measures](../coverage/measures.json) and [exposure receipts](../bench/exposure/).

## Open decisions

- The standalone `bench/bridge/run-bridge.ps1` and `bench/forgebridge/run-host.ps1` helpers still wait by polling. Decide whether to remove them or move their checks onto `ui-check`.
