package mmt.standin.net.minecraft.world.level.chunk;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.ticks.SerializableTickContainer;

/**
 * 1.21.1's new ChunkAccess.TicksToSave(blocks, fluids) on 1.21.2 (Fabric), where the route takes the class to ChunkAccess.PackedTicks.
 *
 * Read from both releases: 1.21.1's getTicksForSerialization() returned a TicksToSave holding the chunk's two tick
 * containers, and ChunkSerializer.write packed them with the level's game time. 1.21.2's getTicksForSerialization(long)
 * packs them immediately into PackedTicks(blockTicks.pack(gameTime), fluidTicks.pack(gameTime)). On Fabric, a running
 * dedicated server is available via FabricLoader.getInstance().getGameInstance(); otherwise gameTime defaults to 0L as
 * in the NeoForge stand-in when no server is running.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): "getTicksForSerialization now takes in a long of the game time" and "$TicksToSave -> $PackedTicks".
 */
public final class ChunkAccess$TicksToSave {

    private ChunkAccess$TicksToSave() {}

    public static ChunkAccess.PackedTicks init(SerializableTickContainer blocks, SerializableTickContainer fluids) {
        Object game = FabricLoader.getInstance().getGameInstance();
        long gameTime = game instanceof MinecraftServer server ? server.overworld().getGameTime() : 0L;
        return new ChunkAccess.PackedTicks(blocks.pack(gameTime), fluids.pack(gameTime));
    }
}
