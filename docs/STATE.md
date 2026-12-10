# Project state

Keep current work and decisions here. Link evidence and remove items when they land or are acknowledged.

## Wave 3

- Wait for the Wave 2 full scoreboard sweep on `main` (`./mmt dev cloud exposure`) and reconcile compounded multi-hop gains (`jumps` and `→ 26.3`) on the [generated scoreboard](https://github.com/Noisemaker111/minecraft-modding-tools/tree/generated/scoreboard).
- Second pass on top remaining blocked hops after the refresh: `1.20.4→1.20.5`, `1.21.1→1.21.2`, `1.21.5→1.21.6`, `1.21.8→1.21.9`, `26.1.2→26.2`, plus older Fabric hops (`1.15.2→1.16`, `1.19.3→1.19.4`, `1.20.1→1.20.2` incl. withheld `7f84692d` `REPORT_BUTTON_LOCATION` now that Mixin superclass-move is fixed).
- Engine rail next: add NightConfig types to NeoForge porter snapshots (unblocks NeoForge config blockers on `1.20.6→1.21` and `1.21.x`), share `Registry$Fabric` pre-construction hook across loaders for direct `Registry.register` calls, and surface unflagged client Mixin target signature redesigns (`FogRenderer.setupColor`).
- Bridge mirrors and canonical version layers remain open. Use [roadmap steps](../coverage/roadmap/) for the other goals.

## Evidence

- Wave 1 refreshed scoreboard (`2026-12-10`, 75/75 green before Wave 2): `6,931/9,581` total (`72.3%`, `+137`), big updates `52.3%` (`+126`), multi-hop jumps `48.0%` (`+85`), loader-only `118`.
- Wave 2 landed 9/9 straight onto `main` through [`9119b833`](https://github.com/Noisemaker111/minecraft-modding-tools/commit/9119b833): **+114 newly linked direct-hop mod ports** across 8 hops (`1.16.5→1.17` +20, `1.18.2→1.19` +9, `1.19.4→1.20` +14, `1.20.6→1.21` +16, `1.21.3→1.21.4` +20, `1.21.4→1.21.5` +15, `1.21.10→1.21.11` +7, `26.2→26.3` +13) with 0 regressions, plus Engine Rail (`KeyFirst` Fabric `setId` unblocking `handcrafted` server start, Mixin superclass-move retargeting unblocking `no-chat-reports` server start, and `MovedCalls.forwardedTo` alias fix; 65/65 `jar-port`), `./mmt dev` CLI (`41717eb4`), and `--timeout=30000` Bun CI fix (`b9b060ed`).
- [Porting loop](../bench/README.md#porting-loop) for focused proof. Kept evidence lives in the [port ledger](../coverage/ledger.json), [measures](../coverage/measures.json) and [exposure receipts](../bench/exposure/).

## Open decisions

- The standalone `bench/bridge/run-bridge.ps1` and `bench/forgebridge/run-host.ps1` helpers still wait by polling. Decide whether to remove them or move their checks onto `ui-check`.
