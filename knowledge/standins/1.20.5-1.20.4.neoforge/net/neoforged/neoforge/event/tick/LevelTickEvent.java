package mmt.standin.net.neoforged.neoforge.event.tick;

/**
 * NeoForge 20.5's LevelTickEvent (20.5.21-beta) on 20.4 (20.4.253), which does not have it, for a port back.
 *
 * Read from both loaders' jars: 20.5 split 20.4's TickEvent.LevelTickEvent (one class with a phase field, posted at START and END by
 * EventHooks.onPreLevelTick/onPostLevelTick) into Pre and Post classes posted at the same two places (EventHooks.fireLevelTickPre/Post).
 * 20.5's LevelTickEvent, the abstract parent of its Pre and Post, is any TickEvent.LevelTickEvent on 20.4 (both phases). 20.5's hasTime() is 20.4's haveTime(); 20.5's getLevel() is 20.4's level.
 * NeoForge's primers cover the game, not the loader; this follows the two loaders' own code.
 */
public final class LevelTickEvent extends net.neoforged.neoforge.event.TickEvent.LevelTickEvent {

    private LevelTickEvent() {
        super(null, null, null, null);
    }

    public static boolean isInstance(Object value) {
        return value instanceof net.neoforged.neoforge.event.TickEvent.LevelTickEvent;
    }

    public static boolean hasTime(net.neoforged.neoforge.event.TickEvent.LevelTickEvent self) {
        return self.haveTime();
    }

    public static net.minecraft.world.level.Level getLevel(net.neoforged.neoforge.event.TickEvent.LevelTickEvent self) {
        return self.level;
    }
}
