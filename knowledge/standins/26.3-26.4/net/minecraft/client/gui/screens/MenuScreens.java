package mmt.standin.net.minecraft.client.gui.screens;

import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.MenuType;

/**
 * 26.3's MenuScreens.register on 26.4.
 *
 * Read from both releases: 26.3 put the constructor in MenuScreens' own map under the menu type. 26.4 keeps them in the
 * registry BuiltInClientRegistries.MENU_SCREEN, keyed by the menu type's id (MenuScreens.menuTypeKey). Fabric and
 * NeoForge keep that registry open while mods' client code starts. A second constructor for one menu type replaced the
 * first in 26.3; a registry refuses it, and says so.
 */
public final class MenuScreens {

    private MenuScreens() {}

    public static void register(MenuType type, net.minecraft.client.gui.screens.MenuScreens.ScreenConstructor screen) {
        Registry.register((Registry) BuiltInClientRegistries.MENU_SCREEN, BuiltInRegistries.MENU.getKey(type), screen);
    }
}
