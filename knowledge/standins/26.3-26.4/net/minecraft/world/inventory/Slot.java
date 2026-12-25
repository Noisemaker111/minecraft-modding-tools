package mmt.standin.net.minecraft.world.inventory;

import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;

/**
 * 26.3's Slot(container, index, x, y) on 26.4, whose constructor also takes the section of the screen a slot belongs to.
 *
 * Read from both releases. 26.4's section only groups slots for narration and keyboard tab order (AbstractContainerScreen).
 * Its own menus give a player's inventory HOTBAR, INVENTORY or EQUIPMENT by the slot's index, and the slots of the block or
 * item being used CONTAINER; the same is given here, for a mod's new Slot and its subclasses' super call alike.
 */
public final class Slot {

    private Slot() {}

    public static net.minecraft.world.inventory.Slot.Section last(Container container, int index, int x, int y) {
        if (container instanceof Inventory) {
            return index < Inventory.getSelectionSize() ? net.minecraft.world.inventory.Slot.Section.HOTBAR
                : index < Inventory.INVENTORY_SIZE ? net.minecraft.world.inventory.Slot.Section.INVENTORY : net.minecraft.world.inventory.Slot.Section.EQUIPMENT;
        }
        return net.minecraft.world.inventory.Slot.Section.CONTAINER;
    }
}
