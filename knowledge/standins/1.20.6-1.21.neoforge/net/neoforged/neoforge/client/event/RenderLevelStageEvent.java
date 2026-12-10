package mmt.standin.net.neoforged.neoforge.client.event;

/**
 * NeoForge 20.6.144 passed LevelRenderer's render partial tick as a float.
 * NeoForge 21.0.167 keeps the DeltaTracker passed to LevelRenderer. LevelRenderer uses
 * getGameTimeDeltaPartialTick(false) for the interpolation value in 1.21.
 */
public final class RenderLevelStageEvent {
    private RenderLevelStageEvent() {}

    public static float getPartialTick(net.neoforged.neoforge.client.event.RenderLevelStageEvent self) {
        return self.getPartialTick().getGameTimeDeltaPartialTick(false);
    }
}
