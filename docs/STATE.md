# Project state

Keep current work and decisions here. Link evidence and remove items when they land or are acknowledged.

## Active (Speed Round 2 + Wave 3B)

- **Speed Redesign Round 2 (Neon)** ([Speed Redesign Round 2](t3-thread://v2/571f4cf9-2c09-4137-a581-56cf432fe6dd/thread:delegated-task:command%3Amcp%3A5b6efbed-2f15-4cfb-8114-e3d79910ef81%3Adelegate-task%3Ammt-speed-r2-neon), local worktree, Gemini 4 Neon high): intra-jar parallelism on mega-jars (`cobblemon` 29–36 s tail → <10 s), compact binary release snapshot (`releases read` 3.2 s → ~0.15 s), `JarPort` `rewrite`/`plan` CPU-second cut (368–440 → <180 CPU-s), and `bench/run-tests.ts` stand-in affected-test mapping (`178 s → ~10 s`) + `bun-tests` fixture speedup. Ledger: [PERF.md](PERF.md).
- **Hop `1.20.4→1.20.5`** ([Wave 3B: Hop 1.20.4 -> 1.20.5](t3-thread://v2/81dc8b78-cb23-4386-a430-c2f5790dc1bf/mcp:launch:1c48ee1c83c1bc3b9508f9ee2654c04b393a2f7ed771fd21d8bd3ab05febce87), `build-box`, GPT-6.2 Sol high): Fabric `59/150`, NeoForge `53/150` (#1 blocked hop, running on Round 1 speedup).

## Queued next (after Speed Round 2 lands)

- **Engine Rail 3B** (held briefly so Speed Round 2 has exclusive ownership of `tools/port/jar/JarPort.java`):
  - **Concurrency race caught on `b1ca03a4`**: intermittent `ConcurrentModificationException` on NeoForge `cobblemon` during parallel 150-jar `JarPort` (`1.21.1→1.21.2` base run); audit shared `GameCode`/`Retype`/worker state for unsynchronized mutation.
  - Universal-jar NeoForge access-grant bug (confirmed independently on `1.21.8→1.21.9` and `1.21.5→1.21.6`): `JarPort.portOnce` checks `fmj == null` instead of `--loader neoforge`, writing grants to `*.accesswidener` instead of `META-INF/accesstransformer.cfg` when a dual-loader jar also carries `fabric.mod.json` (crashes NeoForge `collective` on first world tick; test copy with grants in AT passed server + client, and forced `1.21.6` `Screen.renderBlurredBackground` into `.fabric/`).
  - Fabric Mixin hand-back & refmap bugs: runtime hand-back expanding exact intermediary target `method_23793` into both `method_23793` and `method_23794` (crashes `lambdynamiclights` on 1.21.2), MixinExtras `@Definition.field` refmap erasure (Fabric `sound` 1.21.6), and `@Shadow` synthetic outer-field alias refmap path (`MixinFabricEvokerWololoSpellGoal` `@Shadow evoker` vs `this$0` on 1.19.3 `open-parties-and-claims`).
  - Cross-owner Mixin retargeting on `26.1.2→26.2`: `Minecraft.setScreen`/`setOverlay` → `Gui.setScreen`/`setOverlay` (holds 22 Fabric + 14 NeoForge mods incl. `cubes-without-borders` 19/21 any-version) and `StructureProcessorType`/`StructureProcessor.codec()` MapCodec registry dispatch (holds 10 NeoForge mods incl. YUNG's 19/21 any-version mods).
  - `ServerStatusPinger$1.<init>` unflagged client Mixin constructor signature change (blocks `no-chat-reports` 1.20.2 client), `Screen.renderBackground` `INVOKESPECIAL` super-call bridge (5 jars), `RecipeSerializer.codec()`/`fromNetwork()` (11 jars), `ScreenMouseEvents` SAM parameter unpacking (3 Fabric mods), `StandinClasses` old-type return descriptor mapping for moved FML `SecureJar`, and `1.21.1→1.21.2` NeoForge multi-arg/interface callback adapters (`IUnbakedGeometry.bake` `creativecore`, `ICustomIngredient.items()` `resourceful-lib`, `GuiGraphics.renderTooltipInternal` trailing-arg `@ModifyVariable` `glitchcore`).
- Remaining Wave 3C hops: `1.21.11→26.1` (Fabric `67/149`, NeoForge `78/149`), `1.15.2→1.16` (Fabric `75/150`), and `1.19.3→1.19.4` (Fabric `90/150`).
- Bridge mirrors and canonical version layers remain open. Use [roadmap steps](../coverage/roadmap/) for the other goals.

## Evidence

- **Speed Redesign Round 1** landed on `main` (`23278cf4`..`b1ca03a4`; full floor/experiment ledger in [PERF.md](PERF.md); verified on `main`: `4/4` `jar-port`/`bun-tests`/`copies`/`port-preflight` in **10 s**, `68/68` `jar-port` in **5.6 s**, `228/228` `test_exposure.py`, `test_quick_jvm.py`, `614/614` `self-test`, 150/150 exact `fabric:1.21.1:1.21.2` verdict parity, `-62` copied lines):
  - CLI `Bootstrap` cold: `6.14 s` (20–32 s busy VPS) / `28.45 CPU-s` → **`0.14 s` / `0.14 CPU-s`** (**44× wall, 200× CPU**); warm `0.61 s` → **`0.14 s`** (**4.4× wall, 13× CPU**).
  - `JarPort --report-only` (150 jars, 8w): `116.3 s` / `765.6 CPU-s` / `7.1 GB` → **`32.0–38.7 s` / `368.6–440.6 CPU-s` / `4.7–4.9 GB`** (**3.0–3.6× wall, 1.7–2.1× CPU, -2.3 GB RAM**).
  - `start-check` non-game overhead: `5.1 s` → **`0.85 s`** (**6.0×**; `static-checks` **23.4×**, `modrinth-sides` **216×**).
  - `mmt dev test`: `bun-tests` `27.2 s` → **`6.86–9 s`** (**3–4×**); `jar-port` `19.4 s` → **`5.17–10 s`** (**2–3.75×**). Permanent JSONL stage timing via `./mmt dev perf`.

- Wave 3 landed on `main` so far (**+24** direct-hop links + **4/4 `→ 26.3` regression recovered**, 0 regressions):
  - `1.21.1→1.21.2` Fabric + NeoForge (`63→64/149` Fabric, `68/149` NeoForge `-14` unresolved refs, **+1**, 0 regressions): `lambdynamiclights` newly linked on Fabric (client start caught intermediary overload-expansion bug; NeoForge control `chunky` verified real client + server worlds; split `Entity$Spawn.java` to keep `JarPortStandinTeleportTest` clean; `68/68` `jar-port` + `copies` passed in 10 s).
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
