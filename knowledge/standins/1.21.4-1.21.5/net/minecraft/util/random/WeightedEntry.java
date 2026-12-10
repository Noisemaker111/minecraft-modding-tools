package mmt.standin.net.minecraft.util.random;

import com.mojang.serialization.Codec;
import net.minecraft.util.random.Weighted;

/**
 * 1.21.4's weighted values on 1.21.5.
 *
 * The old interface allowed callers to supply their own weighted entries; the new WeightedRandom takes a weight
 * extractor. The old wrapper is a value paired with a boxed Weight; 1.21.5's Weighted carries an int instead.
 * The NeoForge 1.21.5 primer describes the replacement of WeightedEntry with Weighted.
 * https://github.com/neoforged/.github/blob/main/primers/1.21.5/index.md
 */
public interface WeightedEntry {

    Weight getWeight();

    static Wrapper wrap(Object value, int weight) {
        return new Wrapper(value, Weight.of(weight));
    }

    record Wrapper(Object data, Weight weight) implements WeightedEntry {

        @Override
        public Weight getWeight() {
            return weight;
        }

        public static Codec codec(Codec valueCodec) {
            return Weighted.codec(valueCodec).xmap(value -> {
                Weighted weighted = (Weighted) value;
                return new Wrapper(weighted.value(), Weight.of(weighted.weight()));
            }, value -> {
                Wrapper wrapper = (Wrapper) value;
                return new Weighted(wrapper.data(), wrapper.weight().asInt());
            });
        }
    }
}
