package mmt.standin.net.fabricmc.fabric.api.client.rendering.v1;

/**
 * Fabric API 0.100.8's world render tick delta on 0.102.0. Both WorldRendererMixin classes
 * capture the first LevelRenderer.renderLevel argument: a float in 1.20.6 and a DeltaTracker
 * in 1.21. The 1.21 LevelRenderer reads its render tick delta with getGameTimeDeltaPartialTick(false).
 */
public final class WorldRenderContext {
    private WorldRenderContext() {}

    public static float tickDelta(net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext context) {
        return context.tickCounter().getGameTimeDeltaPartialTick(false);
    }
}
