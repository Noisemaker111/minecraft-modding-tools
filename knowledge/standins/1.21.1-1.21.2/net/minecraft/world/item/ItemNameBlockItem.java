package mmt.standin.net.minecraft.world.item;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

/**
 * 1.21.1's ItemNameBlockItem on 1.21.2.
 *
 * Read from both releases: 1.21.1's ItemNameBlockItem extended BlockItem and overrode getDescriptionId() to use the
 * item.<ns>.<path> prefix instead of block.<ns>.<path>. 1.21.2 removed ItemNameBlockItem because
 * Item.Properties.useItemDescriptionPrefix() configures BlockItem with the exact same description id prefix.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): ItemNameBlockItem was removed in favor of Item.Properties#useItemDescriptionPrefix.
 */
public class ItemNameBlockItem extends BlockItem {

    public ItemNameBlockItem(Block block, Item.Properties properties) {
        super(block, properties.useItemDescriptionPrefix());
    }
}
