package mmt.standin.net.minecraft.world.item.crafting;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.level.Level;

/**
 * 1.20.6 recipes receive a Container, and crafting remainders use its original slot indexes.
 * 1.21 uses RecipeInput with a trimmed CraftingInput, three smithing slots, or one
 * cooking/stonecutting slot. Keep the crafting position to translate remainders back.
 * NeoForge's 1.21 primer (https://github.com/neoforged/.github/blob/main/primers/1.21/index.md,
 * CC BY 4.0) describes this change as "Instead of consuming a Container, recipes now take in a RecipeInput."
 */
public final class Recipe {
    private Recipe() {}

    static RecipeInput input(RecipeType type, Container container) {
        if (container instanceof RecipeInput input) {
            return input;
        }
        if (container instanceof CraftingContainer grid) {
            return positioned(grid).input();
        }
        if (type == RecipeType.SMITHING) {
            return new SmithingRecipeInput(container.getItem(0), container.getItem(1), container.getItem(2));
        }
        if (type == RecipeType.SMELTING || type == RecipeType.BLASTING || type == RecipeType.SMOKING
                || type == RecipeType.CAMPFIRE_COOKING || type == RecipeType.STONECUTTING) {
            return new SingleRecipeInput(container.getItem(0));
        }
        return new RecipeInput() {
            @Override
            public ItemStack getItem(int slot) {
                return container.getItem(slot);
            }

            @Override
            public int size() {
                return container.getContainerSize();
            }
        };
    }

    private static CraftingInput.Positioned positioned(CraftingContainer grid) {
        List items = new ArrayList(grid.getContainerSize());
        for (int slot = 0; slot < grid.getContainerSize(); slot++) {
            items.add(grid.getItem(slot));
        }
        return CraftingInput.ofPositioned(grid.getWidth(), grid.getHeight(), items);
    }

    public static boolean matches(net.minecraft.world.item.crafting.Recipe self, Container container, Level level) {
        return self.matches(input(self.getType(), container), level);
    }

    public static ItemStack assemble(net.minecraft.world.item.crafting.Recipe self, Container container, HolderLookup.Provider registries) {
        return self.assemble(input(self.getType(), container), registries);
    }

    public static NonNullList getRemainingItems(net.minecraft.world.item.crafting.Recipe self, Container container) {
        if (!(container instanceof CraftingContainer grid)) {
            return self.getRemainingItems(input(self.getType(), container));
        }
        CraftingInput.Positioned positioned = positioned(grid);
        CraftingInput cropped = positioned.input();
        NonNullList remaining = self.getRemainingItems(cropped);
        NonNullList restored = NonNullList.withSize(grid.getContainerSize(), ItemStack.EMPTY);
        for (int y = 0; y < cropped.height(); y++) {
            for (int x = 0; x < cropped.width(); x++) {
                int slot = x + positioned.left() + (y + positioned.top()) * grid.getWidth();
                restored.set(slot, remaining.get(x + y * cropped.width()));
            }
        }
        return restored;
    }
}
