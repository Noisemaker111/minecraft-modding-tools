package mmt.standin.net.minecraft.client.color.item;

import net.minecraft.world.item.ItemStack;

/**
 * 1.21.3 item tint callback, retained as a functional interface for code that stores, passes, or calls it.
 * 1.21.4 resolves tints through the item's model. NeoForge's 1.21.4 primer (CC BY 4.0) notes
 * "ItemColor -> ItemTintSource, not one-to-one as indexing is setup by providing multiple ItemTintSources".
 */
@FunctionalInterface
public interface ItemColor {
    int getColor(ItemStack stack, int tintIndex);
}
