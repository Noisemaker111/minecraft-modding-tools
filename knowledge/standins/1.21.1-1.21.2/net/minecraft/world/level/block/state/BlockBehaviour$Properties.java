package mmt.standin.net.minecraft.world.level.block.state;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;

/**
 * 1.21.1's BlockBehaviour.Properties.dropsLike(Block) on 1.21.2.
 *
 * Read from both releases: 1.21.1's dropsLike(block) copied the target block's loot table onto these properties.
 * 1.21.2 renamed this to overrideLootTable(block.getLootTable()).
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): Properties#dropsLike -> Properties#overrideLootTable(Optional).
 */
public final class BlockBehaviour$Properties {

    private BlockBehaviour$Properties() {}

    public static BlockBehaviour.Properties dropsLike(BlockBehaviour.Properties self, Block block) {
        return self.overrideLootTable(block.getLootTable());
    }
}
