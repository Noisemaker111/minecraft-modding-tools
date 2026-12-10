package mmt.standin.net.minecraft.world.item.trading;

import java.util.Optional;
import net.minecraft.core.component.DataComponentPredicate;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.ItemCost;

/**
 * 1.20.4's MerchantOffer constructors from cost stacks on 1.20.5.
 *
 * Read from both releases: 1.20.4's offer kept its costs as ItemStacks (an empty second cost meaning none) and took a
 * stack that was the same item, at least as many, and, where the cost stack had a tag, a tag holding every entry of it
 * (satisfiedBy: NbtUtils.compareNbt(cost, offered, false)). 1.20.5 keeps the costs as ItemCosts (an item, a count and a
 * DataComponentPredicate an offered stack's components must match; the second as an Optional) with the rest of the
 * arguments as before. A cost stack is the ItemCost of its item and count that asks for the components the stack set
 * (its patch), none for a plain stack, the same test at the level of components; an empty second stack is no second
 * cost.
 *
 * Agrees with NeoForge's 1.20.4 -> 1.20.5 primer (https://github.com/neoforged/.github/blob/main/primers/1.20.5/index.md, CC BY 4.0): "`net.minecraft.world.item.traiding.MerchantOffer` now takes in `ItemCost`s for cost stack instead of `ItemStack`s".
 */
public final class MerchantOffer {

    private MerchantOffer() {}

    public static net.minecraft.world.item.trading.MerchantOffer init(ItemStack cost, ItemStack result, int maxUses, int xp, float priceMultiplier) {
        return new net.minecraft.world.item.trading.MerchantOffer(cost(cost), result, maxUses, xp, priceMultiplier);
    }

    public static net.minecraft.world.item.trading.MerchantOffer init(ItemStack cost, ItemStack costB, ItemStack result, int maxUses, int xp, float priceMultiplier) {
        return new net.minecraft.world.item.trading.MerchantOffer(cost(cost), second(costB), result, maxUses, xp, priceMultiplier);
    }

    public static net.minecraft.world.item.trading.MerchantOffer init(ItemStack cost, ItemStack costB, ItemStack result, int uses, int maxUses, int xp, float priceMultiplier) {
        return new net.minecraft.world.item.trading.MerchantOffer(cost(cost), second(costB), result, uses, maxUses, xp, priceMultiplier);
    }

    public static net.minecraft.world.item.trading.MerchantOffer init(ItemStack cost, ItemStack costB, ItemStack result, int uses, int maxUses, int xp, float priceMultiplier, int demand) {
        return new net.minecraft.world.item.trading.MerchantOffer(cost(cost), second(costB), result, uses, maxUses, xp, priceMultiplier, demand);
    }

    private static ItemCost cost(ItemStack stack) {
        if (stack.getComponentsPatch().isEmpty()) {
            return new ItemCost(stack.getItemHolder(), stack.getCount(), DataComponentPredicate.EMPTY);
        }
        DataComponentPredicate.Builder wanted = DataComponentPredicate.builder();
        for (Object e : stack.getComponentsPatch().entrySet()) {
            java.util.Map.Entry entry = (java.util.Map.Entry) e;
            if (((Optional) entry.getValue()).isPresent()) {
                wanted.expect((net.minecraft.core.component.DataComponentType) entry.getKey(), ((Optional) entry.getValue()).get());
            }
        }
        return new ItemCost(stack.getItemHolder(), stack.getCount(), wanted.build());
    }

    private static Optional second(ItemStack stack) {
        return stack.isEmpty() ? Optional.empty() : Optional.of(cost(stack));
    }
}
