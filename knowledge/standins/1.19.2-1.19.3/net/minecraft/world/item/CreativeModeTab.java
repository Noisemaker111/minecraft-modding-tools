package mmt.standin.net.minecraft.world.item;

import net.minecraft.world.item.CreativeModeTabs;

/**
 * The 1.19.2 global tab array became CreativeModeTabs.allTabs() in 1.19.3.
 * Legacy indices address a snapshot of that list. The named fields below
 * correspond to tabs that kept their purpose through the redesign.
 *
 * Fabric's migration notes describe the creative inventory reorganization:
 * https://fabricmc.net/2022/11/24/1193.html
 */
public final class CreativeModeTab {

    private CreativeModeTab() {}

    public static net.minecraft.world.item.CreativeModeTab[] TABS() {
        return (net.minecraft.world.item.CreativeModeTab[]) CreativeModeTabs.allTabs()
            .toArray(new net.minecraft.world.item.CreativeModeTab[0]);
    }

    public static int getId(net.minecraft.world.item.CreativeModeTab self) {
        return CreativeModeTabs.allTabs().indexOf(self);
    }

    public static boolean isTopRow(net.minecraft.world.item.CreativeModeTab self) {
        return self.row() == net.minecraft.world.item.CreativeModeTab.Row.TOP;
    }

    public static net.minecraft.world.item.CreativeModeTab TAB_BUILDING_BLOCKS() {
        return CreativeModeTabs.getDefaultTab();
    }

    public static net.minecraft.world.item.CreativeModeTab TAB_REDSTONE() {
        return CreativeModeTabs.REDSTONE_BLOCKS;
    }

    public static net.minecraft.world.item.CreativeModeTab TAB_SEARCH() {
        return CreativeModeTabs.searchTab();
    }

    public static net.minecraft.world.item.CreativeModeTab TAB_FOOD() {
        return CreativeModeTabs.FOOD_AND_DRINKS;
    }

    public static net.minecraft.world.item.CreativeModeTab TAB_TOOLS() {
        return CreativeModeTabs.TOOLS_AND_UTILITIES;
    }

    public static net.minecraft.world.item.CreativeModeTab TAB_COMBAT() {
        return CreativeModeTabs.COMBAT;
    }

    public static net.minecraft.world.item.CreativeModeTab TAB_HOTBAR() {
        return CreativeModeTabs.HOTBAR;
    }

    public static net.minecraft.world.item.CreativeModeTab TAB_INVENTORY() {
        return CreativeModeTabs.INVENTORY;
    }
}
