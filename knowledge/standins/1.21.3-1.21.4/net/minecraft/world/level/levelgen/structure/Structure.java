package mmt.standin.net.minecraft.world.level.levelgen.structure;

import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.Structure.GenerationContext;
import net.minecraft.world.level.levelgen.structure.Structure.GenerationStub;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

/**
 * Both releases build a generation context, obtain a valid start, and return INVALID_START if the start has no pieces.
 * 1.21.4 adds a structure holder and a dimension key for the JFR event around those steps. The legacy caller supplied
 * neither, so retain the same generation path without recording that event.
 * NeoForge's 1.21.4 primer (CC BY 4.0) describes the accompanying change to ChunkGenerator#createStructures as
 * "now takes in the Level resource key, only used for profiling".
 */
public final class Structure {
    private Structure() {}

    public static StructureStart generate(net.minecraft.world.level.levelgen.structure.Structure self,
            RegistryAccess registries, ChunkGenerator generator, BiomeSource biomes, RandomState random,
            StructureTemplateManager templates, long seed, ChunkPos chunk, int references,
            LevelHeightAccessor height, Predicate validBiome) {
        GenerationContext context = new GenerationContext(registries, generator, biomes, random, templates,
                seed, chunk, height, validBiome);
        Optional point = self.findValidGenerationPoint(context);
        if (point.isEmpty()) {
            return StructureStart.INVALID_START;
        }
        GenerationStub stub = (GenerationStub) point.get();
        StructureStart start = new StructureStart(self, chunk, references, stub.getPiecesBuilder().build());
        return start.isValid() ? start : StructureStart.INVALID_START;
    }
}
