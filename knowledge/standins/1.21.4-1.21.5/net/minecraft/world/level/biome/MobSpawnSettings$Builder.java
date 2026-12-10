package mmt.standin.net.minecraft.world.level.biome;

import mmt.standin.net.minecraft.world.level.biome.MobSpawnSettings$SpawnerData.Weights;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.biome.MobSpawnSettings.Builder;
import net.minecraft.world.level.biome.MobSpawnSettings.SpawnerData;

/**
 * 1.21.4's biome spawn builder took a SpawnerData carrying its own weight.
 * 1.21.5's addSpawn takes the weight separately, as described in the NeoForge 1.21.5 primer.
 * https://github.com/neoforged/.github/blob/main/primers/1.21.5/index.md
 */
public final class MobSpawnSettings$Builder {

    private MobSpawnSettings$Builder() {}

    public static Builder addSpawn(Builder self, MobCategory category, SpawnerData spawn) {
        return self.addSpawn(category, Weights.weightOf(spawn), spawn);
    }
}
