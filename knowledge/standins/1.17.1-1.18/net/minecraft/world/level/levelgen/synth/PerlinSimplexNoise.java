package mmt.standin.net.minecraft.world.level.levelgen.synth;

import java.util.stream.IntStream;
import net.minecraft.world.level.levelgen.RandomSource;

/**
 * The 1.17.1 game boxed its octave stream and delegated to the list constructor. The 1.18 game kept
 * that constructor and the same octave ordering and deduplication through IntRBTreeSet.
 */
public final class PerlinSimplexNoise {

    private PerlinSimplexNoise() {}

    public static net.minecraft.world.level.levelgen.synth.PerlinSimplexNoise init(RandomSource random, IntStream octaves) {
        return new net.minecraft.world.level.levelgen.synth.PerlinSimplexNoise(random, octaves.boxed().toList());
    }
}
