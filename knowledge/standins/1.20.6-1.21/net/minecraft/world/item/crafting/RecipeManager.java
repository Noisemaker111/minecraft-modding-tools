package mmt.standin.net.minecraft.world.item.crafting;

import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;

/**
 * Both releases' RecipeManager select a matching holder for a type and optionally try a cached ID
 * first. 1.20.6 passes a Container and 1.21 passes a RecipeInput, adapted here as for Recipe.
 * NeoForge's 1.21 primer (https://github.com/neoforged/.github/blob/main/primers/1.21/index.md,
 * CC BY 4.0) describes the switch from Container to RecipeInput.
 */
public final class RecipeManager {
    private RecipeManager() {}

    public static Optional getRecipeFor(net.minecraft.world.item.crafting.RecipeManager self, RecipeType type, Container container, Level level) {
        return self.getRecipeFor(type, Recipe.input(type, container), level);
    }

    public static Optional getRecipeFor(net.minecraft.world.item.crafting.RecipeManager self, RecipeType type, Container container, Level level, ResourceLocation lastRecipe) {
        return self.getRecipeFor(type, Recipe.input(type, container), level, lastRecipe);
    }

    public static List getRecipesFor(net.minecraft.world.item.crafting.RecipeManager self, RecipeType type, Container container, Level level) {
        return self.getRecipesFor(type, Recipe.input(type, container), level);
    }
}
