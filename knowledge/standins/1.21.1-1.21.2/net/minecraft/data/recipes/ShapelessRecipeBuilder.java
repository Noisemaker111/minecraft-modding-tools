package mmt.standin.net.minecraft.data.recipes;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.recipes.RecipeCategory;
import net.minecraft.world.level.ItemLike;

/**
 * 1.21.1's ShapelessRecipeBuilder.shapeless(RecipeCategory, ItemLike[, int]) on 1.21.2.
 *
 * Read from both releases: 1.21.2 added a leading HolderGetter<Item> parameter to ShapelessRecipeBuilder.shapeless(...).
 * BuiltInRegistries.ITEM implements HolderGetter<Item> directly.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): recipe builders now require HolderGetter<Item>.
 */
public final class ShapelessRecipeBuilder {

    private ShapelessRecipeBuilder() {}

    public static net.minecraft.data.recipes.ShapelessRecipeBuilder shapeless(RecipeCategory category, ItemLike result) {
        return net.minecraft.data.recipes.ShapelessRecipeBuilder.shapeless(BuiltInRegistries.ITEM, category, result);
    }

    public static net.minecraft.data.recipes.ShapelessRecipeBuilder shapeless(RecipeCategory category, ItemLike result, int count) {
        return net.minecraft.data.recipes.ShapelessRecipeBuilder.shapeless(BuiltInRegistries.ITEM, category, result, count);
    }
}
