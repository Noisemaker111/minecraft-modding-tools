package mmt.standin.net.minecraft.client.gui.components.tabs;

import net.minecraft.client.gui.components.tabs.MenuTabBar;
import net.minecraft.client.gui.components.tabs.Tab;
import net.minecraft.client.gui.components.tabs.TabNavigationBar;

/**
 * The 26.1.2 builder has a private constructor and comes from TabNavigationBar.builder. Its stand-in supplies the
 * 26.2 MenuTabBar.Builder, whose addTabs builds the menu's buttons for the same list of tabs.
 */
public final class TabNavigationBar$Builder {

    private TabNavigationBar$Builder() {}

    public static TabNavigationBar.Builder addTabs(TabNavigationBar.Builder self, Tab[] tabs) {
        return ((MenuTabBar.Builder) self).addTabs(tabs);
    }
}
