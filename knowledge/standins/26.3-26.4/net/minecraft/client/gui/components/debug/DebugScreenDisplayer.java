package mmt.standin.net.minecraft.client.gui.components.debug;

import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.gui.components.debug.DebugGroup;
import net.minecraft.client.gui.components.debug.DebugGroups;
import net.minecraft.resources.Identifier;

/**
 * 26.3's DebugScreenDisplayer lines on 26.4.
 *
 * Read from both releases: 26.3's addLine added an ungrouped line and addToGroup(id, ...) kept the lines of one id
 * together, without a heading. 26.4 takes a DebugGroup: the game's ungrouped lines are DebugGroups.MISC, which has no
 * title, and DebugGroup.Builder.titleless() makes a group without one. So each id gets one such group, kept.
 */
public final class DebugScreenDisplayer {

    private DebugScreenDisplayer() {}

    private static final Map<Identifier, DebugGroup> GROUPS = new ConcurrentHashMap<>();

    private static DebugGroup group(Identifier id) {
        return GROUPS.computeIfAbsent(id, key -> DebugGroup.Builder.titleless().build());
    }

    public static void addLine(net.minecraft.client.gui.components.debug.DebugScreenDisplayer self, String line) {
        self.addToGroup(DebugGroups.MISC, line);
    }

    public static void addToGroup(net.minecraft.client.gui.components.debug.DebugScreenDisplayer self, Identifier id, String line) {
        self.addToGroup(group(id), line);
    }

    public static void addToGroup(net.minecraft.client.gui.components.debug.DebugScreenDisplayer self, Identifier id, Collection lines) {
        self.addToGroup(group(id), lines);
    }
}
