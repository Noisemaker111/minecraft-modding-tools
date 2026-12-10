package mmt.standin.net.minecraft.data.recipes;

import java.util.concurrent.CompletableFuture;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.PackOutput;
import net.minecraft.data.recipes.RecipeOutput;

/**
 * 1.21.1's RecipeProvider(PackOutput, CompletableFuture) on 1.21.2.
 *
 * Read from both releases: 1.21.1's RecipeProvider took (PackOutput, CompletableFuture<HolderLookup.Provider>) and
 * overrode buildRecipes(RecipeOutput). 1.21.2 split the DataProvider runner into RecipeProvider.Runner and changed
 * RecipeProvider to take (HolderLookup.Provider, RecipeOutput) with abstract buildRecipes(). Extending RecipeProvider
 * with the old constructor and a default buildRecipes() lets mod datagen subclasses link on 1.21.2 without crashing
 * normal game startup.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): RecipeProvider now takes (HolderLookup.Provider, RecipeOutput) and uses RecipeProvider.Runner for DataProvider.
 */
public abstract class RecipeProvider extends net.minecraft.data.recipes.RecipeProvider {

    protected RecipeProvider(HolderLookup.Provider registries, RecipeOutput output) {
        super(registries, output);
    }

    public RecipeProvider(PackOutput output, CompletableFuture registries) {
        super(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY), null);
    }

    @Override
    public void buildRecipes() {
    }
}
