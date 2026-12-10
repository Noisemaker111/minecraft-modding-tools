package mmt.standin.net.minecraft.world.item.crafting;

import net.minecraft.core.NonNullList;

/**
 * 1.21.1's ShapelessRecipe.getIngredients() on 1.21.2.
 *
 * Read from both releases: 1.21.1's ShapelessRecipe returned its ingredients as a NonNullList. 1.21.2 replaced
 * getIngredients() with placementInfo().ingredients().
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): Recipe#getIngredients was replaced by placementInfo().
 */
public final class ShapelessRecipe {

    private ShapelessRecipe() {}

    public static NonNullList getIngredients(net.minecraft.world.item.crafting.ShapelessRecipe self) {
        NonNullList out = NonNullList.create();
        for (Object o : self.placementInfo().ingredients()) {
            out.add(o);
        }
        return out;
    }
}
