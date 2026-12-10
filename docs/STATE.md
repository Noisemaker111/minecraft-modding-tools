# Project state

Keep current work and decisions here. Link evidence and remove items when they land or are acknowledged.

## Wave 2

- Refresh main's full scoreboard with `bun tools/cloud-run.ts exposure`. Review multi-hop gains in `jumps` and old releases to 26.3 on the [generated scoreboard](https://github.com/Noisemaker111/minecraft-modding-tools/tree/generated/scoreboard).
- Engine rail: set Fabric block and item IDs before construction (`handcrafted` server startup), retarget mixins when a method moves to a superclass (`ServerGamePacketListenerImpl.send`), and fix `MovedCalls.forwardedTo` arithmetic.
- Prioritize blocked hops 1.16.5→1.17, 1.19.4→1.20, 1.20.6→1.21, 1.21.3→1.21.4 and 1.21.4→1.21.5. Revisit 1.20.4→1.20.5, 1.21.1→1.21.2, 1.21.5→1.21.6, 1.21.8→1.21.9 and 26.1.2→26.2 after the refresh.
- Bridge mirrors and canonical version layers remain open. Use [roadmap steps](../coverage/roadmap/) for the other goals.

## Evidence

- Wave 1 landed through [`bc7fd63e`](https://github.com/Noisemaker111/minecraft-modding-tools/commit/bc7fd63e); 22-transcript hardening landed through [`537ded47`](https://github.com/Noisemaker111/minecraft-modding-tools/commit/537ded47) (`inspect-port.ts`, `StartCheck` Windows AppContainer & cold Linux receipts, zero-npm `copies.ts` + `.tool-versions` + shallow `run-tests.ts`, saved-receipt A/B & `--affected` porting loop). Use the refreshed scoreboard to reconcile gains across hops.
- [Porting loop](../bench/README.md#porting-loop) for focused proof. Kept evidence lives in the [port ledger](../coverage/ledger.json), [measures](../coverage/measures.json) and [exposure receipts](../bench/exposure/).

## Open decisions

- The standalone `bench/bridge/run-bridge.ps1` and `bench/forgebridge/run-host.ps1` helpers still wait by polling. Decide whether to remove them or move their checks onto `ui-check`.
