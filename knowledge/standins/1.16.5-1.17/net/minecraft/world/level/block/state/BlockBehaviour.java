package mmt.standin.net.minecraft.world.level.block.state;

import net.minecraft.world.level.block.EntityBlock;

/** 1.16.5's isEntityBlock tested EntityBlock, the same interface 1.17 uses to dispatch block-entity work. */
public final class BlockBehaviour {
    private BlockBehaviour() {}

    public static boolean isEntityBlock(net.minecraft.world.level.block.state.BlockBehaviour block) {
        return block instanceof EntityBlock;
    }
}
