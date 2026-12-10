package mmt.standin.net.minecraft.world.item.crafting;

import java.util.List;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.SingleItemRecipe;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;

/**
 * 1.21.1's Recipe.getIngredients() and Recipe.getResultItem(HolderLookup.Provider) on 1.21.2.
 *
 * Read from both releases: 1.21.1's Recipe interface exposed getIngredients() returning a NonNullList of Ingredient and
 * getResultItem(HolderLookup.Provider) returning the display output ItemStack. 1.21.2 replaced them with
 * placementInfo().ingredients() (a List of Ingredient) and display() (a List of RecipeDisplay whose result() SlotDisplay
 * resolves to the output ItemStack, while SingleItemRecipe also keeps result()).
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): Recipe#getIngredients was replaced by placementInfo(), and Recipe#getResultItem was replaced by display().
 */
public final class Recipe {

    private Recipe() {}

    public static NonNullList getIngredients(net.minecraft.world.item.crafting.Recipe self) {
        NonNullList out = NonNullList.create();
        for (Object o : self.placementInfo().ingredients()) {
            out.add(o);
        }
        return out;
    }

    public static ItemStack getResultItem(net.minecraft.world.item.crafting.Recipe self, HolderLookup.Provider registries) {
        if (self instanceof SingleItemRecipe single) {
            return single.result();
        }
        List displays = self.display();
        ContextMap context = new ContextMap.Builder().withOptionalParameter(SlotDisplayContext.REGISTRIES, registries).create(SlotDisplayContext.CONTEXT);
        for (Object o : displays) {
            RecipeDisplay display = (RecipeDisplay) o;
            SlotDisplay slot = display.result();
            if (slot instanceof SlotDisplay.ItemStackSlotDisplay stackSlot) {
                return stackSlot.stack();
            }
            if (slot instanceof SlotDisplay.ItemSlotDisplay itemSlot) {
                return new ItemStack(itemSlot.item());
            }
            ItemStack resolved = slot.resolveForFirstStack(context);
            if (!resolved.isEmpty()) {
                return resolved;
            }
        }
        return ItemStack.EMPTY;
    }

    public static boolean canCraftInDimensions(net.minecraft.world.item.crafting.Recipe self, int width, int height) {
        return true;
    }
}
