package mmt.standin.net.minecraft.client.gui.screens.worldselection;

import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;

/**
 * The old getScreen returned the SelectWorldScreen passed into the list constructor.
 * 1.21.9 keeps returning that screen for lists on SelectWorldScreen and widens the return type
 * to Screen so the same list can also serve other screens.
 */
public final class WorldSelectionList {

    private WorldSelectionList() {}

    public static SelectWorldScreen getScreen(net.minecraft.client.gui.screens.worldselection.WorldSelectionList self) {
        return (SelectWorldScreen) self.getScreen();
    }
}
