package mmt.standin.net.minecraft.world.entity.player;

import net.minecraft.world.item.ItemStack;

/** The cursor stack stored on the inventory in 1.16.5 belongs to the active container menu in 1.17. */
public final class Inventory {
    private Inventory() {}

    public static ItemStack getCarried(net.minecraft.world.entity.player.Inventory inventory) {
        return inventory.player.containerMenu.getCarried();
    }

    public static void setCarried(net.minecraft.world.entity.player.Inventory inventory, ItemStack carried) {
        inventory.player.containerMenu.setCarried(carried);
    }
}
