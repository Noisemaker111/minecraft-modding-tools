package mmt.standin.net.minecraft.client.gui.components.debug;

import net.minecraft.resources.Identifier;

/**
 * The 1.21.11 block and fluid entries each displayed the target's state and tags. The NeoForge 26.1
 * primer documents the split into state and tag entries. The state entries continue the display of
 * information about the targeted block or fluid, including when the separate tag display is disabled.
 */
public final class DebugScreenEntries {

    private DebugScreenEntries() {}

    public static Identifier LOOKING_AT_BLOCK() {
        return net.minecraft.client.gui.components.debug.DebugScreenEntries.LOOKING_AT_BLOCK_STATE;
    }

    public static Identifier LOOKING_AT_FLUID() {
        return net.minecraft.client.gui.components.debug.DebugScreenEntries.LOOKING_AT_FLUID_STATE;
    }
}
