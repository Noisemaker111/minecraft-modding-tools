package mmt.standin.net.minecraft.world.item.crafting;

import java.util.Optional;
import net.minecraft.core.NonNullList;

/**
 * 1.21.1's ShapedRecipePattern.ingredients() returning NonNullList<Ingredient> on 1.21.2.
 *
 * Read from both releases: 1.21.1's ShapedRecipePattern.ingredients() returned a NonNullList of Ingredient with
 * Ingredient.EMPTY for empty grid slots. 1.21.2 changed its return type to List<Optional<Ingredient>> with
 * Optional.empty() for empty slots.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): ShapedRecipePattern#ingredients now returns List<Optional<Ingredient>>.
 */
public final class ShapedRecipePattern {

    private ShapedRecipePattern() {}

    public static NonNullList ingredients(net.minecraft.world.item.crafting.ShapedRecipePattern self) {
        NonNullList out = NonNullList.create();
        for (Object o : self.ingredients()) {
            Optional opt = (Optional) o;
            out.add(opt.isPresent() ? opt.get() : Ingredient.EMPTY());
        }
        return out;
    }
}
