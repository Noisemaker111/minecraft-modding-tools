package mmt.standin.net.minecraft.client.gui.screens.worldselection;

import net.minecraft.client.gui.screens.worldselection.WorldSelectionList;
import net.minecraft.world.level.storage.LevelSummary;

/**
 * 1.21.8 constructed the entry as an inner class, passing the list it belongs to as both the
 * enclosing instance and an explicit parameter. 1.21.9 made it static and takes that list once.
 */
public final class WorldSelectionList$WorldListEntry {

    private WorldSelectionList$WorldListEntry() {}

    public static WorldSelectionList.WorldListEntry init(WorldSelectionList enclosing, WorldSelectionList parent, LevelSummary summary) {
        // The compile stub treats the constructor's leading WorldSelectionList as an enclosing instance.
        // This emits the real constructor descriptor (WorldSelectionList, LevelSummary).
        return parent.new WorldListEntry(summary);
    }
}
