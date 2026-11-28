package mmt.standin.net.neoforged.neoforge.event.tick;

/**
 * NeoForge 20.5's ServerTickEvent (20.5.21-beta) on 20.4 (20.4.253), which does not have it, for a port back.
 *
 * Read from both loaders' jars: 20.5 split 20.4's TickEvent.ServerTickEvent (one class with a phase field, posted at START and END by
 * EventHooks.onPreServerTick/onPostServerTick) into Pre and Post classes posted at the same two places (EventHooks.fireServerTickPre/Post).
 * 20.5's ServerTickEvent, the abstract parent of its Pre and Post, is any TickEvent.ServerTickEvent on 20.4 (both phases). 20.5's hasTime() is 20.4's haveTime().
 * NeoForge's primers cover the game, not the loader; this follows the two loaders' own code.
 */
public final class ServerTickEvent extends net.neoforged.neoforge.event.TickEvent.ServerTickEvent {

    private ServerTickEvent() {
        super(null, null, null);
    }

    public static boolean isInstance(Object value) {
        return value instanceof net.neoforged.neoforge.event.TickEvent.ServerTickEvent;
    }

    public static boolean hasTime(net.neoforged.neoforge.event.TickEvent.ServerTickEvent self) {
        return self.haveTime();
    }
}
