package mmt.standin.net.minecraft.util.random;

import java.util.List;
import java.util.Optional;
import java.util.function.ToIntFunction;
import net.minecraft.util.RandomSource;
import net.minecraft.util.random.Weighted;

/**
 * 1.21.4's WeightedRandom inferred the weight by calling getWeight().asInt().
 * 1.21.5 runs the same selection algorithm with a caller-supplied weight extractor.
 * The NeoForge 1.21.5 primer describes the WeightedEntry to Weighted migration.
 * https://github.com/neoforged/.github/blob/main/primers/1.21.5/index.md
 */
public final class WeightedRandom {

    private static final ToIntFunction<Object> WEIGHT = value ->
        value instanceof Weighted weighted ? weighted.weight() : ((WeightedEntry) value).getWeight().asInt();

    private WeightedRandom() {}

    public static int getTotalWeight(List values) {
        return net.minecraft.util.random.WeightedRandom.getTotalWeight(values, WEIGHT);
    }

    public static Optional getWeightedItem(List values, int index) {
        return net.minecraft.util.random.WeightedRandom.getWeightedItem(values, index, WEIGHT);
    }

    public static Optional getRandomItem(RandomSource random, List values, int totalWeight) {
        return net.minecraft.util.random.WeightedRandom.getRandomItem(random, values, totalWeight, WEIGHT);
    }

    public static Optional getRandomItem(RandomSource random, List values) {
        return net.minecraft.util.random.WeightedRandom.getRandomItem(random, values, WEIGHT);
    }
}
