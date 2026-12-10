package mmt.standin.net.minecraft.world.item.crafting;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;

/**
 * 1.21.1's RecipeManager.getAllRecipesFor(RecipeType) and getRecipesFor(RecipeType, RecipeInput, Level) on 1.21.2.
 *
 * Read from both releases: 1.21.1 exposed getAllRecipesFor(type) returning every RecipeHolder of that type and
 * getRecipesFor(type, input, level) returning matching holders sorted by translation key. 1.21.2 moved recipe storage
 * into RecipeMap and exposes all holders publicly via RecipeManager.getRecipes(). Filtering self.getRecipes() uses only
 * public API and returns the exact matching RecipeHolders.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): RecipeManager now delegates storage to RecipeMap; getAllRecipesFor and getRecipesFor were removed from RecipeManager.
 */
public final class RecipeManager {

    private RecipeManager() {}

    public static List getAllRecipesFor(net.minecraft.world.item.crafting.RecipeManager self, RecipeType type) {
        List out = new ArrayList();
        for (Object o : self.getRecipes()) {
            RecipeHolder holder = (RecipeHolder) o;
            if (holder.value().getType() == type) {
                out.add(holder);
            }
        }
        return out;
    }

    public static List getRecipesFor(net.minecraft.world.item.crafting.RecipeManager self, RecipeType type, RecipeInput input, Level level) {
        List out = new ArrayList();
        for (Object o : self.getRecipes()) {
            RecipeHolder holder = (RecipeHolder) o;
            Recipe recipe = holder.value();
            if (recipe.getType() == type && recipe.matches(input, level)) {
                out.add(holder);
            }
        }
        out.sort(Comparator.comparing(o -> ((RecipeHolder) o).id().location().toString()));
        return out;
    }
}
