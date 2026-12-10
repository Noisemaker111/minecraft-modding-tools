package mmt.standin.net.minecraft.world.level.levelgen;

import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.MarsagliaPolarGaussian;

/**
 * 1.17.1's SimpleRandomSource with 1.18's legacy random generator. Both game jars use the same 48-bit state,
 * multiplier and increment. The 1.18 game moved the primitive draws to BitRandomSource and the Marsaglia polar
 * draw to MarsagliaPolarGaussian. Keep the cached Gaussian across setSeed, as the 1.17.1 game did.
 */
public class SimpleRandomSource extends LegacyRandomSource {

    private final MarsagliaPolarGaussian gaussian = new MarsagliaPolarGaussian(this);

    public SimpleRandomSource(long seed) {
        super(seed);
    }

    @Override
    public double nextGaussian() {
        return gaussian.nextGaussian();
    }
}
