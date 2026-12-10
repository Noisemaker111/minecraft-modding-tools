package mmt.standin.net.neoforged.neoforge.data.event;

import net.neoforged.neoforge.data.event.GatherDataEvent.Client;
import net.neoforged.neoforge.data.event.GatherDataEvent.Server;

/**
 * NeoForge 21.3's GatherDataEvent exposed flags for the selected generators. NeoForge 21.4
 * dispatches a Client or Server subclass for the corresponding run, so the flags can be
 * derived from the event a listener receives.
 */
public final class GatherDataEvent {
    private GatherDataEvent() {}

    public static boolean includeClient(net.neoforged.neoforge.data.event.GatherDataEvent self) {
        return self instanceof Client;
    }

    public static boolean includeServer(net.neoforged.neoforge.data.event.GatherDataEvent self) {
        return self instanceof Server;
    }
}
