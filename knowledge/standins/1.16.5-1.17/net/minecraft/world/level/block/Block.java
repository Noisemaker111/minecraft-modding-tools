package mmt.standin.net.minecraft.world.level.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

/** 1.16.5 found the adjacent block from the face direction. 1.17 lets the caller pass its position. */
public final class Block {
    private Block() {}

    public static boolean shouldRenderFace(BlockState state, BlockGetter level, BlockPos pos, Direction face) {
        return net.minecraft.world.level.block.Block.shouldRenderFace(state, level, pos, face, pos.relative(face));
    }
}
