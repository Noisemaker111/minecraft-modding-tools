package mmt.standin.net.minecraft.world.level.biome;

import com.google.common.collect.MapMaker;
import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import java.util.Map;
import mmt.standin.net.minecraft.util.random.Weight;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.random.Weighted;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.biome.MobSpawnSettings.SpawnerData;

/**
 * 1.21.4 stored a weight inside each SpawnerData and encoded it alongside the spawn fields.
 * 1.21.5's MapCodec retains the spawn fields, while Weighted carries the weight. The NeoForge
 * 1.21.5 primer describes the separate weight argument to the biome spawn builder.
 * https://github.com/neoforged/.github/blob/main/primers/1.21.5/index.md
 */
public final class MobSpawnSettings$SpawnerData {

    private MobSpawnSettings$SpawnerData() {}

    public static SpawnerData init(EntityType type, int weight, int minCount, int maxCount) {
        Weight validated = Weight.of(weight);
        SpawnerData spawn = new SpawnerData(type, minCount, maxCount);
        Weights.BY_SPAWN.put(spawn, validated.asInt());
        return spawn;
    }

    public static SpawnerData init(EntityType type, Weight weight, int minCount, int maxCount) {
        return init(type, weight.asInt(), minCount, maxCount);
    }

    public static Codec CODEC() {
        return Weights.LEGACY_CODEC;
    }

    public static final class Weights {

        private static final Map<SpawnerData, Integer> BY_SPAWN = new MapMaker().weakKeys().makeMap();
        private static final Map<Weighted, SpawnerData> BY_ENTRY = new MapMaker().weakKeys().makeMap();
        private static final Codec LEGACY_CODEC = Codec.mapPair(
            SpawnerData.CODEC, ExtraCodecs.NON_NEGATIVE_INT.fieldOf("weight")
        ).codec().xmap(value -> {
            Pair pair = (Pair) value;
            SpawnerData spawn = (SpawnerData) pair.getFirst();
            BY_SPAWN.put(spawn, (Integer) pair.getSecond());
            return spawn;
        }, value -> {
            SpawnerData spawn = (SpawnerData) value;
            return Pair.of(spawn, weightOf(spawn));
        });

        private Weights() {}

        public static int weightOf(SpawnerData spawn) {
            return BY_SPAWN.getOrDefault(spawn, 1);
        }

        public static SpawnerData unwrap(Weighted entry) {
            return BY_ENTRY.computeIfAbsent(entry, key -> {
                SpawnerData spawn = (SpawnerData) key.value();
                Integer previous = BY_SPAWN.putIfAbsent(spawn, key.weight());
                if (previous == null || previous == key.weight()) {
                    return spawn;
                }
                return init(spawn.type(), key.weight(), spawn.minCount(), spawn.maxCount());
            });
        }
    }
}
