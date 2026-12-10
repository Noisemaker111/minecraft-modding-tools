package mmt.standin.net.minecraft.world.item;

import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

/**
 * 1.21.1's BlockItem on 1.21.2: named as its block.
 *
 * Read from both releases: 1.21.1's BlockItem overrode getDescriptionId() to give its block's (block.getDescriptionId()),
 * so a block item shows the block's name and a mod's language file names it only as the block. 1.21.2's BlockItem no
 * longer does, and Item.getDescriptionId() is final: the id is what the properties say when the item is made
 * (Items.registerBlock asks useBlockDescriptionPrefix()), else item.<namespace>.<path>. This one, which a mod's block
 * items extend and new BlockItem(...) makes, tells its properties the block's description id.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): an item's description id now comes from its properties (useBlockDescriptionPrefix for block items).
 */
public class BlockItem extends net.minecraft.world.item.BlockItem {

    public BlockItem(Block block, Item.Properties properties) {
        super(block, properties.overrideDescription(block.getDescriptionId()));
    }

    public static net.minecraft.world.item.BlockItem init(Block block, Item.Properties properties) {
        return new BlockItem(block, properties);
    }
}
