package mmt.standin.net.neoforged.neoforge.event;

import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * NeoForge 20.4.253's ClientTickEvent was posted at both ends of the client tick. In 20.5.21-beta the
 * client posts Pre and Post subclasses. Listeners that took the old event can register against the new
 * parent, which receives both subclasses through the loader's ordinary event bus.
 */
public final class TickEvent$ClientTickEvent extends ClientTickEvent {

    private TickEvent$ClientTickEvent() {}

    public static boolean isInstance(Object value) {
        return value instanceof ClientTickEvent;
    }
}
