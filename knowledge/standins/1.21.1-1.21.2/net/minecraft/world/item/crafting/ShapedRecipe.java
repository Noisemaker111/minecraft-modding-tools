package mmt.standin.net.minecraft.world.item.crafting;

import net.minecraft.core.NonNullList;

/**
 * 1.21.1's ShapedRecipe.getIngredients() on 1.21.2.
 *
 * Read from both releases: 1.21.1's ShapedRecipe returned its ingredients as a NonNullList. 1.21.2 exposes them via
 * placementInfo().ingredients().
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): Recipe#getIngredients was replaced by placementInfo().
 */
public final class ShapedRecipe {

    private ShapedRecipe() {}

    public static NonNullList getIngredients(net.minecraft.world.item.crafting.ShapedRecipe self) {
        NonNullList out = NonNullList.create();
        for (Object o : self.placementInfo().ingredients()) {
            out.add(o);
        }
        return out;
    }
}
