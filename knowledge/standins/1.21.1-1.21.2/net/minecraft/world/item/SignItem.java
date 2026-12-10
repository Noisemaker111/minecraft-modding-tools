package mmt.standin.net.minecraft.world.item;

import net.minecraft.core.Direction;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

/**
 * 1.21.1's SignItem(Item.Properties, Block, Block) on 1.21.2.
 *
 * Read from both releases: 1.21.1 ordered SignItem's 3-arg constructor as (Properties, standingBlock, wallBlock).
 * 1.21.2 reordered it to (standingBlock, wallBlock, Properties). Extending SignItem lets both direct calls and mod
 * subclasses keep their 1.21.1 super(...) signature.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): SignItem constructor parameters were reordered.
 */
public class SignItem extends net.minecraft.world.item.SignItem {

    public SignItem(Item.Properties properties, Block standingBlock, Block wallBlock) {
        super(standingBlock, wallBlock, properties);
    }

    public SignItem(Block standingBlock, Block wallBlock, Item.Properties properties) {
        super(standingBlock, wallBlock, properties);
    }

    public SignItem(Item.Properties properties, Block standingBlock, Block wallBlock, Direction attachmentDirection) {
        super(properties, standingBlock, wallBlock, attachmentDirection);
    }

    public static net.minecraft.world.item.SignItem init(Item.Properties properties, Block standingBlock, Block wallBlock) {
        return new SignItem(properties, standingBlock, wallBlock);
    }
}
