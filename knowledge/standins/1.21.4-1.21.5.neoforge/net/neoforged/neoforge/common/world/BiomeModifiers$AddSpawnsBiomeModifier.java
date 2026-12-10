package mmt.standin.net.neoforged.neoforge.common.world;

import java.util.List;
import mmt.standin.net.minecraft.world.level.biome.MobSpawnSettings$SpawnerData.Weights;
import net.minecraft.core.HolderSet;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.level.biome.MobSpawnSettings.SpawnerData;
import net.neoforged.neoforge.common.world.BiomeModifiers.AddSpawnsBiomeModifier;

/**
 * NeoForge 21.4's add-spawns modifier took a list of spawn entries that carried their own weights.
 * NeoForge 21.5 takes a WeightedList, as the underlying biome settings now store the weight separately.
 * https://github.com/neoforged/.github/blob/main/primers/1.21.5/index.md
 */
public final class BiomeModifiers$AddSpawnsBiomeModifier {

    private BiomeModifiers$AddSpawnsBiomeModifier() {}

    public static AddSpawnsBiomeModifier init(HolderSet biomes, List spawns) {
        WeightedList.Builder weighted = WeightedList.builder();
        for (Object entry : spawns) {
            SpawnerData spawn = (SpawnerData) entry;
            weighted.add(spawn, Weights.weightOf(spawn));
        }
        return new AddSpawnsBiomeModifier(biomes, weighted.build());
    }
}
