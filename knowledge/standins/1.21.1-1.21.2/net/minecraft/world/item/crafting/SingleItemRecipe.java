package mmt.standin.net.minecraft.world.item.crafting;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;

/**
 * 1.21.1's SingleItemRecipe.getIngredients() on 1.21.2.
 *
 * Read from both releases: 1.21.1's SingleItemRecipe returned a 1-element NonNullList containing its single input
 * ingredient. 1.21.2 exposes input() directly and replaced getIngredients() with placementInfo().
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): SingleItemRecipe#getIngredients was replaced by input()/placementInfo().
 */
public final class SingleItemRecipe {

    private SingleItemRecipe() {}

    public static NonNullList getIngredients(net.minecraft.world.item.crafting.SingleItemRecipe self) {
        NonNullList out = NonNullList.create();
        out.add(self.input());
        return out;
    }

    public static ItemStack getResultItem(net.minecraft.world.item.crafting.SingleItemRecipe self, HolderLookup.Provider registries) {
        return self.result();
    }
}
