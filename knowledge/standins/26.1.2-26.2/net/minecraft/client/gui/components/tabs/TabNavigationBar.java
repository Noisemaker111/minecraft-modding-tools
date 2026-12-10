package mmt.standin.net.minecraft.client.gui.components.tabs;

import net.minecraft.client.gui.components.tabs.MenuTabBar;
import net.minecraft.client.gui.components.tabs.Tab;
import net.minecraft.client.gui.components.tabs.TabManager;

/**
 * 26.1.2's concrete tab bar builds the menu tabs and arranges them at the widget width. 26.2 splits out the
 * general-purpose TabNavigationBar and uses MenuTabBar for that same menu layout, including the old 400-pixel
 * cap and 28-pixel margin in arrangeElements. The 26.2 NeoForge primer's TabNavigationBar notes the change
 * to arrangeElements(width) (https://github.com/neoforged/.github/blob/main/primers/26.2/index.md, CC BY 4.0).
 */
public final class TabNavigationBar {

    private TabNavigationBar() {}

    public static net.minecraft.client.gui.components.tabs.TabNavigationBar.Builder builder(TabManager manager, int width) {
        return MenuTabBar.builder(manager, width);
    }

    public static net.minecraft.client.gui.components.tabs.TabNavigationBar init(int width, TabManager manager, Iterable tabs) {
        MenuTabBar.Builder builder = MenuTabBar.builder(manager, width);
        for (Object tab : tabs) {
            builder.addTab((Tab) tab);
        }
        return builder.build();
    }

    public static void arrangeElements(net.minecraft.client.gui.components.tabs.TabNavigationBar self) {
        self.arrangeElements(self.getWidth());
    }
}
