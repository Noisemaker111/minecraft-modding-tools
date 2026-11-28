package mmt.standin.net.neoforged.neoforge.event.tick;

/**
 * NeoForge 20.5's LevelTickEvent.Pre (20.5.21-beta) on 20.4 (20.4.253), which does not have it, for a port back.
 *
 * Read from both loaders' jars: 20.5 split 20.4's TickEvent.LevelTickEvent (one class with a phase field, posted at START and END by
 * EventHooks.onPreLevelTick/onPostLevelTick) into Pre and Post classes posted at the same two places (EventHooks.fireLevelTickPre/Post).
 * 20.5's LevelTickEvent.Pre is the TickEvent.LevelTickEvent 20.4 posts at phase START, so a listener the port moves to TickEvent.LevelTickEvent first asks isInstance (JarPort.Narrowed) and returns for the other phase.
 * NeoForge's primers cover the game, not the loader; this follows the two loaders' own code.
 */
public final class LevelTickEvent$Pre extends net.neoforged.neoforge.event.TickEvent.LevelTickEvent {

    private LevelTickEvent$Pre() {
        super(null, null, null, null);
    }

    public static boolean isInstance(Object value) {
        return value instanceof net.neoforged.neoforge.event.TickEvent.LevelTickEvent event && event.phase == net.neoforged.neoforge.event.TickEvent.Phase.START;
    }
}
