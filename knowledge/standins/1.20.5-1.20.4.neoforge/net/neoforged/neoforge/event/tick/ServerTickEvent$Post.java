package mmt.standin.net.neoforged.neoforge.event.tick;

/**
 * NeoForge 20.5's ServerTickEvent.Post (20.5.21-beta) on 20.4 (20.4.253), which does not have it, for a port back.
 *
 * Read from both loaders' jars: 20.5 split 20.4's TickEvent.ServerTickEvent (one class with a phase field, posted at START and END by
 * EventHooks.onPreServerTick/onPostServerTick) into Pre and Post classes posted at the same two places (EventHooks.fireServerTickPre/Post).
 * 20.5's ServerTickEvent.Post is the TickEvent.ServerTickEvent 20.4 posts at phase END, so a listener the port moves to TickEvent.ServerTickEvent first asks isInstance (JarPort.Narrowed) and returns for the other phase.
 * NeoForge's primers cover the game, not the loader; this follows the two loaders' own code.
 */
public final class ServerTickEvent$Post extends net.neoforged.neoforge.event.TickEvent.ServerTickEvent {

    private ServerTickEvent$Post() {
        super(null, null, null);
    }

    public static boolean isInstance(Object value) {
        return value instanceof net.neoforged.neoforge.event.TickEvent.ServerTickEvent event && event.phase == net.neoforged.neoforge.event.TickEvent.Phase.END;
    }
}
