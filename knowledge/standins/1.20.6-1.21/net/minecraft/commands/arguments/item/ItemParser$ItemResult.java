package mmt.standin.net.minecraft.commands.arguments.item;

import net.minecraft.commands.arguments.item.ItemParser;
import net.minecraft.core.component.DataComponentMap;

/**
 * In 1.20.6, ItemParser's visitor put explicitly supplied component values into a map.
 * The 1.21 visitor puts them into a patch that also records removals. The additions
 * are the old result: they contain neither the item's default values nor removals.
 * NeoForge's 1.21 primer lists the new visitor method, "visitRemovedComponent":
 * https://github.com/neoforged/.github/blob/661686cd9d2fed1900368a9492ce81f11dca5664/primers/1.21/index.md
 */
public final class ItemParser$ItemResult {
    private ItemParser$ItemResult() {}

    public static DataComponentMap components(ItemParser.ItemResult self) {
        return self.components().split().added();
    }
}
