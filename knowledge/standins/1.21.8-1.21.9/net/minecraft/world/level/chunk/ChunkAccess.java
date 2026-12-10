package mmt.standin.net.minecraft.world.level.chunk;

import java.util.Map;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.blending.BlendingData;

/**
 * Both ChunkAccess constructors fill missing sections using the given biome registry. In 1.21.9 the
 * PalettedContainerFactory owns the block and biome palette strategies and gets its biome registry from
 * RegistryAccess. Reuse the exact registry the old caller passed. Old callers supplying a complete section
 * array could pass null for the registry, since the section fill never used it in that case.
 *
 * NeoForge's 1.21.9 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.9/index.md)
 * describes the palette strategy changes and ChunkAccess constructor taking a PalettedContainerFactory.
 */
public abstract class ChunkAccess extends net.minecraft.world.level.chunk.ChunkAccess {

    public ChunkAccess(ChunkPos pos, UpgradeData upgradeData, LevelHeightAccessor height, Registry biomes,
            long inhabitedTime, LevelChunkSection[] sections, BlendingData blendingData) {
        super(pos, upgradeData, height, factory(height, biomes, sections), inhabitedTime, sections, blendingData);
    }

    private static PalettedContainerFactory factory(LevelHeightAccessor height, Registry biomes, LevelChunkSection[] sections) {
        if (biomes == null || height.getSectionsCount() == 0) {
            return null;
        }
        if (sections != null && sections.length == height.getSectionsCount()) {
            for (LevelChunkSection section : sections) {
                if (section == null) {
                    return fromBiomes(biomes);
                }
            }
            return null;
        }
        return fromBiomes(biomes);
    }

    private static PalettedContainerFactory fromBiomes(Registry biomes) {
        return PalettedContainerFactory.create(
            new RegistryAccess.ImmutableRegistryAccess(Map.of(Registries.BIOME, biomes)));
    }
}
