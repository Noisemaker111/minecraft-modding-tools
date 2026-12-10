package mmt.standin.net.fabricmc.fabric.api.itemgroup.v1;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;

/**
 * Fabric API 0.87.2 mixed IdentifiableItemGroup into every CreativeModeTab. In Fabric API 0.83.0 for
 * Minecraft 1.20, ItemGroupMixin reads the tab's registry key instead. The old interface casts and ids
 * for registered tabs now use the corresponding 1.20 tab and its key.
 */
public final class IdentifiableItemGroup extends CreativeModeTab {
    private IdentifiableItemGroup() {
        super(Row.TOP, 0, Type.CATEGORY, Component.empty(), () -> ItemStack.EMPTY, (params, output) -> {});
    }

    public static boolean isInstance(Object value) {
        return value instanceof CreativeModeTab;
    }

    public static ResourceLocation getId(CreativeModeTab tab) {
        return ItemGroupEvents.oldId(tab);
    }
}
