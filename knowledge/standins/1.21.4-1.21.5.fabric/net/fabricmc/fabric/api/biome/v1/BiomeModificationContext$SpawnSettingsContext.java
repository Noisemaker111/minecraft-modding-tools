package mmt.standin.net.fabricmc.fabric.api.biome.v1;

import mmt.standin.net.minecraft.world.level.biome.MobSpawnSettings$SpawnerData.Weights;
import net.fabricmc.fabric.api.biome.v1.BiomeModificationContext.SpawnSettingsContext;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.biome.MobSpawnSettings.SpawnerData;

/**
 * Fabric API for 1.21.4 took a spawn entry carrying its own weight.
 * Fabric API for 1.21.5 takes the weight as a third argument, alongside the category and spawn fields.
 * The NeoForge 1.21.5 primer describes the same split in the underlying Minecraft biome spawn builder.
 * https://github.com/neoforged/.github/blob/main/primers/1.21.5/index.md
 */
public final class BiomeModificationContext$SpawnSettingsContext {

    private BiomeModificationContext$SpawnSettingsContext() {}

    public static void addSpawn(SpawnSettingsContext self, MobCategory category, SpawnerData spawn) {
        self.addSpawn(category, spawn, Weights.weightOf(spawn));
    }
}
