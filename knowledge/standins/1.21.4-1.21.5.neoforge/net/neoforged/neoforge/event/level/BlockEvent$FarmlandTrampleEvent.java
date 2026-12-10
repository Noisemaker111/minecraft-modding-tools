package mmt.standin.net.neoforged.neoforge.event.level;

import net.neoforged.neoforge.event.level.BlockEvent.FarmlandTrampleEvent;

/**
 * NeoForge 21.4 stored the fall distance as a float. NeoForge 21.5 stores it as a double,
 * matching the float-to-double Minecraft fall distance change described in the NeoForge 1.21.5 primer.
 * https://github.com/neoforged/.github/blob/main/primers/1.21.5/index.md
 */
public final class BlockEvent$FarmlandTrampleEvent {

    private BlockEvent$FarmlandTrampleEvent() {}

    public static float getFallDistance(FarmlandTrampleEvent self) {
        return (float) self.getFallDistance();
    }
}
