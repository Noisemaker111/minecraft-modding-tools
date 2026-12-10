package mmt.standin.net.minecraft.core;

import java.util.stream.Stream;
import java.util.stream.StreamSupport;

/**
 * 26.2's bounded Manhattan walk uses the sum of the three axis bounds as its maximum distance.
 * 26.3's withinBoxByManhattanDistance passes that same sum and axis bounds to manhattanOrdered.
 * The NeoForge 26.3 primer also lists the removal of the old stream convenience method.
 * https://github.com/neoforged/.github/blob/main/primers/26.3/index.md
 */
public final class BlockPos {

    private BlockPos() {}

    public static Iterable withinManhattan(net.minecraft.core.BlockPos center, int x, int y, int z) {
        return net.minecraft.core.BlockPos.withinBoxByManhattanDistance(center, x, y, z);
    }

    public static Stream withinManhattanStream(net.minecraft.core.BlockPos center, int x, int y, int z) {
        return StreamSupport.stream(net.minecraft.core.BlockPos.withinBoxByManhattanDistance(center, x, y, z).spliterator(), false);
    }
}
