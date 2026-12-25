package mmt.standin.net.minecraft.client.gui.components.debug;

import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.gui.components.debug.DebugScreenEntry;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;

/**
 * 26.3's DebugScreenEntries.register on 26.4.
 *
 * Read from both releases: 26.3 put the entry in DebugScreenEntries' own map under its id and gave the id back. 26.4
 * keeps the entries in the registry BuiltInClientRegistries.DEBUG_SCREEN_ENTRY, under the same id.
 */
public final class DebugScreenEntries {

    private DebugScreenEntries() {}

    public static Identifier register(Identifier id, DebugScreenEntry entry) {
        Registry.register((Registry) BuiltInClientRegistries.DEBUG_SCREEN_ENTRY, id, entry);
        return id;
    }
}
