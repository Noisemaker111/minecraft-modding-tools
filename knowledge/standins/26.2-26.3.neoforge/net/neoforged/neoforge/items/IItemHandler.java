package mmt.standin.net.neoforged.neoforge.items;

import java.util.Objects;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.item.ItemUtil;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/**
 * NeoForge 26.2's IItemHandler and its of(ResourceHandler) factory. 26.3 removes the interface and its adapter,
 * while keeping ResourceHandler and the ItemUtil stack conversion and insertion helpers that the old adapter used.
 * Extraction uses the same transaction rule: commit real transfers and roll back simulated transfers on close.
 */
public interface IItemHandler {

    int getSlots();

    ItemStack getStackInSlot(int slot);

    ItemStack insertItem(int slot, ItemStack stack, boolean simulate);

    ItemStack extractItem(int slot, int amount, boolean simulate);

    int getSlotLimit(int slot);

    boolean isItemValid(int slot, ItemStack stack);

    static IItemHandler of(ResourceHandler handler) {
        Objects.requireNonNull(handler, "handler");
        return new IItemHandler() {
            @Override
            public int getSlots() {
                return handler.size();
            }

            @Override
            public ItemStack getStackInSlot(int slot) {
                return ItemUtil.getStack(handler, slot);
            }

            @Override
            public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
                return ItemUtil.insertItemReturnRemaining(handler, slot, stack, simulate, null);
            }

            @Override
            public ItemStack extractItem(int slot, int amount, boolean simulate) {
                if (amount <= 0) {
                    return ItemStack.EMPTY;
                }
                ItemResource resource = (ItemResource) handler.getResource(slot);
                if (resource.isEmpty()) {
                    return ItemStack.EMPTY;
                }
                try (Transaction transaction = Transaction.openRoot()) {
                    int limit = Math.min(amount, resource.getMaxStackSize());
                    int extracted = handler.extract(slot, resource, limit, transaction);
                    if (!simulate) {
                        transaction.commit();
                    }
                    return resource.toStack(extracted);
                }
            }

            @Override
            public int getSlotLimit(int slot) {
                return handler.getCapacityAsInt(slot, ItemResource.EMPTY);
            }

            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                return handler.isValid(slot, ItemResource.of(stack));
            }
        };
    }
}
