package mmt.standin.net.minecraft.world.item;

import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Unit;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 1.21.1's ElytraItem on 1.21.2.
 *
 * Read from both releases: 1.21.1 had ElytraItem extending Item with static isFlyEnabled(ItemStack). 1.21.2 removed
 * ElytraItem and made Items.ELYTRA a plain Item carrying DataComponents.GLIDER.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): ElytraItem was removed in favor of the GLIDER data component.
 */
public class ElytraItem extends Item {

    public ElytraItem(Item.Properties properties) {
        super(properties.component(DataComponents.GLIDER, Unit.INSTANCE));
    }

    public static boolean isFlyEnabled(ItemStack stack) {
        return stack.getDamageValue() < stack.getMaxDamage() - 1;
    }

    public static boolean isInstance(Object value) {
        if (value instanceof ElytraItem || value == Items.ELYTRA) {
            return true;
        }
        return value instanceof Item item && item.components().has(DataComponents.GLIDER);
    }
}
