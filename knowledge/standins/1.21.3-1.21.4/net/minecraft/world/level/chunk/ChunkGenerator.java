package mmt.standin.net.minecraft.world.level.chunk;

import net.minecraft.core.RegistryAccess;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

/**
 * 1.21.3's createStructures used the structure manager for the world or generation region the chunk belongs to.
 * 1.21.4 also passes that world's dimension from the generation task into the profiler. Read it from the world
 * already held by the manager. NeoForge's 1.21.4 primer (CC BY 4.0) notes the new key is "only used for profiling".
 */
public final class ChunkGenerator {
    private ChunkGenerator() {}

    public static void createStructures(net.minecraft.world.level.chunk.ChunkGenerator self, RegistryAccess registries,
            ChunkGeneratorStructureState state, StructureManager structures, ChunkAccess chunk,
            StructureTemplateManager templates) {
        ServerLevelAccessor level = (ServerLevelAccessor) structures.level;
        self.createStructures(registries, state, structures, chunk, templates, level.getLevel().dimension());
    }
}
