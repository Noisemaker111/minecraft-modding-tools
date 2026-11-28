package mmt.standin.net.neoforged.neoforge.client.event;

/**
 * NeoForge 20.5's ClientTickEvent (20.5.21-beta) on 20.4 (20.4.253), which does not have it, for a port back.
 *
 * Read from both loaders' jars: 20.5 split 20.4's TickEvent.ClientTickEvent (one class with a phase field, posted at START and END by
 * EventHooks.onPreClientTick/onPostClientTick) into Pre and Post classes posted at the same two places (ClientHooks.fireClientTickPre/Post).
 * 20.5's ClientTickEvent, the abstract parent of its Pre and Post, is any TickEvent.ClientTickEvent on 20.4 (both phases).
 * NeoForge's primers cover the game, not the loader; this follows the two loaders' own code.
 */
public final class ClientTickEvent extends net.neoforged.neoforge.event.TickEvent.ClientTickEvent {

    private ClientTickEvent() {
        super(null);
    }

    public static boolean isInstance(Object value) {
        return value instanceof net.neoforged.neoforge.event.TickEvent.ClientTickEvent;
    }
}
