package mmt.standin.net.minecraft.world.item;

/**
 * 1.20.5's ItemStack.hashItemAndComponents and hashStackList on 1.20.4, for a port back.
 *
 * Read from both releases' decompiled game: 1.20.5 hashes a stack as 31 * (31 + item.hashCode()) + components.hashCode()
 * (0 for null), and a list as each stack's hash folded by 31. A 1.20.4 stack holds what 1.20.5 keeps as components in its
 * tag, and 1.20.4 compares stacks by item and tag (isSameItemSameTags) as 1.20.5 does by item and components, so the
 * tag's hash takes the components' place: stacks equal by that comparison hash alike, as in 1.20.5. The numbers
 * themselves differ from 1.20.5's, which nothing keeps across a run.
 */
public final class ItemStack {

    private ItemStack() {}

    public static int hashItemAndComponents(net.minecraft.world.item.ItemStack stack) {
        if (stack == null) {
            return 0;
        }
        int hash = 31 + stack.getItem().hashCode();
        return 31 * hash + java.util.Objects.hashCode(stack.getTag());
    }

    public static int hashStackList(java.util.List stacks) {
        int hash = 0;
        for (Object stack : stacks) {
            hash = hash * 31 + hashItemAndComponents((net.minecraft.world.item.ItemStack) stack);
        }
        return hash;
    }
}
