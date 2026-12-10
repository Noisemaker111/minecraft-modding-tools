package mmt.standin.net.neoforged.neoforge.items;

import net.minecraft.world.item.ItemStack;

/**
 * NeoForge 26.2's writable item handler extends IItemHandler with direct slot assignment.
 * NeoForge 26.3 removes both legacy interfaces in favor of ResourceHandler, whose writes
 * are transactional inserts and extracts. Preserve the original interface for legacy
 * implementations and callers, including the inherited read methods.
 */
public interface IItemHandlerModifiable extends IItemHandler {

    void setStackInSlot(int slot, ItemStack stack);
}
