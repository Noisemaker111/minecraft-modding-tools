package mmt.standin.net.minecraft.data.recipes;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.recipes.RecipeCategory;
import net.minecraft.world.level.ItemLike;

/**
 * 1.21.1's ShapedRecipeBuilder.shaped(RecipeCategory, ItemLike[, int]) on 1.21.2.
 *
 * Read from both releases: 1.21.2 added a leading HolderGetter<Item> parameter to ShapedRecipeBuilder.shaped(...).
 * BuiltInRegistries.ITEM implements HolderGetter<Item> directly.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): recipe builders now require HolderGetter<Item>.
 */
public final class ShapedRecipeBuilder {

    private ShapedRecipeBuilder() {}

    public static net.minecraft.data.recipes.ShapedRecipeBuilder shaped(RecipeCategory category, ItemLike result) {
        return net.minecraft.data.recipes.ShapedRecipeBuilder.shaped(BuiltInRegistries.ITEM, category, result);
    }

    public static net.minecraft.data.recipes.ShapedRecipeBuilder shaped(RecipeCategory category, ItemLike result, int count) {
        return net.minecraft.data.recipes.ShapedRecipeBuilder.shaped(BuiltInRegistries.ITEM, category, result, count);
    }
}
