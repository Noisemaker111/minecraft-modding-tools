package mmt.standin.net.minecraft.util.random;

import com.mojang.serialization.Codec;
import net.minecraft.util.ExtraCodecs;

/**
 * The 1.21.4 boxed non-negative weight. 1.21.5's Weighted stores the same weight as an int.
 * The NeoForge 1.21.5 primer describes the replacement of WeightedEntry with Weighted.
 * https://github.com/neoforged/.github/blob/main/primers/1.21.5/index.md
 */
public final class Weight {

    public static final Codec CODEC = ExtraCodecs.NON_NEGATIVE_INT.xmap(
        value -> of((Integer) value), value -> ((Weight) value).asInt()
    );

    private static final Weight ONE = new Weight(1);
    private final int value;

    private Weight(int value) {
        this.value = value;
    }

    public static Weight of(int value) {
        if (value < 0) {
            throw new IllegalArgumentException("Weight should be >= 0");
        }
        return value == 1 ? ONE : new Weight(value);
    }

    public int asInt() {
        return value;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Weight weight && value == weight.value;
    }

    @Override
    public int hashCode() {
        return value;
    }

    @Override
    public String toString() {
        return Integer.toString(value);
    }
}
