package mmt.standin.net.minecraft;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.state.BlockState;

/** 1.16.5's block report assumes the 0–255 build range. 1.17 takes the bounds from a level. */
public final class CrashReportCategory {
    private static final LevelHeightAccessor LEGACY_HEIGHT = new LevelHeightAccessor() {
        @Override
        public int getHeight() {
            return 256;
        }

        @Override
        public int getMinBuildHeight() {
            return 0;
        }
    };

    private CrashReportCategory() {}

    public static void populateBlockDetails(net.minecraft.CrashReportCategory report, BlockPos pos, BlockState state) {
        net.minecraft.CrashReportCategory.populateBlockDetails(report, LEGACY_HEIGHT, pos, state);
    }
}
