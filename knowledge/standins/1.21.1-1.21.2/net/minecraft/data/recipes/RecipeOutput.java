package mmt.standin.net.minecraft.data.recipes;

import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Recipe;

/**
 * 1.21.1's RecipeOutput.accept(ResourceLocation, Recipe, AdvancementHolder) on 1.21.2.
 *
 * Read from both releases: 1.21.2 changed RecipeOutput.accept's first argument from ResourceLocation to
 * ResourceKey<Recipe<?>>.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): recipes are now keyed by ResourceKey<Recipe<?>>.
 */
public final class RecipeOutput {

    private RecipeOutput() {}

    public static void accept(net.minecraft.data.recipes.RecipeOutput self, ResourceLocation id, Recipe recipe, AdvancementHolder advancement) {
        self.accept(ResourceKey.create(Registries.RECIPE, id), recipe, advancement);
    }
}
