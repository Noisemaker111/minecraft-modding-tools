package mmt.standin.net.neoforged.neoforge.client.event;

/**
 * NeoForge 21.5.101's stage accessor on 21.6.20-beta.
 *
 * The old NeoForge jar gave each RenderLevelStageEvent a Stage object. The new jar posts a subtype of the same
 * event per stage and merges the three opaque block stages into AfterOpaqueBlocks. Decode the subtype to the
 * corresponding stand-in Stage so a listener on the base event can keep its stage checks.
 */
public final class RenderLevelStageEvent {

    private RenderLevelStageEvent() {}

    public static RenderLevelStageEvent$Stage getStage(net.neoforged.neoforge.client.event.RenderLevelStageEvent self) {
        return switch (self) {
            case net.neoforged.neoforge.client.event.RenderLevelStageEvent.AfterSky event -> RenderLevelStageEvent$Stage.AFTER_SKY;
            case net.neoforged.neoforge.client.event.RenderLevelStageEvent.AfterOpaqueBlocks event -> RenderLevelStageEvent$Stage.AFTER_CUTOUT_BLOCKS;
            case net.neoforged.neoforge.client.event.RenderLevelStageEvent.AfterEntities event -> RenderLevelStageEvent$Stage.AFTER_ENTITIES;
            case net.neoforged.neoforge.client.event.RenderLevelStageEvent.AfterBlockEntities event -> RenderLevelStageEvent$Stage.AFTER_BLOCK_ENTITIES;
            case net.neoforged.neoforge.client.event.RenderLevelStageEvent.AfterTranslucentBlocks event -> RenderLevelStageEvent$Stage.AFTER_TRANSLUCENT_BLOCKS;
            case net.neoforged.neoforge.client.event.RenderLevelStageEvent.AfterTripwireBlocks event -> RenderLevelStageEvent$Stage.AFTER_TRIPWIRE_BLOCKS;
            case net.neoforged.neoforge.client.event.RenderLevelStageEvent.AfterParticles event -> RenderLevelStageEvent$Stage.AFTER_PARTICLES;
            case net.neoforged.neoforge.client.event.RenderLevelStageEvent.AfterWeather event -> RenderLevelStageEvent$Stage.AFTER_WEATHER;
            case net.neoforged.neoforge.client.event.RenderLevelStageEvent.AfterLevel event -> RenderLevelStageEvent$Stage.AFTER_LEVEL;
            default -> null;
        };
    }
}
