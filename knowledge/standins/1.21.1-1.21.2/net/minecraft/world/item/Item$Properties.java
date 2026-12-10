package mmt.standin.net.minecraft.world.item;

import mmt.standin.net.minecraft.world.level.block.state.BlockBehaviour$Properties;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;

/**
 * 1.21.1's new Item.Properties() on 1.21.2.
 *
 * Read from both releases: 1.21.2's Item constructor reads the item's registry id from its properties (effectiveModel:
 * "Item id not set" when there is none), which Items.registerItem sets with setId(key) before it makes the item. 1.21.1's
 * constructor read no id, so a 1.21.1 mod's properties never have one. Properties made while a loader's deferred
 * registration is making an item (BlockBehaviour$Properties.MAKING holds an item key) get that key, as Items.registerItem
 * gives it; anywhere else they are as the new release makes them.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): block and item properties now need the registry key set (setId) before the block or item is made.
 */
public final class Item$Properties {

    private Item$Properties() {}

    public static Item.Properties init() {
        Item.Properties properties = new Item.Properties();
        Object key = BlockBehaviour$Properties.MAKING.get();
        if (key instanceof ResourceKey making && making.isFor(Registries.ITEM)) {
            properties.setId(making);
        }
        return properties;
    }
}
