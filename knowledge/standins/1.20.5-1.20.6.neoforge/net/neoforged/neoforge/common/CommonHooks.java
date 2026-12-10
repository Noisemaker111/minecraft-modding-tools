package mmt.standin.net.neoforged.neoforge.common;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.neoforge.common.extensions.IItemStackExtension;

/** CommonHooks.getBurnTime in NeoForge 20.5.21-beta delegated to the stack hook that 20.6.144 keeps. */
public final class CommonHooks {
    private CommonHooks() {}

    public static int getBurnTime(ItemStack stack, RecipeType recipeType) {
        return ((IItemStackExtension) (Object) stack).getBurnTime(recipeType);
    }
}
