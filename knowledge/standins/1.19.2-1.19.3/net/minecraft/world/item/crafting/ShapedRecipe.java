package mmt.standin.net.minecraft.world.item.crafting;

import net.minecraft.core.NonNullList;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;

/**
 * 1.19.2's shaped recipe constructor on 1.19.3. The new constructor also takes a recipe-book category.
 * The 1.19.3 serializer uses MISC when the old JSON has no category, keeping its dimensions, ingredients and result.
 */
public final class ShapedRecipe {

    private ShapedRecipe() {}

    public static net.minecraft.world.item.crafting.ShapedRecipe init(ResourceLocation id, String group, int width,
            int height, NonNullList ingredients, ItemStack result) {
        return new net.minecraft.world.item.crafting.ShapedRecipe(id, group, CraftingBookCategory.MISC, width, height, ingredients, result);
    }
}
