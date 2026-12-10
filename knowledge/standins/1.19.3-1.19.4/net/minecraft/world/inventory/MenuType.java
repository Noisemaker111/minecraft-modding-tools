package mmt.standin.net.minecraft.world.inventory;

import net.minecraft.world.flag.FeatureFlags;

/**
 * 1.19.3 MenuType took only the menu factory. In 1.19.4 the unflagged register overload passes VANILLA_SET to
 * the new constructor. Menus created with the old constructor have that same feature requirement.
 */
public final class MenuType {

    private MenuType() {}

    public static net.minecraft.world.inventory.MenuType init(net.minecraft.world.inventory.MenuType.MenuSupplier factory) {
        return new net.minecraft.world.inventory.MenuType(factory, FeatureFlags.VANILLA_SET);
    }
}
