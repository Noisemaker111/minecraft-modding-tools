package mmt.standin.net.minecraft.world.item.crafting;

import net.minecraft.core.NonNullList;

/**
 * 1.21.1's AbstractCookingRecipe.getIngredients() on 1.21.2.
 *
 * Read from both releases: 1.21.1's AbstractCookingRecipe returned a 1-element NonNullList containing its single
 * ingredient. 1.21.2 made AbstractCookingRecipe extend SingleItemRecipe, exposing input() directly.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): AbstractCookingRecipe now extends SingleItemRecipe.
 */
public final class AbstractCookingRecipe {

    private AbstractCookingRecipe() {}

    public static NonNullList getIngredients(net.minecraft.world.item.crafting.AbstractCookingRecipe self) {
        NonNullList out = NonNullList.create();
        out.add(self.input());
        return out;
    }
}
