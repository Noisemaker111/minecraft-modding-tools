package mmt.standin.net.minecraft.world.level.block.state;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.redstone.ExperimentalRedstoneUtils;
import net.minecraft.world.level.redstone.Orientation;

/**
 * 1.21.1's BlockBehaviour.BlockStateBase.handleNeighborChanged(Level, BlockPos, Block, BlockPos, boolean) on 1.21.2.
 *
 * Read from both releases: 1.21.1 passed the neighbor's BlockPos to handleNeighborChanged. 1.21.2 replaced neighborPos
 * with an Orientation (ExperimentalRedstoneUtils.initialOrientation(level, direction, null), which returns null unless
 * experimental redstone is enabled). Computing the facing direction from neighborPos to pos preserves orientation when
 * experimental redstone is enabled and passes null otherwise.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): neighborChanged/handleNeighborChanged now take Orientation instead of neighbor BlockPos.
 */
public final class BlockBehaviour$BlockStateBase {

    private BlockBehaviour$BlockStateBase() {}

    public static void handleNeighborChanged(BlockBehaviour.BlockStateBase self, Level level, BlockPos pos, Block neighborBlock, BlockPos neighborPos, boolean movedByPiston) {
        Direction dir = deltaDirection(pos.getX() - neighborPos.getX(), pos.getY() - neighborPos.getY(), pos.getZ() - neighborPos.getZ());
        Orientation orientation = ExperimentalRedstoneUtils.initialOrientation(level, dir, null);
        self.handleNeighborChanged(level, pos, neighborBlock, orientation, movedByPiston);
    }

    private static Direction deltaDirection(int dx, int dy, int dz) {
        if (dx == 1 && dy == 0 && dz == 0) {
            return Direction.EAST;
        }
        if (dx == -1 && dy == 0 && dz == 0) {
            return Direction.WEST;
        }
        if (dx == 0 && dy == 1 && dz == 0) {
            return Direction.UP;
        }
        if (dx == 0 && dy == -1 && dz == 0) {
            return Direction.DOWN;
        }
        if (dx == 0 && dy == 0 && dz == 1) {
            return Direction.SOUTH;
        }
        if (dx == 0 && dy == 0 && dz == -1) {
            return Direction.NORTH;
        }
        return null;
    }
}
