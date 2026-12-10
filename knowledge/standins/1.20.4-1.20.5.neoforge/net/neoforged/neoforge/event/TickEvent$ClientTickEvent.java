package mmt.standin.net.neoforged.neoforge.event;

import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * NeoForge 20.4.253's ClientTickEvent was posted at both ends of the client tick. In 20.5.21-beta the
 * client posts Pre and Post subclasses. Use the native parent as the listener parameter, with both
 * concrete registrations supplied by the IEventBus stand-in.
 */
public final class TickEvent$ClientTickEvent extends ClientTickEvent {

    private TickEvent$ClientTickEvent() {}

    public static boolean isInstance(Object value) {
        return value instanceof ClientTickEvent;
    }
}
