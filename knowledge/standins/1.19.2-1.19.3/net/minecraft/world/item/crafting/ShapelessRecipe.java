package mmt.standin.net.minecraft.world.item.crafting;

import net.minecraft.core.NonNullList;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;

/**
 * 1.19.2's shapeless recipe constructor on 1.19.3. The new constructor also takes a recipe-book category.
 * The 1.19.3 serializer uses MISC when the old JSON has no category, keeping its result and ingredients.
 */
public final class ShapelessRecipe {

    private ShapelessRecipe() {}

    public static net.minecraft.world.item.crafting.ShapelessRecipe init(ResourceLocation id, String group, ItemStack result, NonNullList ingredients) {
        return new net.minecraft.world.item.crafting.ShapelessRecipe(id, group, CraftingBookCategory.MISC, result, ingredients);
    }
}
